package name.ulbricht.albedo.tree;

import java.awt.Desktop;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.List;
import java.util.Locale;

import name.ulbricht.albedo.Messages;

/// The trash and the file manager of the system, through `java.awt.Desktop` and the file managers of Windows and
/// macOS, which select a file they show.
final class SystemFileManager implements FileManager {

    private static final String SYSTEM = System.getProperty("os.name", "").toLowerCase(Locale.ROOT);

    @Override
    public boolean hasTrash(final Path path) {
        if (!Desktop.isDesktopSupported() || !Desktop.getDesktop().isSupported(Desktop.Action.MOVE_TO_TRASH)) {
            return false;
        }
        try {
            return !isLink(path) && (!SYSTEM.startsWith("windows") || onDriveWithRecycleBin(path));
        } catch (IOException _) {
            return false;
        }
    }

    /// Tells whether a path is a symbolic link or a junction of Windows.
    ///
    /// @param path the path
    /// @return `true` if it leads to another file or folder
    /// @throws IOException if the path cannot be read
    static boolean isLink(final Path path) throws IOException {
        final var attributes = Files.readAttributes(path, BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS);
        if (attributes.isSymbolicLink()) {
            return true;
        }
        // a junction is something other, but so may be a file that a cloud service keeps
        final var file = path.toAbsolutePath();
        return attributes.isOther()
                && !file.toRealPath().equals(file.getParent().toRealPath().resolve(file.getFileName()));
    }

    // a folder above may be a link to another drive, and a drive may stand for a folder of another one
    private static boolean onDriveWithRecycleBin(final Path path) throws IOException {
        final var file = path.toAbsolutePath();
        return hasRecycleBin(file.getRoot()) && hasRecycleBin(file.toRealPath().getRoot());
    }

    /// Tells whether a drive of Windows has a recycle bin. Without one, such as on a network drive, Windows deletes a
    /// file for good when it is moved to the trash, and reports that as a success.
    ///
    /// @param drive the root folder of the drive
    /// @return `true` if it has one
    static boolean hasRecycleBin(final Path drive) {
        // the share of a whole drive shows the folder of that drive, but Windows does not use it
        return !WindowsDrives.isRemote(drive) && Files.isDirectory(drive.resolve("$Recycle.Bin"));
    }

    @Override
    public void moveToTrash(final Path path) throws IOException {
        if (!hasTrash(path) || !Desktop.getDesktop().moveToTrash(path.toFile())) {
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
