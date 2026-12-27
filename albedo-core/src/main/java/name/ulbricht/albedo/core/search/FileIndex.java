package name.ulbricht.albedo.core.search;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.IntConsumer;
import java.util.function.UnaryOperator;
import java.util.stream.Stream;

import name.ulbricht.albedo.core.task.Blocking;
import name.ulbricht.albedo.core.workspace.Folders;

/// The files of the opened folder, to find one by its name quickly. They are found with [FolderWalk], so hidden
/// files and what the [FileFilter] leaves out are not in the index.
///
/// The index is built in the background ([#rebuild]); a newer build replaces one that is still running. While the
/// first build for a folder runs, the files found so far are in the index already, also when another build takes over
/// before it is done; a later build keeps the files of the one before until it is done. Changes on the disk are taken
/// over without walking the whole folder again:
/// folders that changed are listed again ([#refresh]), files and folders that were renamed or deleted follow at once
/// ([#moved], [#deleted]); a build that is running takes them over too. The index holds at most [#LIMIT] files, also
/// after a change: the files it knows stay, and new ones that do not fit are left out.
///
/// Every method may be called from any thread; those that read the disk must not be called on the thread of the
/// user interface.
public final class FileIndex {

    /// How many files the index holds at most.
    public static final int LIMIT = 100_000;

    // how many files a first build finds before they are put into the index, and again after that
    private static final int STEP = 2_000;

    private final int limit;
    private Snapshot snapshot = Snapshot.EMPTY;
    // the folder and the filter of the index
    private Optional<Path> root = Optional.empty();
    private FileFilter filter = FileFilter.ALL;
    // counts the builds: only the latest one puts its files into the index
    private long builds;
    // the changes made while a build runs, to make them to its files too; null while none runs
    private List<UnaryOperator<Content>> pending;

    /// Creates an empty index.
    public FileIndex() {
        this(LIMIT);
    }

    /// Creates an empty index that holds fewer files, for tests.
    ///
    /// @param limit how many files it holds at most
    FileIndex(final int limit) {
        this.limit = limit;
    }

    /// Returns the files in the index now.
    ///
    /// @return the files and the state of the index
    public synchronized Snapshot snapshot() {
        return this.snapshot;
    }

    /// Empties the index, as when the folder is closed; a build that is running no longer counts.
    public synchronized void clear() {
        this.builds++;
        this.pending = null;
        this.root = Optional.empty();
        this.filter = FileFilter.ALL;
        this.snapshot = Snapshot.EMPTY;
    }

    /// Builds the index of a folder anew. For another folder or another filter the index is emptied first.
    ///
    /// @param folder the folder, absolute and normalized
    /// @param filter which files to take
    /// @param progress receives how many files were found, on the thread of the build: after each part of them that is
    ///     in the index already, and once all are found
    /// @throws IOException if the folder cannot be read
    public void rebuild(final Path folder, final FileFilter filter, final IntConsumer progress) throws IOException {
        Blocking.check("Indexing " + folder);
        final long build;
        final boolean first;
        synchronized (this) {
            build = ++this.builds;
            this.pending = new ArrayList<>();
            if (!this.root.equals(Optional.of(folder)) || !this.filter.equals(filter)) {
                this.root = Optional.of(folder);
                this.filter = filter;
                this.snapshot = new Snapshot(this.root, List.of(), false, false);
            }
            // a build that was not done when this one takes over counts as if it had not run
            first = !this.snapshot.complete();
        }
        final var found = new ArrayList<Entry>();
        final var truncated = new boolean[1];
        try {
            walk(build, first, folder, filter, progress, found, truncated);
            progress.accept(found.size());
        } catch (final IOException | RuntimeException e) {
            failed(build);
            throw e;
        }
        publish(build, found, truncated[0], true);
    }

    /// Walks the folder for a build and collects its files, at most [#limit] of them.
    private void walk(final long build, final boolean first, final Path folder, final FileFilter filter,
            final IntConsumer progress, final List<Entry> found, final boolean[] truncated) throws IOException {
        FolderWalk.walk(folder, folder, filter, file -> {
            if (!current(build)) {
                return false;
            }
            if (found.size() >= this.limit) {
                truncated[0] = true;
                return false;
            }
            found.add(entry(folder, file));
            // the build before may have found more until now
            if (first && found.size() % STEP == 0 && found.size() > snapshot().entries().size()) {
                publish(build, found, false, false);
                progress.accept(found.size());
            }
            return true;
        }, _ -> { });
    }

    /// Ends a build that failed: the index keeps the files it has and counts as complete, so that it does not seem
    /// to be indexing for ever.
    private synchronized void failed(final long build) {
        if (build != this.builds) {
            return;
        }
        this.pending = null;
        this.snapshot = new Snapshot(this.root, this.snapshot.entries(), this.snapshot.truncated(), true);
    }

    /// Lists folders of the index again whose files changed, and walks folders in them that are new. A folder that
    /// is gone takes its files out of the index.
    ///
    /// @param folders the folders, absolute and normalized; those outside the folder of the index are ignored
    public void refresh(final Set<Path> folders) {
        final Path folder;
        final FileFilter current;
        synchronized (this) {
            if (this.root.isEmpty()) {
                return;
            }
            folder = this.root.get();
            current = this.filter;
        }
        Blocking.check("Refreshing the index of " + folder);
        for (final var changed : folders) {
            if (!changed.startsWith(folder) || !taken(folder, changed, current)) {
                continue;
            }
            final var listing = list(folder, changed, current);
            change(folder, current, content -> listing.apply(changed, content, this.limit));
        }
    }

    /// Follows a file or folder that was renamed or moved: the files in it get their new paths; those that are now
    /// outside the folder of the index, hidden or left out by the filter leave the index.
    ///
    /// @param from the file or folder before, absolute and normalized
    /// @param to the file or folder now, absolute and normalized
    public void moved(final Path from, final Path to) {
        final Path folder;
        final FileFilter current;
        synchronized (this) {
            if (this.root.isEmpty()) {
                return;
            }
            folder = this.root.get();
            current = this.filter;
        }
        change(folder, current, content -> {
            final var changed = new ArrayList<Entry>(content.entries().size());
            for (final var entry : content.entries()) {
                if (!entry.path().startsWith(from)) {
                    changed.add(entry);
                    continue;
                }
                final var path = to.resolve(from.relativize(entry.path()));
                if (path.startsWith(folder) && visible(folder, path, current)) {
                    changed.add(entry(folder, path));
                }
            }
            return new Content(changed, content.truncated());
        });
    }

    /// Takes the files in a deleted file or folder out of the index.
    ///
    /// @param path the file or folder, absolute and normalized
    public void deleted(final Path path) {
        change(content -> new Content(content.entries().stream()
                .filter(entry -> !entry.path().startsWith(path)).toList(), content.truncated()));
    }

    /// Makes a change to the files of the index, and to those of a build that is running.
    private synchronized void change(final UnaryOperator<Content> change) {
        if (this.root.isEmpty()) {
            return;
        }
        apply(change);
    }

    /// Makes a change that was worked out for a folder and a filter, unless the index has another one by now.
    private synchronized void change(final Path folder, final FileFilter filter,
            final UnaryOperator<Content> change) {
        if (!this.root.equals(Optional.of(folder)) || !this.filter.equals(filter)) {
            return;
        }
        apply(change);
    }

    // called with the lock held
    private void apply(final UnaryOperator<Content> change) {
        final var changed = change.apply(new Content(this.snapshot.entries(), this.snapshot.truncated()));
        this.snapshot = new Snapshot(this.root, changed.entries(), changed.truncated(), this.snapshot.complete());
        if (this.pending != null) {
            this.pending.add(change);
        }
    }

    private synchronized boolean current(final long build) {
        return build == this.builds;
    }

    /// Puts the files a build found into the index, if it is the latest build.
    private synchronized void publish(final long build, final List<Entry> found, final boolean truncated,
            final boolean complete) {
        if (build != this.builds) {
            return;
        }
        var content = new Content(found, truncated);
        if (complete) {
            for (final var change : this.pending) {
                content = change.apply(content);
            }
            this.pending = null;
        }
        this.snapshot = new Snapshot(this.root, content.entries(), content.truncated(), complete);
    }

    /// Tells whether a folder is in the index: neither it nor a folder above it below the root is hidden, left out
    /// or a link.
    private static boolean taken(final Path root, final Path folder, final FileFilter filter) {
        for (var current = folder; current != null && !current.equals(root); current = current.getParent()) {
            if (FolderWalk.isHidden(current) || isLink(current)
                    || !filter.acceptsFolder(FolderWalk.relative(root, current))) {
                return false;
            }
        }
        return true;
    }

    /// Tells whether a folder is a symbolic link or, on Windows, a junction.
    private static boolean isLink(final Path folder) {
        return Files.isDirectory(folder) && !Files.isDirectory(folder, LinkOption.NOFOLLOW_LINKS);
    }

    /// Tells by its path alone whether a file that was moved stays in the index.
    private static boolean visible(final Path root, final Path file, final FileFilter filter) {
        for (var current = file.getParent(); current != null && !current.equals(root);
                current = current.getParent()) {
            if (current.getFileName().toString().startsWith(".")
                    || !filter.acceptsFolder(FolderWalk.relative(root, current))) {
                return false;
            }
        }
        return !file.getFileName().toString().startsWith(".") && filter.acceptsFile(FolderWalk.relative(root, file));
    }

    /// Reads what a folder holds now: its files, its folders and the files of those of its folders that are new.
    private Listing list(final Path root, final Path folder, final FileFilter filter) {
        if (!Files.isDirectory(folder)) {
            return new Listing(false, List.of(), Set.of(), List.of());
        }
        final var files = new ArrayList<Entry>();
        final var folders = new HashSet<Path>();
        final var newFiles = new ArrayList<Entry>();
        final var now = snapshot();
        final var known = foldersWithFiles(folder, now.entries());
        // new folders are walked only up to the first file that does not fit into the index; the folders that a
        // truncated index left out stay left out
        final var most = now.truncated() ? 0 : this.limit - now.entries().size() + 1;
        try {
            for (final var child : Folders.children(folder)) {
                final var relative = FolderWalk.relative(root, child);
                if (FolderWalk.isHidden(child)) {
                    continue;
                }
                if (Files.isDirectory(child, LinkOption.NOFOLLOW_LINKS)) {
                    if (!filter.acceptsFolder(relative)) {
                        continue;
                    }
                    folders.add(child);
                    if (!known.contains(child)) {
                        walkNew(root, child, filter, newFiles, most);
                    }
                } else if (Files.isRegularFile(child, LinkOption.NOFOLLOW_LINKS) && filter.acceptsFile(relative)) {
                    files.add(entry(root, child));
                }
            }
        } catch (IOException _) {
            // a folder that cannot be read keeps what the index knows of it
            return new Listing(true, null, Set.of(), List.of());
        }
        return new Listing(true, files, folders, newFiles);
    }

    /// Returns the folders directly in a folder that hold files of the index.
    private static Set<Path> foldersWithFiles(final Path folder, final List<Entry> entries) {
        final var folders = new HashSet<Path>();
        for (final var entry : entries) {
            final var path = entry.path();
            if (path.startsWith(folder) && path.getNameCount() > folder.getNameCount() + 1) {
                folders.add(folder.resolve(path.getName(folder.getNameCount())));
            }
        }
        return folders;
    }

    /// Adds the files of a new folder until there are as many as asked for.
    private static void walkNew(final Path root, final Path folder, final FileFilter filter, final List<Entry> files,
            final int most) {
        if (files.size() >= most) {
            return;
        }
        try {
            FolderWalk.walk(root, folder, filter, file -> files.add(entry(root, file)) && files.size() < most,
                    _ -> { });
        } catch (IOException _) {
            // a new folder that cannot be read, or is gone again, adds no files
        }
    }

    private static Entry entry(final Path root, final Path file) {
        return new Entry(file, FolderWalk.relative(root, file));
    }

    /// The files of the index while it changes.
    ///
    /// @param entries the files
    /// @param truncated `true` if the folder has more files
    private record Content(List<Entry> entries, boolean truncated) {
    }

    /// What a folder holds now.
    ///
    /// @param exists whether the folder exists
    /// @param files its files, or `null` if it could not be read
    /// @param folders its folders that are in the index
    /// @param newFiles the files in those of its folders the index did not know
    private record Listing(boolean exists, List<Entry> files, Set<Path> folders, List<Entry> newFiles) {

        /// Makes the files of the index fit the folder: those it knows first, then new ones up to the limit.
        Content apply(final Path folder, final Content content, final int limit) {
            if (this.exists && this.files == null) {
                return content;
            }
            final var present = this.exists ? Set.copyOf(this.files) : Set.<Entry>of();
            final var changed = new ArrayList<Entry>(content.entries().size());
            for (final var entry : content.entries()) {
                final var path = entry.path();
                if (!path.startsWith(folder) || present.contains(entry)) {
                    changed.add(entry);
                } else if (this.exists && !path.getParent().equals(folder)
                        && this.folders.contains(folder.resolve(folder.relativize(path).getName(0)))) {
                    // a file in one of its folders that is still there; that folder reports its own changes
                    changed.add(entry);
                }
            }
            if (!this.exists) {
                return new Content(changed, content.truncated());
            }
            final var known = new HashSet<>(changed);
            final var added = Stream.concat(this.files.stream(), this.newFiles.stream())
                    .filter(known::add).toList();
            final var room = Math.clamp(limit - (long) changed.size(), 0, added.size());
            changed.addAll(added.subList(0, room));
            return new Content(changed, content.truncated() || room < added.size());
        }
    }

    /// A file of the index.
    ///
    /// @param path the file, absolute and normalized
    /// @param relative its path relative to the folder of the index, with `/` as separator
    public record Entry(Path path, String relative) {

        /// Checks the values.
        public Entry {
            Objects.requireNonNull(path, "path");
            Objects.requireNonNull(relative, "relative");
        }

        /// Returns where the name of the file starts in the relative path.
        ///
        /// @return the index of the name
        public int nameStart() {
            return this.relative.lastIndexOf('/') + 1;
        }
    }

    /// The files in the index at one moment.
    ///
    /// @param root the folder of the index; empty while there is none
    /// @param entries the files, in no particular order
    /// @param truncated `true` if the folder has more files than the index holds
    /// @param complete `true` once the folder was walked completely
    public record Snapshot(Optional<Path> root, List<Entry> entries, boolean truncated, boolean complete) {

        /// The index without a folder.
        public static final Snapshot EMPTY = new Snapshot(Optional.empty(), List.of(), false, true);

        /// Copies the files.
        public Snapshot {
            entries = List.copyOf(entries);
        }

    }
}
