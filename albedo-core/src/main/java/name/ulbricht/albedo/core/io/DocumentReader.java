package name.ulbricht.albedo.core.io;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.Charset;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import name.ulbricht.albedo.core.text.Bom;
import name.ulbricht.albedo.core.text.Encoding;
import name.ulbricht.albedo.core.text.LineSeparator;
import name.ulbricht.albedo.core.text.LineSeparators;

/// Reads text files.
///
/// The charset is found in this order: a byte order mark, then UTF-8 if the bytes are valid UTF-8, then the
/// fallback charset (by default the charset of the operating system, `native.encoding`). Files without a byte
/// order mark of UTF-16 or UTF-32 that have a NUL byte in their first 8 KB are refused as binary. The line
/// separator found most often becomes the separator of the file; files with a single line get the default.
public final class DocumentReader {

    /// How many bytes at the start of a file are checked for NUL bytes.
    static final int BINARY_CHECK = 8192;

    private final Charset fallback;
    private final LineSeparator defaultSeparator;

    /// Creates a reader.
    ///
    /// @param fallback the charset for files without a byte order mark that are not valid UTF-8
    /// @param defaultSeparator the separator of files that have only one line
    public DocumentReader(final Charset fallback, final LineSeparator defaultSeparator) {
        this.fallback = fallback;
        this.defaultSeparator = defaultSeparator;
    }

    /// Creates a reader with the charset and the line separator of the operating system.
    ///
    /// @return the reader
    public static DocumentReader system() {
        return new DocumentReader(nativeCharset(), LineSeparator.system());
    }

    /// Reads a file and finds its charset.
    ///
    /// @param file the file
    /// @return the text, encoding and line separator of the file
    /// @throws BinaryFileException if the file is not a text file
    /// @throws IOException if the file cannot be read
    public TextFile read(final Path file) throws IOException {
        return decode(file, Files.readAllBytes(file));
    }

    /// Reads a file in a charset the user chose; bytes that are invalid in it become replacement characters, and
    /// [TextFile#replacedBytes()] tells about it.
    ///
    /// @param file the file
    /// @param charset the charset
    /// @return the text, encoding and line separator of the file
    /// @throws IOException if the file cannot be read
    public TextFile read(final Path file, final Charset charset) throws IOException {
        return decode(Files.readAllBytes(file), charset);
    }

    /// Decodes the bytes of a file and finds their charset.
    ///
    /// @param file the file, for the message of an exception
    /// @param bytes the bytes of the file
    /// @return the text, encoding and line separator
    /// @throws BinaryFileException if the bytes are not text
    public TextFile decode(final Path file, final byte[] bytes) throws BinaryFileException {
        final var marked = Bom.detect(bytes);
        if (marked.isPresent()) {
            return decode(bytes, marked.get());
        }
        for (var i = 0; i < Math.min(bytes.length, BINARY_CHECK); i++) {
            if (bytes[i] == 0) {
                throw new BinaryFileException(file);
            }
        }
        try {
            return content(strict(StandardCharsets.UTF_8, ByteBuffer.wrap(bytes)), Encoding.UTF_8, false);
        } catch (CharacterCodingException _) {
            return content(new String(bytes, this.fallback), new Encoding(this.fallback, false), false);
        }
    }

    /// Decodes the bytes of a file in a given charset; a byte order mark of that charset is skipped. Bytes that are
    /// invalid in the charset become U+FFFD, and [TextFile#replacedBytes()] tells about it.
    ///
    /// @param bytes the bytes of the file
    /// @param charset the charset
    /// @return the text, encoding and line separator
    public TextFile decode(final byte[] bytes, final Charset charset) {
        final var bom = Bom.supports(charset) && Bom.startsWith(bytes, charset);
        final var skip = bom ? Bom.of(charset).length : 0;
        final var encoding = new Encoding(charset, bom);
        try {
            return content(strict(charset, ByteBuffer.wrap(bytes, skip, bytes.length - skip)), encoding, false);
        } catch (CharacterCodingException _) {
            return content(new String(bytes, skip, bytes.length - skip, charset), encoding, true);
        }
    }

    private static String strict(final Charset charset, final ByteBuffer bytes) throws CharacterCodingException {
        return charset.newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT)
                .decode(bytes)
                .toString();
    }

    private TextFile content(final String text, final Encoding encoding, final boolean replaced) {
        final var separators = LineSeparators.of(text, this.defaultSeparator);
        return new TextFile(LineSeparator.normalize(text), encoding, separators.dominant(), separators.mixed(),
                replaced);
    }

    private static Charset nativeCharset() {
        try {
            return Charset.forName(System.getProperty("native.encoding"), Charset.defaultCharset());
        } catch (IllegalArgumentException _) {
            return Charset.defaultCharset();
        }
    }
}
