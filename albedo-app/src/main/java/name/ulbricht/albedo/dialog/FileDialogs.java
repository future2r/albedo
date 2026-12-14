package name.ulbricht.albedo.dialog;

import java.nio.file.Path;
import java.util.List;
import java.util.Optional;

import javafx.stage.DirectoryChooser;
import javafx.stage.FileChooser;
import javafx.stage.Window;

import name.ulbricht.albedo.Messages;
import name.ulbricht.albedo.core.settings.LastDirectories;
import name.ulbricht.albedo.core.settings.LastDirectories.Kind;

/// The dialogs that choose files to open and to save and the folder to open; they start in the directory used
/// last. Only one of them is open at a time: while one is open, asking for another returns as if it was cancelled.
public final class FileDialogs {

    private final LastDirectories directories;
    private final OneDialog one = new OneDialog();

    /// Creates the dialogs.
    ///
    /// @param directories the directories used last
    public FileDialogs(final LastDirectories directories) {
        this.directories = directories;
    }

    /// Asks for files to open.
    ///
    /// @param owner the window that owns the dialog
    /// @return the chosen files, empty if the user cancelled or another dialog is open
    public List<Path> open(final Window owner) {
        final var chooser = chooser(Messages.get("dialog.open.title"));
        final var files = this.one.show(() -> chooser.showOpenMultipleDialog(owner), null);
        if (files == null || files.isEmpty()) {
            return List.of();
        }
        final var paths = files.stream().map(file -> file.toPath()).toList();
        remember(paths.getFirst());
        return paths;
    }

    /// Asks for a folder to open. The next time the dialog starts in the folder that contains it.
    ///
    /// @param owner the window that owns the dialog
    /// @return the chosen folder, empty if the user cancelled or another dialog is open
    public Optional<Path> openFolder(final Window owner) {
        final var chooser = new DirectoryChooser();
        chooser.setTitle(Messages.get("dialog.folder.title"));
        this.directories.get(Kind.FOLDER).map(Path::toFile).ifPresent(chooser::setInitialDirectory);
        final var folder = Optional.ofNullable(this.one.show(() -> chooser.showDialog(owner), null))
                .map(chosen -> chosen.toPath());
        folder.ifPresent(chosen -> this.directories.remember(Kind.FOLDER,
                Optional.ofNullable(chosen.toAbsolutePath().getParent()).orElse(chosen)));
        return folder;
    }

    /// Asks for the file to save a document in.
    ///
    /// @param owner the window that owns the dialog
    /// @param current the document's file, or empty for a new document
    /// @param name the name to suggest
    /// @return the chosen file, empty if the user cancelled or another dialog is open
    public Optional<Path> save(final Window owner, final Optional<Path> current, final String name) {
        final var chooser = chooser(Messages.get("dialog.save.title"));
        current.map(Path::getParent).map(Path::toFile).ifPresent(chooser::setInitialDirectory);
        chooser.setInitialFileName(name);
        final var file = Optional.ofNullable(this.one.show(() -> chooser.showSaveDialog(owner), null))
                .map(chosen -> chosen.toPath());
        file.ifPresent(this::remember);
        return file;
    }

    private FileChooser chooser(final String title) {
        final var chooser = new FileChooser();
        chooser.setTitle(title);
        this.directories.get(Kind.FILE).map(Path::toFile).ifPresent(chooser::setInitialDirectory);
        return chooser;
    }

    private void remember(final Path file) {
        final var directory = file.toAbsolutePath().getParent();
        if (directory != null) {
            this.directories.remember(Kind.FILE, directory);
        }
    }
}
