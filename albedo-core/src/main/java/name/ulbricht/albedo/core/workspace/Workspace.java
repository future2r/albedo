package name.ulbricht.albedo.core.workspace;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.List;

import name.ulbricht.albedo.core.task.Blocking;

/// The folder the user opened, shown as a tree; its folders are listed one at a time when they are opened.
///
/// @param root the opened folder, absolute and normalized
public record Workspace(Path root) {

    private static final Comparator<Entry> ORDER = Comparator.comparing((final Entry entry) -> !entry.directory())
            .thenComparing(entry -> name(entry.path()), String.CASE_INSENSITIVE_ORDER)
            .thenComparing(entry -> name(entry.path()));

    /// Creates the workspace of a folder.
    ///
    /// @param root the opened folder
    public Workspace {
        root = root.toAbsolutePath().normalize();
    }

    /// Tells whether a file lies in the opened folder or below it.
    ///
    /// @param path the file
    /// @return `true` if the file belongs to the workspace
    public boolean contains(final Path path) {
        return path.toAbsolutePath().normalize().startsWith(this.root);
    }

    /// Lists the content of a folder: folders first, then files, each sorted by name, ignoring case.
    ///
    /// @param directory the folder
    /// @return the entries of the folder
    /// @throws IOException if the folder cannot be read
    public static List<Entry> list(final Path directory) throws IOException {
        Blocking.check("Listing " + directory);
        try (var paths = Files.list(directory)) {
            return paths.map(path -> new Entry(path, Files.isDirectory(path))).sorted(ORDER).toList();
        }
    }

    private static String name(final Path path) {
        return String.valueOf(path.getFileName());
    }

    /// A file or folder in a folder.
    ///
    /// @param path the file or folder
    /// @param directory `true` for a folder
    public record Entry(Path path, boolean directory) {
    }
}
