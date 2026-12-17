package name.ulbricht.albedo.tree;

import java.awt.Desktop;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;

import name.ulbricht.albedo.Messages;

/// The trash and the file manager of the system, through `java.awt.Desktop` and the file managers of Windows and
/// macOS, which select a file they show.
final class SystemFileManager implements FileManager {

    private static final String SYSTEM = System.getProperty("os.name", "").toLowerCase(Locale.ROOT);

    @Override
    public boolean hasTrash() {
        return Desktop.isDesktopSupported() && Desktop.getDesktop().isSupported(Desktop.Action.MOVE_TO_TRASH);
    }

    @Override
    public void moveToTrash(final Path path) throws IOException {
        if (!hasTrash() || !Desktop.getDesktop().moveToTrash(path.toFile())) {
            throw new IOException(Messages.get("error.trash"));
        }
    }

    @Override
    public void show(final Path path) throws IOException {
        final var file = path.toAbsolutePath().normalize();
        if (SYSTEM.startsWith("windows")) {
            new ProcessBuilder(explorer(file, true)).start();
        } else if (SYSTEM.startsWith("mac")) {
            new ProcessBuilder("open", "-R", file.toString()).start();
        } else if (Desktop.isDesktopSupported()
                && Desktop.getDesktop().isSupported(Desktop.Action.BROWSE_FILE_DIR)) {
            Desktop.getDesktop().browseFileDirectory(file.toFile());
        } else if (Desktop.isDesktopSupported() && Desktop.getDesktop().isSupported(Desktop.Action.OPEN)) {
            Desktop.getDesktop().open((Files.isDirectory(file) ? file : file.getParent()).toFile());
        } else {
            throw new IOException(Messages.get("error.noFileManager"));
        }
    }

    @Override
    public void open(final Path folder) throws IOException {
        final var path = folder.toAbsolutePath().normalize();
        if (SYSTEM.startsWith("windows")) {
            new ProcessBuilder(explorer(path, false)).start();
        } else if (SYSTEM.startsWith("mac")) {
            new ProcessBuilder("open", path.toString()).start();
        } else if (Desktop.isDesktopSupported() && Desktop.getDesktop().isSupported(Desktop.Action.OPEN)) {
            Desktop.getDesktop().open(path.toFile());
        } else {
            throw new IOException(Messages.get("error.noFileManager"));
        }
    }

    /// Returns the command that shows a file or folder in the Explorer of Windows.
    ///
    /// @param path the file or folder
    /// @param select `true` to select it in its folder, `false` to show what is in it
    /// @return the command; the path is in quotes, since Explorer takes a comma as the end of an argument
    static List<String> explorer(final Path path, final boolean select) {
        final var quoted = "\"" + path + "\"";
        // the path is an argument of its own after the comma
        return select ? List.of("explorer.exe", "/select,", quoted) : List.of("explorer.exe", quoted);
    }
}
