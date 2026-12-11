package name.ulbricht.albedo.core.text;

import java.nio.charset.Charset;
import java.util.ArrayList;
import java.util.List;

/// A character of a text that a charset cannot hold.
///
/// @param line the line, counted from 1
/// @param column the column, counted from 1 in characters of the line
/// @param codePoint the character
public record Unmappable(int line, int column, int codePoint) {

    /// Replaces the characters of a text that a charset cannot hold by its substitute, as the charset writes
    /// them.
    ///
    /// @param text the text
    /// @param charset the charset
    /// @return the text as it reads after it was written in the charset with substitutes
    public static String replace(final String text, final Charset charset) {
        final var encoder = charset.newEncoder();
        final var substitute = new String(encoder.replacement(), charset);
        final var result = new StringBuilder(text.length());
        for (var i = 0; i < text.length(); ) {
            final var codePoint = text.codePointAt(i);
            final var length = Character.charCount(codePoint);
            final var character = text.substring(i, i + length);
            result.append(codePoint == '\n' || encoder.canEncode(character) ? character : substitute);
            i += length;
        }
        return result.toString();
    }

    /// Finds the characters of a text that a charset cannot hold.
    ///
    /// @param text the text with `\n` as line separator
    /// @param charset the charset
    /// @param limit how many characters to report at most
    /// @return the characters in the order of the text
    public static List<Unmappable> find(final String text, final Charset charset, final int limit) {
        final var encoder = charset.newEncoder();
        final var found = new ArrayList<Unmappable>();
        var line = 1;
        var lineStart = 0;
        for (var i = 0; i < text.length() && found.size() < limit; ) {
            final var codePoint = text.codePointAt(i);
            final var length = Character.charCount(codePoint);
            if (codePoint == '\n') {
                line++;
                lineStart = i + 1;
            } else if (!encoder.canEncode(text.substring(i, i + length))) {
                found.add(new Unmappable(line, i - lineStart + 1, codePoint));
            }
            i += length;
        }
        return List.copyOf(found);
    }
}
