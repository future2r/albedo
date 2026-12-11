package name.ulbricht.albedo.core.io;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.Charset;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import name.ulbricht.albedo.core.text.LineSeparator;

/// Reads text files.
///
/// A file is read as UTF-8 if its bytes are valid UTF-8, otherwise in the charset of the operating system
/// (`native.encoding`). Files with a NUL byte in their first 8 KB are refused as binary. The first line
/// separator decides the separator of the file; files without one get the given default.
public final class DocumentReader {

    /// How many bytes at the start of a file are checked for NUL bytes.
    static final int BINARY_CHECK = 8192;

    private final Charset fallback;
    private final LineSeparator defaultSeparator;

    /// Creates a reader.
    ///
    /// @param fallback the charset for files that are not valid UTF-8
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

    /// Reads a file.
    ///
    /// @param file the file
    /// @return the text, charset and line separator of the file
    /// @throws BinaryFileException if the file is not a text file
    /// @throws IOException if the file cannot be read
    public TextFile read(final Path file) throws IOException {
        return decode(file, Files.readAllBytes(file));
    }

    /// Decodes the bytes of a file.
    ///
    /// @param file the file, for the message of an exception
    /// @param bytes the bytes of the file
    /// @return the text, charset and line separator
    /// @throws BinaryFileException if the bytes are not text
    public TextFile decode(final Path file, final byte[] bytes) throws BinaryFileException {
        for (var i = 0; i < Math.min(bytes.length, BINARY_CHECK); i++) {
            if (bytes[i] == 0) {
                throw new BinaryFileException(file);
            }
        }
        var charset = StandardCharsets.UTF_8;
        String text;
        try {
            text = StandardCharsets.UTF_8.newDecoder()
                    .onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT)
                    .decode(ByteBuffer.wrap(bytes))
                    .toString();
        } catch (CharacterCodingException _) {
            charset = this.fallback;
            text = new String(bytes, this.fallback);
        }
        final var separator = LineSeparator.detect(text).orElse(this.defaultSeparator);
        return new TextFile(LineSeparator.normalize(text), charset, separator);
    }

    private static Charset nativeCharset() {
        try {
            return Charset.forName(System.getProperty("native.encoding"), Charset.defaultCharset());
        } catch (IllegalArgumentException _) {
            return Charset.defaultCharset();
        }
    }
}
