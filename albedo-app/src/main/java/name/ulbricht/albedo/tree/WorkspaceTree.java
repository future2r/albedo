package name.ulbricht.albedo.tree;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.function.Consumer;

import javafx.application.Platform;
import javafx.beans.property.ReadOnlyObjectProperty;
import javafx.beans.property.ReadOnlyObjectWrapper;
import javafx.event.Event;
import javafx.scene.control.TreeCell;
import javafx.scene.control.TreeItem;
import javafx.scene.control.TreeView;
import javafx.scene.control.skin.VirtualFlow;
import javafx.scene.input.KeyCode;
import javafx.scene.input.MouseButton;

import name.ulbricht.albedo.core.task.TaskService;
import name.ulbricht.albedo.core.workspace.DiskWatcher;
import name.ulbricht.albedo.core.workspace.Workspace;
import name.ulbricht.albedo.core.workspace.Workspace.Entry;

/// The opened folder as a tree: folders first, then files.
///
/// A folder is listed in the background when it is expanded for the first time and is watched while it is
/// expanded, so the tree follows changes on the disk. A double click or Enter on a file opens it.
public final class WorkspaceTree {

    private static final Executor FX = Platform::runLater;

    private final TreeView<Path> view = new TreeView<>();
    private final ReadOnlyObjectWrapper<Workspace> workspace = new ReadOnlyObjectWrapper<>(this, "workspace");
    private final TaskService tasks;
    private final DiskWatcher watcher;
    private final Consumer<Path> open;
    private CompletableFuture<Void> watching = CompletableFuture.completedFuture(null);
    // counts the calls of reveal: only the latest one selects its file
    private long revealing;

    /// Creates the tree, without a folder.
    ///
    /// @param tasks lists the folders in the background
    /// @param watcher watches the listed folders; its changes are passed to [#changedOnDisk(Set)]
    /// @param open opens a file the user chose in the tree
    public WorkspaceTree(final TaskService tasks, final DiskWatcher watcher, final Consumer<Path> open) {
        this.tasks = tasks;
        this.watcher = watcher;
        this.open = open;
        this.view.getStyleClass().add("workspace-tree");
        this.view.setCellFactory(_ -> new PathCell());
        this.view.setOnMouseClicked(event -> {
            if (event.getButton() == MouseButton.PRIMARY && event.getClickCount() == 2) {
                openSelected();
            }
        });
        this.view.setOnKeyPressed(event -> {
            if (event.getCode() == KeyCode.ENTER && openSelected()) {
                event.consume();
            }
        });
    }

    /// Returns the control.
    ///
    /// @return the tree view
    public TreeView<Path> view() {
        return this.view;
    }

    /// Returns the watcher of the folders, which an operation on a folder must release first.
    ///
    /// @return the watcher
    DiskWatcher watcher() {
        return this.watcher;
    }

    /// Returns the opened folder.
    ///
    /// @return the property, `null` while no folder is open
    public ReadOnlyObjectProperty<Workspace> workspaceProperty() {
        return this.workspace.getReadOnlyProperty();
    }

    /// Opens a folder in place of the current one and lists its content.
    ///
    /// @param folder the folder
    /// @return completes when the content of the folder is shown
    public CompletableFuture<Void> open(final Path folder) {
        close();
        final var opened = new Workspace(folder);
        final var root = new PathItem(opened.root(), true);
        this.view.setRoot(root);
        this.workspace.set(opened);
        root.setExpanded(true);
        return root.load();
    }

    /// Closes the folder; the tree is empty afterwards.
    public void close() {
        if (this.view.getRoot() instanceof final PathItem root) {
            root.forget();
        }
        this.view.setRoot(null);
        this.workspace.set(null);
    }

    /// Expands the folders down to a file and selects it, if it lies in the opened folder. A folder that does not show
    /// it is listed again, since the file may be new. A file that is not in the tree selects nothing, so no other file
    /// stays selected.
    ///
    /// @param file the file
    /// @return `true` once the file is selected, `false` if it is not in the tree or a later call came first
    public CompletableFuture<Boolean> reveal(final Path file) {
        final var call = ++this.revealing;
        final var opened = this.workspace.get();
        if (opened == null || !opened.contains(file) || !(this.view.getRoot() instanceof final PathItem root)) {
            this.view.getSelectionModel().clearSelection();
            return CompletableFuture.completedFuture(false);
        }
        return reveal(root, file.toAbsolutePath().normalize(), call);
    }

    /// Selects nothing, for a document that is not in the tree; a reveal that is still under way no longer selects
    /// its file.
    public void unselect() {
        this.revealing++;
        this.view.getSelectionModel().clearSelection();
    }

    /// Returns the selected file or folder.
    ///
    /// @return the selected entry, empty if nothing is selected
    public Optional<Entry> selected() {
        return this.view.getSelectionModel().getSelectedItem() instanceof final PathItem item
                ? Optional.of(new Entry(item.getValue(), item.directory))
                : Optional.empty();
    }

    /// Lists a folder again at once, after Albedo changed its content; a folder the tree has not listed is left
    /// alone. The watcher would notice the change too, but a little later.
    ///
    /// @param directory the folder
    /// @return completes when the folder shows its content
    public CompletableFuture<Void> refresh(final Path directory) {
        if (!(this.view.getRoot() instanceof final PathItem root)) {
            return CompletableFuture.completedFuture(null);
        }
        final var target = directory.toAbsolutePath().normalize();
        var item = root;
        while (!item.getValue().equals(target)) {
            final var next = item.towards(target).filter(child -> child.directory);
            if (next.isEmpty()) {
                return CompletableFuture.completedFuture(null);
            }
            item = next.get();
        }
        return item.relist();
    }

    /// Lists the folders again whose content changed on the disk.
    ///
    /// @param directories the folders whose content changed
    public void changedOnDisk(final Set<Path> directories) {
        if (this.view.getRoot() instanceof final PathItem root) {
            root.changed(directories);
        }
    }

    private CompletableFuture<Boolean> reveal(final PathItem item, final Path target, final long call) {
        if (call != this.revealing) {
            // a later call reveals another file; folders that load slowly must not undo it
            return CompletableFuture.completedFuture(false);
        }
        if (item.getValue().equals(target)) {
            select(item);
            return CompletableFuture.completedFuture(true);
        }
        return item.load().thenCompose(_ -> item.towards(target).isPresent()
                ? CompletableFuture.<Void>completedFuture(null) : item.relist()).thenCompose(_ -> {
                    final var next = item.towards(target);
                    if (next.isEmpty()) {
                        if (call == this.revealing) {
                            this.view.getSelectionModel().clearSelection();
                        }
                        return CompletableFuture.completedFuture(false);
                    }
                    item.setExpanded(true);
                    return reveal(next.get(), target, call);
                });
    }

    private void select(final PathItem item) {
        this.view.getSelectionModel().select(item);
        final var row = this.view.getRow(item);
        // the flow scrolls only as far as needed to show the row
        if (row >= 0 && this.view.lookup(".virtual-flow") instanceof final VirtualFlow<?> flow) {
            flow.scrollTo(row);
        }
    }

    private boolean openSelected() {
        if (this.view.getSelectionModel().getSelectedItem() instanceof final PathItem item && !item.directory) {
            this.open.accept(item.getValue());
            return true;
        }
        return false;
    }

    /// Starts or stops watching a folder, in the background and in the order of the calls.
    ///
    /// @return completes when the watcher has done it
    private CompletableFuture<Void> watch(final Path directory, final boolean start) {
        this.watching = this.watching.exceptionally(_ -> null).thenCompose(_ -> this.tasks.submit(() -> {
            if (start) {
                this.watcher.watch(directory);
            } else {
                this.watcher.unwatch(directory);
            }
            return null;
        }));
        return this.watching;
    }

    /// A file or folder. A folder lists its content when it is expanded for the first time; it is watched while
    /// it is expanded and all folders above it are, and listed again when it is expanded again.
    private final class PathItem extends TreeItem<Path> {

        private final boolean directory;
        private CompletableFuture<Void> loading;
        private boolean loaded;
        private boolean watched;
        // the latest listing after the first one, and how many there were
        private CompletableFuture<Void> refreshing = CompletableFuture.completedFuture(null);
        private int refreshes;
        private CompletableFuture<Void> watchStarted = CompletableFuture.completedFuture(null);
        private boolean forgotten;

        PathItem(final Path path, final boolean directory) {
            super(path);
            this.directory = directory;
            if (directory) {
                expandedProperty().subscribe(expanded -> {
                    if (!expanded) {
                        suspend();
                    } else if (this.loading == null) {
                        load();
                    } else {
                        resume();
                    }
                });
            }
        }

        @Override
        public boolean isLeaf() {
            return !this.directory || this.loaded && getChildren().isEmpty();
        }

        /// Lists the folder once and watches it from then on; the listing starts after the watching, so no
        /// change is missed.
        CompletableFuture<Void> load() {
            if (this.loading == null) {
                this.loading = startWatching().thenCompose(_ -> list()).thenAccept(entries -> {
                    this.loaded = true;
                    show(entries);
                    if (isUnfolded()) {
                        // collapsed and expanded again meanwhile, it is no longer watched
                        resume();
                    }
                });
            }
            return this.loading;
        }

        /// Lists again the watched folders among this one and those below it whose content changed. A folder that
        /// is no longer watched although it should be was deleted, perhaps created again: it is watched anew.
        void changed(final Set<Path> directories) {
            if (!this.loaded || !this.watched) {
                return;
            }
            if (directories.contains(getValue())) {
                if (isLost()) {
                    stopWatching();
                    resume();
                } else {
                    refresh();
                }
            }
            getChildren().forEach(child -> ((PathItem) child).changed(directories));
        }

        /// Returns the file or folder in this folder that is a path or leads to it, if the folder shows it.
        Optional<PathItem> towards(final Path path) {
            return getChildren().stream()
                    .map(PathItem.class::cast)
                    .filter(child -> path.startsWith(child.getValue()))
                    .findFirst();
        }

        /// Lists a folder again that was listed before.
        CompletableFuture<Void> relist() {
            return this.loaded ? refresh() : CompletableFuture.completedFuture(null);
        }

        /// Lists the folder again and shows its content, unless a later call lists it once more.
        ///
        /// @return completes when the content is shown, if need be that of the later call
        private CompletableFuture<Void> refresh() {
            final var refresh = ++this.refreshes;
            this.refreshing = list().thenCompose(entries -> {
                if (refresh != this.refreshes) {
                    return this.refreshing;
                }
                show(entries);
                return CompletableFuture.completedFuture(null);
            });
            return this.refreshing;
        }

        /// Tells whether this folder and all folders above it are expanded.
        private boolean isUnfolded() {
            return isExpanded() && (getParent() == null || ((PathItem) getParent()).isUnfolded());
        }

        /// Stops watching this folder and those below it; the item is no longer in the tree.
        void forget() {
            this.forgotten = true;
            stopWatching();
            getChildren().forEach(child -> ((PathItem) child).forget());
        }

        /// Stops watching this folder and those below it while it is collapsed.
        private void suspend() {
            stopWatching();
            getChildren().forEach(child -> ((PathItem) child).suspend());
        }

        /// Watches and lists again this folder and the expanded ones below it, after it was collapsed or lost.
        private void resume() {
            if (!this.loaded || this.forgotten) {
                return;
            }
            if (!this.watched) {
                startWatching().thenComposeAsync(_ -> refresh(), FX);
            }
            getChildren().stream()
                    .map(PathItem.class::cast)
                    .filter(TreeItem::isExpanded)
                    .forEach(PathItem::resume);
        }

        private CompletableFuture<Void> startWatching() {
            this.watched = true;
            this.watchStarted = watch(getValue(), true);
            return this.watchStarted;
        }

        private void stopWatching() {
            if (this.watched) {
                this.watched = false;
                watch(getValue(), false);
            }
        }

        /// Tells whether the watcher dropped this folder, because it was deleted.
        private boolean isLost() {
            return this.loaded && this.watched && this.watchStarted.isDone()
                    && !WorkspaceTree.this.watcher.isWatched(getValue());
        }

        /// Lists the folder in the background; a folder that cannot be read is empty.
        private CompletableFuture<List<Entry>> list() {
            return WorkspaceTree.this.tasks.submit(() -> Workspace.list(getValue()))
                    .handleAsync((entries, error) -> error == null ? entries : List.<Entry>of(), FX);
        }

        /// Shows the content of the folder; items that stay keep their state, such as being expanded.
        private void show(final List<Entry> entries) {
            if (this.forgotten) {
                return;
            }
            final var existing = new HashMap<Path, PathItem>();
            getChildren().forEach(child -> existing.put(child.getValue(), (PathItem) child));
            final var items = new ArrayList<TreeItem<Path>>();
            for (final var entry : entries) {
                var item = existing.remove(entry.path());
                // paths may compare without case, so a name that changed only in case is a new item
                if (item != null && (item.directory != entry.directory() || !sameName(item.getValue(), entry.path()))) {
                    item.forget();
                    item = null;
                } else if (item != null && item.isLost()) {
                    // a folder that was deleted and created again
                    item.stopWatching();
                    item.resume();
                }
                items.add(item != null ? item : new PathItem(entry.path(), entry.directory()));
            }
            existing.values().forEach(PathItem::forget);
            update(items);
            // an empty folder loses its arrow, which the tree learns only from an event
            Event.fireEvent(this, new TreeModificationEvent<>(valueChangedEvent(), this, getValue()));
        }

        /// Replaces the children, the changed ones one by one: after a change of several at once, the tree would
        /// select another file.
        private void update(final List<TreeItem<Path>> items) {
            final var children = getChildren();
            if (children.isEmpty()) {
                children.setAll(items);
                return;
            }
            // what stays keeps its order, since folders are always sorted in the same way
            final var kept = new HashSet<>(items);
            for (var index = children.size() - 1; index >= 0; index--) {
                if (!kept.contains(children.get(index))) {
                    children.remove(index);
                }
            }
            for (var index = 0; index < items.size(); index++) {
                final var item = items.get(index);
                if (index == children.size() || children.get(index) != item) {
                    children.add(index, item);
                }
            }
        }
    }

    private static boolean sameName(final Path first, final Path second) {
        return String.valueOf(first.getFileName()).equals(String.valueOf(second.getFileName()));
    }

    /// Shows the name of a file or folder.
    private static final class PathCell extends TreeCell<Path> {

        private static final String FOLDER = "folder";
        private static final String FILE = "file";

        @Override
        protected void updateItem(final Path item, final boolean empty) {
            super.updateItem(item, empty);
            getStyleClass().removeAll(FOLDER, FILE);
            if (empty || item == null) {
                setText(null);
                return;
            }
            final var name = item.getFileName();
            setText(name == null ? item.toString() : name.toString());
            getStyleClass().add(getTreeItem() instanceof final PathItem path && path.directory ? FOLDER : FILE);
        }
    }
}
