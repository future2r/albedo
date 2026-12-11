package name.ulbricht.albedo.core.io;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.CharBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CodingErrorAction;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;

import name.ulbricht.albedo.core.text.Bom;
import name.ulbricht.albedo.core.text.Unmappable;

/// Writes text files.
///
/// The text is first written to a temporary file next to the target, which then replaces the target: a
/// failed write leaves the old file as it was.
public final class DocumentWriter {

    /// How many characters a charset cannot hold are reported at most.
    static final int UNMAPPABLE_LIMIT = 100;

    private DocumentWriter() {
    }

    /// Writes a text file; characters the charset cannot hold stop the writing.
    ///
    /// @param file the file to write
    /// @param content the text with `\n` as separator, the encoding and the line separator to write
    /// @throws UnmappableException if the charset cannot hold a character of the text
    /// @throws IOException if the file cannot be written
    public static void write(final Path file, final TextFile content) throws IOException {
        write(file, content, false);
    }

    /// Writes a text file.
    ///
    /// @param file the file to write
    /// @param content the text with `\n` as separator, the encoding and the line separator to write
    /// @param replaceUnmappable `true` to write characters the charset cannot hold as its replacement
    ///     (usually `?`), `false` to stop with an [UnmappableException]
    /// @return the text as the file holds it now, with `\n` as separator: with the substitutes if characters were
    ///     replaced
    /// @throws UnmappableException if the charset cannot hold a character of the text
    /// @throws IOException if the file cannot be written
    public static String write(final Path file, final TextFile content, final boolean replaceUnmappable)
            throws IOException {
        final var encoding = content.encoding();
        final var text = content.lineSeparator().apply(content.text());
        final var action = replaceUnmappable ? CodingErrorAction.REPLACE : CodingErrorAction.REPORT;
        final var buffer = encode(text, content, action);
        final var bom = encoding.bom() ? Bom.of(encoding.charset()) : new byte[0];
        final var bytes = new byte[bom.length + buffer.remaining()];
        System.arraycopy(bom, 0, bytes, 0, bom.length);
        buffer.get(bytes, bom.length, buffer.remaining());

        final var target = file.toAbsolutePath();
        final var temp = Files.createTempFile(target.getParent(), "." + target.getFileName(), ".tmp");
        try {
            Files.write(temp, bytes);
            try {
                Files.move(temp, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            } catch (AtomicMoveNotSupportedException _) {
                Files.move(temp, target, StandardCopyOption.REPLACE_EXISTING);
            }
        } finally {
            Files.deleteIfExists(temp);
        }
        return replaceUnmappable ? Unmappable.replace(content.text(), encoding.charset()) : content.text();
    }

    private static ByteBuffer encode(final String text, final TextFile content,
            final CodingErrorAction action) throws UnmappableException {
        final var charset = content.encoding().charset();
        try {
            return charset.newEncoder()
                    .onMalformedInput(action)
                    .onUnmappableCharacter(action)
                    .encode(CharBuffer.wrap(text));
        } catch (CharacterCodingException _) {
            throw new UnmappableException(charset, Unmappable.find(content.text(), charset, UNMAPPABLE_LIMIT));
        }
    }
}
