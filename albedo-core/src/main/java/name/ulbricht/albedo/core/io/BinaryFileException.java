package name.ulbricht.albedo.core.io;

import java.io.IOException;
import java.io.Serial;
import java.nio.file.Path;

/// Thrown when a file to open is not a text file.
public final class BinaryFileException extends IOException {

    @Serial
    private static final long serialVersionUID = 1L;

    /// The file that is not a text file.
    private final transient Path file;

    /// Creates the exception.
    ///
    /// @param file the file that is not a text file
    public BinaryFileException(final Path file) {
        super("Not a text file: " + file);
        this.file = file;
    }

    /// Returns the file that is not a text file.
    ///
    /// @return the file
    public Path file() {
        return this.file;
    }
}
