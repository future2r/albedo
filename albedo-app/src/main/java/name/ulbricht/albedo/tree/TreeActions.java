package name.ulbricht.albedo.tree;

import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.Callable;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.function.Consumer;

import javafx.application.Platform;
import javafx.scene.Node;
import javafx.scene.control.TreeCell;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyEvent;
import javafx.scene.input.MouseButton;
import javafx.scene.input.MouseEvent;
import javafx.stage.Window;

import name.ulbricht.albedo.Errors;
import name.ulbricht.albedo.Messages;
import name.ulbricht.albedo.Views;
import name.ulbricht.albedo.core.task.TaskService;
import name.ulbricht.albedo.core.workspace.FileOperations;
import name.ulbricht.albedo.core.workspace.Workspace;
import name.ulbricht.albedo.core.workspace.Workspace.Entry;
import name.ulbricht.albedo.dialog.ConfirmDialog;
import name.ulbricht.albedo.dialog.ErrorDialog;
import name.ulbricht.albedo.dialog.NameDialog;
import name.ulbricht.albedo.tabs.EditorTabs;
import name.ulbricht.albedo.theme.ThemeManager;

/// The file operations of the tree: new file, new folder, rename (F2), delete (Delete) and show in the file manager,
/// in the context menu of the tree.
///
/// Each operation works on the disk in the background. The open documents follow a file that was renamed or deleted,
/// and the tree shows the result at once and selects it.
public final class TreeActions {

    private static final Executor FX = Platform::runLater;

    private final WorkspaceTree tree;
    private final EditorTabs tabs;
    private final TaskService tasks;
    private final ThemeManager themes;
    private final FileManager files;
    // from the key or the menu item until the question is answered
    private boolean deleting;
    private PathChanges changes = PathChanges.NONE;

    private TreeActions(final WorkspaceTree tree, final EditorTabs tabs, final TaskService tasks,
            final ThemeManager themes, final FileManager files) {
        this.tree = tree;
        this.tabs = tabs;
        this.tasks = tasks;
        this.themes = themes;
        this.files = files;
    }

    /// Adds the file operations to a tree: its context menu and its keys.
    ///
    /// @param tree the tree
    /// @param tabs the open documents, which follow renamed and deleted files
    /// @param tasks works on the disk in the background
    /// @param themes the theme manager, for the colours of the dialogs
    /// @param files the trash and the file manager of the system
    /// @return the operations, to run them without a dialog
    public static TreeActions install(final WorkspaceTree tree, final EditorTabs tabs, final TaskService tasks,
            final ThemeManager themes, final FileManager files) {
        final var actions = new TreeActions(tree, tabs, tasks, themes, files);
        tree.view().setContextMenu(Views.load(TreeActions.class, new TreeActionsController(actions)));
        // a click below the items selects nothing, so the menu works on the opened folder
        tree.view().addEventFilter(MouseEvent.MOUSE_PRESSED, event -> {
            if (event.getButton() == MouseButton.SECONDARY && !onItem(event.getPickResult().getIntersectedNode())) {
                tree.view().getSelectionModel().clearSelection();
            }
        });
        // keys of the tree only: as accelerators of the menu they would work in the whole window
        tree.view().addEventHandler(KeyEvent.KEY_PRESSED, event -> {
            if (event.getCode() == KeyCode.F2 && actions.changeable().isPresent()) {
                actions.askRename();
                event.consume();
            } else if (event.getCode() == KeyCode.DELETE && actions.changeable().isPresent()) {
                actions.askDelete();
                event.consume();
            }
        });
        return actions;
    }

    /// Names who follows the files and folders that are renamed or deleted, beside the open documents.
    ///
    /// @param follower receives the changes, on the JavaFX thread
    public void follow(final PathChanges follower) {
        this.changes = follower;
    }

    /// Creates an empty file and opens it.
    ///
    /// @param directory the folder of the file
    /// @param name the name of the file
    /// @return the file, empty if it could not be created
    public CompletableFuture<Optional<Path>> createFile(final Path directory, final String name) {
        return change(Messages.format("error.create", name), directory,
                () -> FileOperations.createFile(directory, name), file -> this.tabs.open(List.of(file)));
    }

    /// Creates a folder.
    ///
    /// @param directory the folder of the new folder
    /// @param name the name of the new folder
    /// @return the folder, empty if it could not be created
    public CompletableFuture<Optional<Path>> createDirectory(final Path directory, final String name) {
        return change(Messages.format("error.create", name), directory,
                () -> FileOperations.createDirectory(directory, name), _ -> { });
    }

    /// Gives a file or folder another name; the documents in it follow.
    ///
    /// @param path the file or folder
    /// @param name the new name
    /// @return the file or folder under its new name, empty if it could not be renamed
    public CompletableFuture<Optional<Path>> rename(final Path path, final String name) {
        if (busy(Messages.format("error.rename", name(path)), path)) {
            return CompletableFuture.completedFuture(Optional.empty());
        }
        return change(Messages.format("error.rename", name(path)), path.getParent(),
                () -> this.tree.watcher().released(path, () -> FileOperations.rename(path, name)),
                renamed -> {
                    this.tabs.moved(path, renamed);
                    this.changes.moved(path, renamed);
                });
    }

    /// Deletes a file or folder; the documents in it that have no unsaved changes are closed.
    ///
    /// @param path the file or folder
    /// @param toTrash `true` to move it to the trash, `false` to delete it for good
    /// @return `true` once it is deleted and the tree shows it
    public CompletableFuture<Boolean> delete(final Path path, final boolean toTrash) {
        if (busy(Messages.format("error.delete", name(path)), path)) {
            return CompletableFuture.completedFuture(false);
        }
        return this.tasks.submit(() -> this.tree.watcher().released(path, () -> {
            if (toTrash) {
                this.files.moveToTrash(path);
            } else {
                FileOperations.delete(path);
            }
            return path;
        })).handleAsync((_, error) -> {
            // also after a failure: a folder may be deleted only in part
            final var shown = this.tree.refresh(path.getParent());
            if (error != null) {
                // the documents of the files that are gone do not stay
                this.tabs.deletedInPart(path);
                failed(Messages.format("error.delete", name(path)), error);
            } else {
                this.tabs.deleted(path);
                this.changes.deleted(path);
            }
            return shown.thenApply(_ -> error == null);
        }, FX).thenCompose(deleted -> deleted);
    }

    private static boolean onItem(final Node node) {
        for (var current = node; current != null; current = current.getParent()) {
            if (current instanceof final TreeCell<?> cell) {
                return !cell.isEmpty();
            }
        }
        return false;
    }

    /// Returns the folder for something new: the selected folder, the folder of the selected file, or the opened
    /// folder; empty if no folder is open.
    Optional<Path> target() {
        return Optional.ofNullable(this.tree.workspaceProperty().get()).map(workspace -> this.tree.selected()
                .map(entry -> entry.directory() ? entry.path() : entry.path().getParent())
                .orElse(workspace.root()));
    }

    /// Returns the selected file or folder if it can be renamed or deleted, which the opened folder itself cannot.
    Optional<Path> changeable() {
        return Optional.ofNullable(this.tree.workspaceProperty().get()).map(Workspace::root)
                .flatMap(root -> this.tree.selected().map(Entry::path).filter(path -> !path.equals(root)));
    }

    /// Asks for the name of a new file and creates it.
    void askNewFile() {
        target().ifPresent(directory -> NameDialog.ask(window(), this.themes,
                Messages.format("name.newFile", name(directory)), "")
                .ifPresent(name -> createFile(directory, name)));
    }

    /// Asks for the name of a new folder and creates it.
    void askNewFolder() {
        target().ifPresent(directory -> NameDialog.ask(window(), this.themes,
                Messages.format("name.newFolder", name(directory)), "")
                .ifPresent(name -> createDirectory(directory, name)));
    }

    /// Asks for another name of the selected file or folder and renames it.
    void askRename() {
        changeable().ifPresent(path -> NameDialog.ask(window(), this.themes,
                Messages.format("name.rename", name(path)), name(path))
                .ifPresent(name -> rename(path, name)));
    }

    /// Asks before deleting; if there is no trash for it, the question says that it is for good. While it finds that
    /// out, which may take a while on a network drive, and while it asks, it does not ask again.
    void askDelete() {
        if (this.deleting) {
            return;
        }
        changeable().ifPresent(path -> {
            this.deleting = true;
            this.tasks.submit(() -> this.files.hasTrash(path)).exceptionally(_ -> false).thenAcceptAsync(toTrash -> {
                final var kind = toTrash ? "delete.trash." : "delete.permanent.";
                final boolean confirmed;
                try {
                    confirmed = ConfirmDialog.ask(window(), this.themes, Messages.format(kind + "header", name(path)),
                            Messages.get(kind + "text"), Messages.get(kind + "action"));
                } finally {
                    this.deleting = false;
                }
                if (confirmed) {
                    delete(path, toTrash);
                }
            }, FX);
        });
    }

    /// Shows the selected file or folder, or the opened folder, in the file manager.
    void show() {
        this.tree.selected().map(Entry::path)
                .or(() -> Optional.ofNullable(this.tree.workspaceProperty().get()).map(Workspace::root))
                .ifPresent(path -> this.tasks.submit(() -> {
                    this.files.show(path);
                    return null;
                }).exceptionallyAsync(error -> {
                    failed(Messages.format("error.show", name(path)), error);
                    return null;
                }, FX));
    }

    /// Changes the disk in the background, then lets the documents follow, lists the folder again and selects the
    /// result; a failure is shown.
    private CompletableFuture<Optional<Path>> change(final String failure, final Path directory,
            final Callable<Path> operation, final Consumer<Path> follow) {
        return this.tasks.submit(operation).handleAsync((path, error) -> {
            if (error != null) {
                failed(failure, error);
                return CompletableFuture.completedFuture(Optional.<Path>empty());
            }
            follow.accept(path);
            return this.tree.refresh(directory).thenCompose(_ -> this.tree.reveal(path))
                    .thenApply(_ -> Optional.of(path));
        }, FX).thenCompose(result -> result);
    }

    /// Refuses to rename or delete a file while a document in it is being saved; the save would bring it back.
    private boolean busy(final String header, final Path path) {
        if (!this.tabs.isSaving(path)) {
            return false;
        }
        ErrorDialog.show(window(), this.themes, header, Messages.get("error.saving"));
        return true;
    }

    private void failed(final String header, final Throwable error) {
        ErrorDialog.show(window(), this.themes, header, Errors.details(error));
    }

    private Window window() {
        final var scene = this.tree.view().getScene();
        return scene == null ? null : scene.getWindow();
    }

    private static String name(final Path path) {
        return path.getFileName() == null ? path.toString() : path.getFileName().toString();
    }
}
