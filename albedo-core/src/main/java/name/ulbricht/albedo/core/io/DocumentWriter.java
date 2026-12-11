package name.ulbricht.albedo.core.io;

import java.io.IOException;
import java.nio.CharBuffer;
import java.nio.charset.CodingErrorAction;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;

/// Writes text files.
///
/// The text is first written to a temporary file next to the target, which then replaces the target: a
/// failed write leaves the old file as it was.
public final class DocumentWriter {

    private DocumentWriter() {
    }

    /// Writes a text file.
    ///
    /// @param file the file to write
    /// @param content the text with `\n` as separator, the charset and the line separator to write
    /// @throws java.nio.charset.CharacterCodingException if the charset cannot hold a character of the text
    /// @throws IOException if the file cannot be written
    public static void write(final Path file, final TextFile content) throws IOException {
        final var text = content.lineSeparator().apply(content.text());
        final var buffer = content.charset().newEncoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT)
                .encode(CharBuffer.wrap(text));
        final var bytes = new byte[buffer.remaining()];
        buffer.get(bytes);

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
    }
}
