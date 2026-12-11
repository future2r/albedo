package name.ulbricht.albedo.core.io;

import java.util.Objects;

import name.ulbricht.albedo.core.text.Encoding;
import name.ulbricht.albedo.core.text.LineSeparator;

/// The content of a text file as the editor sees it.
///
/// @param text the text, with `\n` as the only line separator
/// @param encoding the charset of the file and whether it starts with a byte order mark
/// @param lineSeparator the line separator to write: the one found most often in the file
/// @param mixedSeparators `true` if the file has more than one kind of line separator
/// @param replacedBytes `true` if bytes of the file were invalid in its charset and were read as U+FFFD
public record TextFile(String text, Encoding encoding, LineSeparator lineSeparator, boolean mixedSeparators,
        boolean replacedBytes) {

    /// Checks the components.
    public TextFile {
        Objects.requireNonNull(text, "text");
        Objects.requireNonNull(encoding, "encoding");
        Objects.requireNonNull(lineSeparator, "lineSeparator");
    }

    /// Creates the content of a file with a single kind of line separator.
    ///
    /// @param text the text, with `\n` as the only line separator
    /// @param encoding the charset of the file and whether it starts with a byte order mark
    /// @param lineSeparator the line separator
    public TextFile(final String text, final Encoding encoding, final LineSeparator lineSeparator) {
        this(text, encoding, lineSeparator, false, false);
    }
}
