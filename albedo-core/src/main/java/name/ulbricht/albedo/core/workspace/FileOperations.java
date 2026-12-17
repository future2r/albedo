package name.ulbricht.albedo.core.workspace;

import java.io.IOException;
import java.nio.file.AccessDeniedException;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.attribute.BasicFileAttributes;
import java.nio.file.attribute.DosFileAttributeView;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;

import name.ulbricht.albedo.core.task.Blocking;

/// Creates, renames and deletes files and folders. Each operation touches the disk and is called in the
/// background; it never replaces anything that exists.
public final class FileOperations {

    // names Windows keeps for devices, whatever the extension
    private static final Set<String> RESERVED = Set.of("CON", "PRN", "AUX", "NUL", "COM1", "COM2", "COM3", "COM4",
            "COM5", "COM6", "COM7", "COM8", "COM9", "LPT1", "LPT2", "LPT3", "LPT4", "LPT5", "LPT6", "LPT7", "LPT8",
            "LPT9");

    private FileOperations() {
    }

    /// Tells whether a text can be the name of a file or folder in a folder: not blank, no folder of its own such as
    /// `.` or `..`, no separator, no white space or dot at its end, which some systems drop, and nothing the file
    /// system refuses.
    ///
    /// @param name the name
    /// @return `true` if the name is valid
    public static boolean isValidName(final String name) {
        if (name.isBlank() || name.equals(".") || name.equals("..") || name.contains("/") || name.contains("\\")
                || name.endsWith(".") || !name.equals(name.strip())) {
            return false;
        }
        final var dot = name.indexOf('.');
        if (RESERVED.contains((dot < 0 ? name : name.substring(0, dot)).toUpperCase(Locale.ROOT))) {
            return false;
        }
        try {
            final var path = Path.of(name);
            return path.getNameCount() == 1 && path.getFileName().toString().equals(name);
        } catch (InvalidPathException _) {
            return false;
        }
    }

    /// Creates an empty file.
    ///
    /// @param directory the folder of the file
    /// @param name the name of the file
    /// @return the file
    /// @throws IOException if the file exists or cannot be created
    /// @throws IllegalArgumentException if the name is not valid
    public static Path createFile(final Path directory, final String name) throws IOException {
        Blocking.check("Creating " + name);
        return Files.createFile(child(directory, name));
    }

    /// Creates a folder.
    ///
    /// @param directory the folder of the new folder
    /// @param name the name of the new folder
    /// @return the folder
    /// @throws IOException if the folder exists or cannot be created
    /// @throws IllegalArgumentException if the name is not valid
    public static Path createDirectory(final Path directory, final String name) throws IOException {
        Blocking.check("Creating " + name);
        return Files.createDirectory(child(directory, name));
    }

    /// Gives a file or folder another name in the same folder. A name that differs only in case is given also on a
    /// file system that ignores case.
    ///
    /// @param path the file or folder
    /// @param name the new name
    /// @return the file or folder under its new name
    /// @throws IOException if another file has the name or the file cannot be renamed
    /// @throws IllegalArgumentException if the name is not valid
    public static Path rename(final Path path, final String name) throws IOException {
        Blocking.check("Renaming " + path);
        final var source = path.toAbsolutePath().normalize();
        final var target = child(source.getParent(), name);
        // paths may compare without case, names do not
        if (String.valueOf(source.getFileName()).equals(name)) {
            return source;
        }
        if (!Files.exists(target)) {
            return Files.move(source, target);
        }
        // the same file under another name, such as a hard link, is another file for the user
        if (!String.valueOf(source.getFileName()).equalsIgnoreCase(name) || !Files.isSameFile(source, target)) {
            throw new FileAlreadyExistsException(target.toString());
        }
        // only the case differs, and the file system ignores it: the move goes through a name of its own
        final var between = source.resolveSibling(".albedo" + UUID.randomUUID() + ".tmp");
        Files.move(source, between);
        try {
            return Files.move(between, target);
        } catch (final IOException e) {
            // the file keeps its old name rather than the one in between
            try {
                Files.move(between, source);
            } catch (final IOException undo) {
                e.addSuppressed(undo);
            }
            throw e;
        }
    }

    /// Deletes a file, or a folder with everything in it, for good, also what Windows marks as read-only. Links are
    /// deleted, not followed.
    ///
    /// @param path the file or folder
    /// @throws IOException if something cannot be deleted; what was deleted before stays deleted
    public static void delete(final Path path) throws IOException {
        Blocking.check("Deleting " + path);
        Files.walkFileTree(path, new SimpleFileVisitor<>() {

            @Override
            public FileVisitResult visitFile(final Path file, final BasicFileAttributes attributes)
                    throws IOException {
                deleteOne(file);
                return FileVisitResult.CONTINUE;
            }

            @Override
            public FileVisitResult postVisitDirectory(final Path directory, final IOException error)
                    throws IOException {
                if (error != null) {
                    throw error;
                }
                deleteOne(directory);
                return FileVisitResult.CONTINUE;
            }
        });
    }

    // Windows denies deleting what has the read-only attribute
    private static void deleteOne(final Path path) throws IOException {
        try {
            Files.delete(path);
        } catch (final AccessDeniedException e) {
            if (!clearReadOnly(path)) {
                throw e;
            }
            Files.delete(path);
        }
    }

    private static boolean clearReadOnly(final Path path) {
        final var dos = Files.getFileAttributeView(path, DosFileAttributeView.class, LinkOption.NOFOLLOW_LINKS);
        try {
            if (dos == null || !dos.readAttributes().isReadOnly()) {
                return false;
            }
            dos.setReadOnly(false);
            return true;
        } catch (IOException _) {
            return false;
        }
    }

    private static Path child(final Path directory, final String name) {
        if (!isValidName(name)) {
            throw new IllegalArgumentException("Invalid name: " + name);
        }
        return directory.toAbsolutePath().normalize().resolve(name);
    }
}
