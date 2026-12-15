package name.ulbricht.albedo.dialog;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;

import javafx.application.Platform;
import javafx.stage.DirectoryChooser;
import javafx.stage.FileChooser;
import javafx.stage.Window;

import name.ulbricht.albedo.Messages;
import name.ulbricht.albedo.core.settings.LastDirectories;
import name.ulbricht.albedo.core.settings.LastDirectories.Kind;
import name.ulbricht.albedo.core.task.TaskService;

/// The dialogs that choose files to open and to save and the folder to open; they start in the directory used
/// last. Only one of them is open at a time: while one is open, asking for another returns as if it was cancelled.
///
/// Whether the directory still exists is checked in the background before a dialog opens, since a network drive that
/// is gone may take long to answer. The methods are called on the JavaFX thread, and their results complete there.
public final class FileDialogs {

    private static final Executor FX = Platform::runLater;

    private final LastDirectories directories;
    private final TaskService tasks;
    private final OneDialog one = new OneDialog();

    /// Creates the dialogs.
    ///
    /// @param directories the directories used last
    /// @param tasks runs slow work in the background
    public FileDialogs(final LastDirectories directories, final TaskService tasks) {
        this.directories = directories;
        this.tasks = tasks;
    }

    /// Asks for files to open.
    ///
    /// @param owner the window that owns the dialog
    /// @return the chosen files, empty if the user cancelled or another dialog is open
    public CompletableFuture<List<Path>> open(final Window owner) {
        return directory(Kind.FILE, Optional.empty()).thenApplyAsync(directory -> {
            final var chooser = chooser(Messages.get("dialog.open.title"), directory);
            final var files = this.one.show(() -> chooser.showOpenMultipleDialog(owner), null);
            if (files == null || files.isEmpty()) {
                return List.of();
            }
            final var paths = files.stream().map(file -> file.toPath()).toList();
            remember(paths.getFirst());
            return paths;
        }, FX);
    }

    /// Asks for a folder to open. The next time the dialog starts in the folder that contains it.
    ///
    /// @param owner the window that owns the dialog
    /// @return the chosen folder, empty if the user cancelled or another dialog is open
    public CompletableFuture<Optional<Path>> openFolder(final Window owner) {
        return directory(Kind.FOLDER, Optional.empty()).thenApplyAsync(directory -> {
            final var chooser = new DirectoryChooser();
            chooser.setTitle(Messages.get("dialog.folder.title"));
            directory.map(Path::toFile).ifPresent(chooser::setInitialDirectory);
            final var folder = Optional.ofNullable(this.one.show(() -> chooser.showDialog(owner), null))
                    .map(chosen -> chosen.toPath());
            folder.ifPresent(chosen -> this.directories.remember(Kind.FOLDER,
                    Optional.ofNullable(chosen.toAbsolutePath().getParent()).orElse(chosen)));
            return folder;
        }, FX);
    }

    /// Asks for the file to save a document in. The dialog starts in the directory of the document's file, if there is
    /// one.
    ///
    /// @param owner the window that owns the dialog
    /// @param current the document's file, or empty for a new document
    /// @param name the name to suggest
    /// @return the chosen file, empty if the user cancelled or another dialog is open
    public CompletableFuture<Optional<Path>> save(final Window owner, final Optional<Path> current,
            final String name) {
        return directory(Kind.FILE, current.map(Path::getParent)).thenApplyAsync(directory -> {
            final var chooser = chooser(Messages.get("dialog.save.title"), directory);
            chooser.setInitialFileName(name);
            final var file = Optional.ofNullable(this.one.show(() -> chooser.showSaveDialog(owner), null))
                    .map(chosen -> chosen.toPath());
            file.ifPresent(this::remember);
            return file;
        }, FX);
    }

    /// Finds the directory a dialog starts in, in the background.
    ///
    /// @param kind the kind of dialog
    /// @param preferred the directory to take if it exists
    /// @return the preferred directory, otherwise the one used last, empty if neither exists
    CompletableFuture<Optional<Path>> directory(final Kind kind, final Optional<Path> preferred) {
        return this.tasks.submit(() -> preferred.filter(Files::isDirectory)
                .or(() -> this.directories.get(kind)));
    }

    private static FileChooser chooser(final String title, final Optional<Path> directory) {
        final var chooser = new FileChooser();
        chooser.setTitle(title);
        directory.map(Path::toFile).ifPresent(chooser::setInitialDirectory);
        return chooser;
    }

    private void remember(final Path file) {
        final var directory = file.toAbsolutePath().getParent();
        if (directory != null) {
            this.directories.remember(Kind.FILE, directory);
        }
    }
}
