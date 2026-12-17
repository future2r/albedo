package name.ulbricht.albedo.core.workspace;

import static java.nio.file.StandardWatchEventKinds.ENTRY_CREATE;
import static java.nio.file.StandardWatchEventKinds.ENTRY_DELETE;
import static java.nio.file.StandardWatchEventKinds.ENTRY_MODIFY;

import java.io.IOException;
import java.nio.file.ClosedWatchServiceException;
import java.nio.file.FileSystems;
import java.nio.file.Path;
import java.nio.file.WatchKey;
import java.nio.file.WatchService;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import java.util.stream.Collectors;

import name.ulbricht.albedo.core.task.Blocking;

/// Watches folders on the disk and reports which of them changed: a file or folder in them was created,
/// deleted or modified.
///
/// Changes that come in quick succession are reported together, on a thread of the watcher; if they do not end, they
/// are reported about twice a second. A folder may be watched for several reasons (it is open in the tree, an open
/// file lies in it); it is watched until each [#watch(Path)] was matched by an [#unwatch(Path)]. A folder that is
/// deleted is no longer watched, also if it is created again, but the reasons still count: the next [#watch(Path)]
/// watches it for all of them. A folder that is watched under several names, such as its own and that of a link to it,
/// is reported under each of them. The methods may be called from any thread.
public final class DiskWatcher implements AutoCloseable {

    private static final long QUIET_MILLIS = 50;
    private static final long BURST_NANOS = TimeUnit.MILLISECONDS.toNanos(500);

    private final WatchService service;
    private final Consumer<Set<Path>> listener;
    // changed only under the lock of this object; read without it, since an operation may hold it for long
    private final Map<Path, Watch> watched = new ConcurrentHashMap<>();
    private final Thread thread;

    /// Starts a watcher.
    ///
    /// @param listener receives the folders that changed, on the thread of the watcher
    /// @throws IOException if the file system cannot watch folders
    public DiskWatcher(final Consumer<Set<Path>> listener) throws IOException {
        this.service = FileSystems.getDefault().newWatchService();
        this.listener = listener;
        this.thread = Thread.ofVirtual().name("disk-watcher").start(this::run);
    }

    /// Starts watching a folder, or counts one more reason to watch it. A folder that cannot be watched, for
    /// example because it no longer exists, reports no changes.
    ///
    /// @param directory the folder
    public synchronized void watch(final Path directory) {
        Blocking.check("Watching " + directory);
        final var key = normalize(directory);
        final var watch = this.watched.getOrDefault(key, new Watch(Optional.empty(), 0));
        this.watched.put(key, new Watch(watch.key().or(() -> register(key)), watch.count() + 1));
    }

    // empty for a folder that is gone or cannot be watched
    private Optional<WatchKey> register(final Path directory) {
        try {
            return Optional.of(directory.register(this.service, ENTRY_CREATE, ENTRY_DELETE, ENTRY_MODIFY));
        } catch (IOException | ClosedWatchServiceException _) {
            return Optional.empty();
        }
    }

    /// Counts one reason less to watch a folder; without any left, the folder is no longer watched.
    ///
    /// @param directory the folder
    public synchronized void unwatch(final Path directory) {
        Blocking.check("Unwatching " + directory);
        final var key = normalize(directory);
        final var watch = this.watched.get(key);
        if (watch == null) {
            return;
        }
        if (watch.count() > 1) {
            this.watched.put(key, new Watch(watch.key(), watch.count() - 1));
        } else {
            this.watched.remove(key);
            // a folder has only one key, also if it is watched under another name
            watch.key().filter(found -> names(found).isEmpty()).ifPresent(WatchKey::cancel);
        }
    }

    // the watched names of the folder of a key
    private Set<Path> names(final WatchKey key) {
        return this.watched.entrySet().stream()
                .filter(entry -> entry.getValue().key().equals(Optional.of(key)))
                .map(Map.Entry::getKey)
                .collect(Collectors.toSet());
    }

    /// Runs an operation that renames, moves or deletes a folder, which Windows refuses while the folder or one
    /// below it is watched. Those folders are not watched while it runs, under no name; afterwards those that still
    /// exist are watched again; whoever watched those that are gone watches their new place.
    ///
    /// @param <T> the type of the result
    /// @param directory the folder the operation changes; a file releases nothing
    /// @param operation the operation
    /// @return the result of the operation
    /// @throws Exception what the operation throws
    public synchronized <T> T released(final Path directory, final Callable<T> operation) throws Exception {
        Blocking.check("Releasing " + directory);
        final var root = normalize(directory);
        final var released = new HashMap<Path, Watch>();
        this.watched.forEach((path, watch) -> {
            if (path.startsWith(root)) {
                released.put(path, watch);
                watch.key().ifPresent(key -> {
                    names(key).forEach(name -> released.put(name, this.watched.get(name)));
                    key.cancel();
                });
            }
        });
        try {
            return operation.call();
        } finally {
            released.forEach((path, watch) -> this.watched.put(path, new Watch(register(path), watch.count())));
        }
    }

    /// Tells whether a folder is watched, without waiting for an operation that runs. A folder that is released for
    /// an operation counts as watched until the operation has ended.
    ///
    /// @param directory the folder
    /// @return `true` if changes in the folder are reported
    public boolean isWatched(final Path directory) {
        final var watch = this.watched.get(normalize(directory));
        return watch != null && watch.key().isPresent();
    }

    /// Stops watching and waits until the thread of the watcher has ended.
    ///
    /// @throws IOException if the watch service cannot be closed
    @Override
    public void close() throws IOException {
        this.service.close();
        try {
            this.thread.join();
        } catch (InterruptedException _) {
            Thread.currentThread().interrupt();
        }
    }

    private void run() {
        try {
            while (true) {
                final var changed = new LinkedHashSet<Path>();
                collect(this.service.take(), changed);
                // wait for the rest of a burst, such as a file written in several steps; a log that is written all the
                // time must not hold back the other changes
                final var first = System.nanoTime();
                for (var key = this.service.poll(QUIET_MILLIS, TimeUnit.MILLISECONDS); key != null;
                        key = this.service.poll(QUIET_MILLIS, TimeUnit.MILLISECONDS)) {
                    collect(key, changed);
                    if (System.nanoTime() - first > BURST_NANOS) {
                        break;
                    }
                }
                report(Set.copyOf(changed));
            }
        } catch (InterruptedException | ClosedWatchServiceException _) {
            // the watcher was closed
        }
    }

    /// Hands changes to the listener; a listener that fails is reported, and the watcher goes on, so later
    /// changes still arrive.
    private void report(final Set<Path> changed) {
        try {
            this.listener.accept(changed);
        } catch (final RuntimeException e) {
            final var thread = Thread.currentThread();
            thread.getUncaughtExceptionHandler().uncaughtException(thread, e);
        }
    }

    private void collect(final WatchKey key, final Set<Path> changed) {
        key.pollEvents();
        final var names = names(key);
        // without a name left, the folder was released or is no longer watched
        changed.addAll(names.isEmpty() ? Set.of((Path) key.watchable()) : names);
        if (!key.reset()) {
            // the folder is gone, or another key watches it after it was released
            synchronized (this) {
                this.watched.replaceAll((_, watch) -> watch.key().equals(Optional.of(key))
                        ? new Watch(Optional.empty(), watch.count()) : watch);
            }
        }
    }

    private static Path normalize(final Path directory) {
        return directory.toAbsolutePath().normalize();
    }

    /// Why a folder is watched.
    ///
    /// @param key reports its changes, empty while the folder is gone or cannot be watched
    /// @param count how many reasons there are
    private record Watch(Optional<WatchKey> key, int count) {
    }
}
