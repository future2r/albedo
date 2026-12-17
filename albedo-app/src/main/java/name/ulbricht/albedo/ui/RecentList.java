package name.ulbricht.albedo.ui;

import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.function.Predicate;

import javafx.application.Platform;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;

import name.ulbricht.albedo.core.settings.RecentPaths;
import name.ulbricht.albedo.core.task.TaskService;

/// The files or the folders that were used last, for the menus and the welcome page; every change is kept in the
/// settings at once.
///
/// Whether an entry still exists is checked in the background, when the list is shown; an entry that is gone stays
/// in the list but is marked, until it is removed or exists again.
final class RecentList {

    private static final Executor FX = Platform::runLater;

    private final RecentPaths store;
    private final Predicate<Path> exists;
    private final TaskService tasks;
    private final ObservableList<Entry> entries = FXCollections.observableArrayList();
    private final ObservableList<Entry> readOnly = FXCollections.unmodifiableObservableList(this.entries);
    // counts every change of the entries, so a check can tell whether its result is out of date
    private long version;

    /// Creates the list from what the settings keep.
    ///
    /// @param store the settings of the list
    /// @param exists tells in the background whether a path still exists
    /// @param tasks runs the check in the background
    RecentList(final RecentPaths store, final Predicate<Path> exists, final TaskService tasks) {
        this.store = store;
        this.exists = exists;
        this.tasks = tasks;
        reload();
    }

    /// Returns the entries, the most recent first.
    ///
    /// @return the entries; they cannot be changed here
    ObservableList<Entry> entries() {
        return this.readOnly;
    }

    /// Puts a path at the top; it was just used, so it is no longer marked as missing.
    ///
    /// @param path the file or folder that was used
    void add(final Path path) {
        this.store.add(path);
        reload(Optional.of(path.toAbsolutePath().normalize()), false);
    }

    /// Marks an entry as missing, after it was found gone when it was to be opened.
    ///
    /// @param path the file or folder
    void missing(final Path path) {
        reload(Optional.of(path.toAbsolutePath().normalize()), true);
    }

    /// Follows a renamed file or folder.
    ///
    /// @param from the file or folder before
    /// @param to the file or folder now
    void moved(final Path from, final Path to) {
        this.store.moved(from, to);
        reload();
    }

    /// Removes a deleted file or folder and every entry in it.
    ///
    /// @param path the file or folder
    void deleted(final Path path) {
        this.store.removed(path);
        reload();
    }

    /// Removes one entry.
    ///
    /// @param entry the entry
    void remove(final Entry entry) {
        this.store.remove(entry.path());
        reload();
    }

    /// Removes every entry.
    void clear() {
        this.store.clear();
        reload();
    }

    /// Checks in the background which entries still exist and marks the others.
    ///
    /// @return completes on the JavaFX thread when the entries are marked
    CompletableFuture<Void> check() {
        final var paths = this.entries.stream().map(Entry::path).toList();
        final var checkedAt = this.version;
        return this.tasks.submit(() -> paths.stream().map(path -> new Entry(path, !this.exists.test(path))).toList())
                .thenComposeAsync(checked -> {
                    if (this.version != checkedAt) {
                        // the entries or their marks changed meanwhile, also by another check: checked again
                        return check();
                    }
                    change(checked);
                    return CompletableFuture.<Void>completedFuture(null);
                }, FX);
    }

    /// Tells whether a path still exists; to be called in the background.
    ///
    /// @param path the file or folder
    /// @return `true` if it exists as a file or folder of the kind of this list
    boolean exists(final Path path) {
        return this.exists.test(path);
    }

    private void reload() {
        reload(Optional.empty(), false);
    }

    /// Reads the entries from the settings again; each keeps its mark, except the one path whose mark is given.
    private void reload(final Optional<Path> changed, final boolean missing) {
        final var stored = this.store.paths().stream()
                .map(path -> new Entry(path, changed.filter(path::equals).isPresent() ? missing
                        : this.entries.stream().anyMatch(entry -> entry.path().equals(path) && entry.missing())))
                .toList();
        change(stored);
    }

    private void change(final List<Entry> changed) {
        // paths may compare without case, so a name that changed only in case counts as a change here
        if (!changed.equals(this.entries) || !changed.stream().map(entry -> entry.path().toString()).toList()
                .equals(this.entries.stream().map(entry -> entry.path().toString()).toList())) {
            this.version++;
            this.entries.setAll(changed);
        }
    }

    /// One file or folder of the list.
    ///
    /// @param path the file or folder
    /// @param missing whether it did not exist when it was checked last
    record Entry(Path path, boolean missing) {
    }
}
