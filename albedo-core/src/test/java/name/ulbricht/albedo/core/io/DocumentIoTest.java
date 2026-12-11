package name.ulbricht.albedo.core.io;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.io.IOException;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;

import name.ulbricht.albedo.core.text.LineSeparator;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

final class DocumentIoTest {

    private final DocumentReader reader = new DocumentReader(StandardCharsets.ISO_8859_1, LineSeparator.LF);

    @TempDir
    private Path directory;

    @Test
    void validUtf8IsReadAsUtf8() throws IOException {
        final var file = write("text.txt", "Grüße\r\nzwei\r\n".getBytes(StandardCharsets.UTF_8));
        assertEquals(new TextFile("Grüße\nzwei\n", StandardCharsets.UTF_8, LineSeparator.CRLF),
                this.reader.read(file));
    }

    @Test
    void otherBytesAreReadWithTheFallback() throws IOException {
        final var file = write("text.txt", "Grüße".getBytes(StandardCharsets.ISO_8859_1));
        assertEquals(new TextFile("Grüße", StandardCharsets.ISO_8859_1, LineSeparator.LF), this.reader.read(file));
    }

    @Test
    void aSingleLineGetsTheDefaultSeparator() throws IOException {
        final var crlf = new DocumentReader(StandardCharsets.UTF_8, LineSeparator.CRLF);
        assertEquals(LineSeparator.CRLF, crlf.read(write("one.txt", new byte[] {'a'})).lineSeparator());
    }

    @Test
    void nulBytesMakeABinaryFile() throws IOException {
        final var file = write("image.bin", new byte[] {'P', 'N', 'G', 0, 1, 2});
        assertEquals(file, assertThrows(BinaryFileException.class, () -> this.reader.read(file)).file());
        final var late = new byte[DocumentReader.BINARY_CHECK + 1];
        Arrays.fill(late, (byte) 'x');
        late[DocumentReader.BINARY_CHECK] = 0;
        assertEquals(DocumentReader.BINARY_CHECK + 1, this.reader.read(write("late.txt", late)).text().length());
    }

    @Test
    void writingUsesCharsetAndSeparator() throws IOException {
        final var file = this.directory.resolve("out.txt");
        DocumentWriter.write(file, new TextFile("ä\nb\n", StandardCharsets.ISO_8859_1, LineSeparator.CRLF));
        assertArrayEquals(new byte[] {(byte) 0xE4, '\r', '\n', 'b', '\r', '\n'}, Files.readAllBytes(file));
        DocumentWriter.write(file, new TextFile("new", StandardCharsets.UTF_8, LineSeparator.LF));
        assertEquals("new", Files.readString(file));
        try (var files = Files.list(this.directory)) {
            assertEquals(1, files.count(), "no temporary file is left");
        }
    }

    @Test
    void unmappableCharactersLeaveTheFileAsItWas() throws IOException {
        final var file = write("out.txt", "old".getBytes(StandardCharsets.US_ASCII));
        assertThrows(CharacterCodingException.class, () -> DocumentWriter.write(file,
                new TextFile("€", StandardCharsets.US_ASCII, LineSeparator.LF)));
        assertEquals("old", Files.readString(file));
    }

    private Path write(final String name, final byte[] bytes) throws IOException {
        return Files.write(this.directory.resolve(name), bytes);
    }
}
