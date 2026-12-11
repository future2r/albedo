package name.ulbricht.albedo.core.text;

import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;

/// Byte order marks: the bytes at the start of a file that name its Unicode charset.
public final class Bom {

    /// A charset and its byte order mark.
    private record Mark(Charset charset, byte[] bytes) {

        boolean startOf(final byte[] content) {
            return content.length >= this.bytes.length
                    && Arrays.equals(content, 0, this.bytes.length, this.bytes, 0, this.bytes.length);
        }
    }

    // UTF-32 LE first: its mark starts with the mark of UTF-16 LE
    private static final List<Mark> MARKS = List.of(
            new Mark(Charset.forName("UTF-32LE"), new byte[] {(byte) 0xFF, (byte) 0xFE, 0, 0}),
            new Mark(Charset.forName("UTF-32BE"), new byte[] {0, 0, (byte) 0xFE, (byte) 0xFF}),
            new Mark(StandardCharsets.UTF_8, new byte[] {(byte) 0xEF, (byte) 0xBB, (byte) 0xBF}),
            new Mark(StandardCharsets.UTF_16LE, new byte[] {(byte) 0xFF, (byte) 0xFE}),
            new Mark(StandardCharsets.UTF_16BE, new byte[] {(byte) 0xFE, (byte) 0xFF}));

    private Bom() {
    }

    /// Tells whether files in a charset can start with a byte order mark that Albedo writes and reads.
    ///
    /// `UTF-16` and `UTF-32` without a byte order are not among them: they decide about the mark themselves.
    ///
    /// @param charset the charset
    /// @return `true` for UTF-8, UTF-16 LE/BE and UTF-32 LE/BE
    public static boolean supports(final Charset charset) {
        return MARKS.stream().anyMatch(mark -> mark.charset().equals(charset));
    }

    /// Finds the charset whose byte order mark starts the content.
    ///
    /// @param content the bytes of a file
    /// @return the charset, or empty if the content starts with no byte order mark
    public static Optional<Charset> detect(final byte[] content) {
        return MARKS.stream().filter(mark -> mark.startOf(content)).map(Mark::charset).findFirst();
    }

    /// Tells whether the content starts with the byte order mark of a charset.
    ///
    /// @param content the bytes of a file
    /// @param charset the charset
    /// @return `true` if the content starts with its mark
    public static boolean startsWith(final byte[] content, final Charset charset) {
        return detect(content).filter(charset::equals).isPresent();
    }

    /// Returns the byte order mark of a charset.
    ///
    /// @param charset a charset of [#supports(Charset)]
    /// @return the bytes of the mark, empty for any other charset
    public static byte[] of(final Charset charset) {
        return MARKS.stream()
                .filter(mark -> mark.charset().equals(charset))
                .map(mark -> mark.bytes().clone())
                .findFirst()
                .orElse(new byte[0]);
    }
}
