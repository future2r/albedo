package name.ulbricht.albedo.core.workspace;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

/// Lists folders on the disk.
public final class Folders {

    private Folders() {
    }

    /// Lists what is directly in a folder. It fails in one way only, also if the folder can no longer be read after
    /// the first entries, which [Files#list(Path)] reports as an unchecked exception.
    ///
    /// @param folder the folder
    /// @return the files and folders in it, in no particular order
    /// @throws IOException if the folder cannot be read to its end
    public static List<Path> children(final Path folder) throws IOException {
        try (var children = Files.list(folder)) {
            return children.toList();
        } catch (final UncheckedIOException e) {
            throw e.getCause();
        }
    }
}
