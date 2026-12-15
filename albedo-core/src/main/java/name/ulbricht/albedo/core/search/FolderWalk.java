package name.ulbricht.albedo.core.search;

import java.io.IOException;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.function.Consumer;
import java.util.function.Predicate;

import name.ulbricht.albedo.core.task.Blocking;
import name.ulbricht.albedo.core.task.TaskService;

/// Walks the files of a folder the way a search and the index of the files see them: hidden files and folders
/// (whose name starts with `.` or that the system hides) and what a [FileFilter] leaves out are skipped, and a folder
/// that is left out is not entered. Symbolic links are not followed: a link is neither a file nor a folder.
public final class FolderWalk {

    private FolderWalk() {
    }

    /// Walks the files below a folder. Inside a task the walk stops when the task is cancelled.
    ///
    /// @param root the folder the filter sees the paths relative to, absolute and normalized
    /// @param start the folder to walk, `root` or a folder in it; it is entered even if the filter leaves it out
    /// @param filter which files and folders to take
    /// @param file receives each file that is taken, in no particular order; `false` stops the walk
    /// @param unreadable receives each file or folder below `start` that cannot be read
    /// @throws IOException if `start` cannot be read
    public static void walk(final Path root, final Path start, final FileFilter filter, final Predicate<Path> file,
            final Consumer<Path> unreadable) throws IOException {
        Blocking.check("Walking " + start);
        Files.walkFileTree(start, new SimpleFileVisitor<>() {

            @Override
            public FileVisitResult preVisitDirectory(final Path directory, final BasicFileAttributes attributes) {
                TaskService.checkCancelled();
                if (directory.equals(start)) {
                    return FileVisitResult.CONTINUE;
                }
                return isHidden(directory) || !filter.acceptsFolder(relative(root, directory))
                        ? FileVisitResult.SKIP_SUBTREE : FileVisitResult.CONTINUE;
            }

            @Override
            public FileVisitResult visitFile(final Path path, final BasicFileAttributes attributes) {
                if (attributes.isRegularFile() && !isHidden(path) && filter.acceptsFile(relative(root, path))) {
                    return file.test(path) ? FileVisitResult.CONTINUE : FileVisitResult.TERMINATE;
                }
                return FileVisitResult.CONTINUE;
            }

            @Override
            public FileVisitResult visitFileFailed(final Path path, final IOException error) throws IOException {
                if (path.equals(start)) {
                    throw error;
                }
                unreadable.accept(path);
                return FileVisitResult.CONTINUE;
            }

            @Override
            public FileVisitResult postVisitDirectory(final Path directory, final IOException error)
                    throws IOException {
                // the folder could not be read to its end
                return error == null ? FileVisitResult.CONTINUE : visitFileFailed(directory, error);
            }
        });
    }

    /// Tells whether a file or folder is hidden: its name starts with `.` or the system hides it. One whose
    /// attributes cannot be read counts as not hidden.
    ///
    /// @param path the file or folder
    /// @return `true` if it is hidden
    public static boolean isHidden(final Path path) {
        final var name = path.getFileName();
        if (name != null && name.toString().startsWith(".")) {
            return true;
        }
        try {
            return Files.isHidden(path);
        } catch (IOException _) {
            return false;
        }
    }

    /// Returns the path of a file relative to a folder, with `/` as separator, as a [FileFilter] matches it.
    ///
    /// @param root the folder
    /// @param path a file or folder in it
    /// @return the relative path
    public static String relative(final Path root, final Path path) {
        return root.relativize(path).toString().replace(path.getFileSystem().getSeparator(), "/");
    }
}
