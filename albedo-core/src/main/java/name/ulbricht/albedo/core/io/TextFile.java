package name.ulbricht.albedo.core.io;

import java.nio.charset.Charset;
import java.util.Objects;

import name.ulbricht.albedo.core.text.LineSeparator;

/// The content of a text file as the editor sees it.
///
/// @param text the text, with `\n` as the only line separator
/// @param charset the charset of the file
/// @param lineSeparator the line separator of the file
public record TextFile(String text, Charset charset, LineSeparator lineSeparator) {

    /// Checks the components.
    public TextFile {
        Objects.requireNonNull(text, "text");
        Objects.requireNonNull(charset, "charset");
        Objects.requireNonNull(lineSeparator, "lineSeparator");
    }
}
