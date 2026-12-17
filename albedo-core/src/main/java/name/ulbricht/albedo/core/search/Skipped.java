package name.ulbricht.albedo.core.search;

import java.nio.file.Path;

/// A file that a search left out.
///
/// @param file the file
/// @param reason why it was left out
public record Skipped(Path file, Reason reason) {

    /// Why a file was left out.
    public enum Reason {

        /// The file is not a text file.
        BINARY,

        /// The file is larger than [FileSearch#MAX_FILE_SIZE].
        TOO_LARGE,

        /// The file or its folder could not be read.
        UNREADABLE,

        /// The file has a line that is too long for the regular expression.
        LINE_TOO_LONG
    }
}
