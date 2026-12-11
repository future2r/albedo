package name.ulbricht.albedo.core.io;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.TimeUnit;

import name.ulbricht.albedo.core.task.TaskService;
import name.ulbricht.albedo.core.text.Bom;
import name.ulbricht.albedo.core.text.Encoding;
import name.ulbricht.albedo.core.text.LineSeparator;
import name.ulbricht.albedo.core.text.Unmappable;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

final class DocumentIoTest {

    private static final String TEXT = "Grüße, €uro 𝄞\nzweite Zeile\n";

    private final DocumentReader reader = new DocumentReader(StandardCharsets.ISO_8859_1, LineSeparator.LF);

    @TempDir
    private Path directory;

    static List<Encoding> unicode() {
        return List.of(new Encoding(StandardCharsets.UTF_8, true), new Encoding(StandardCharsets.UTF_16LE, true),
                new Encoding(StandardCharsets.UTF_16BE, true), new Encoding(Charset.forName("UTF-32LE"), true),
                new Encoding(Charset.forName("UTF-32BE"), true));
    }

    @ParameterizedTest
    @MethodSource("unicode")
    void aByteOrderMarkNamesTheCharset(final Encoding encoding) throws IOException {
        final var bytes = concat(Bom.of(encoding.charset()), TEXT.replace("\n", "\r\n").getBytes(encoding.charset()));
        final var file = write("text.txt", bytes);
        assertEquals(new TextFile(TEXT, encoding, LineSeparator.CRLF), this.reader.read(file));

        DocumentWriter.write(file, new TextFile(TEXT, encoding, LineSeparator.CRLF));
        assertArrayEquals(bytes, Files.readAllBytes(file), "written as it was read");
    }

    @Test
    void validUtf8IsReadAsUtf8() throws IOException {
        final var file = write("text.txt", TEXT.getBytes(StandardCharsets.UTF_8));
        assertEquals(new TextFile(TEXT, Encoding.UTF_8, LineSeparator.LF), this.reader.read(file));
    }

    @Test
    void otherBytesAreReadWithTheFallback() throws IOException {
        final var file = write("text.txt", "Grüße\rzwei".getBytes(StandardCharsets.ISO_8859_1));
        assertEquals(new TextFile("Grüße\nzwei", new Encoding(StandardCharsets.ISO_8859_1, false), LineSeparator.CR),
                this.reader.read(file));
    }

    @Test
    void theMostFrequentSeparatorWinsMixedSeparators() throws IOException {
        final var file = write("mixed.txt", "a\nb\r\nc\r\nd".getBytes(StandardCharsets.US_ASCII));
        assertEquals(new TextFile("a\nb\nc\nd", Encoding.UTF_8, LineSeparator.CRLF, true, false),
                this.reader.read(file));
    }

    @Test
    void aSingleLineGetsTheDefaultSeparator() throws IOException {
        final var crlf = new DocumentReader(StandardCharsets.UTF_8, LineSeparator.CRLF);
        assertEquals(LineSeparator.CRLF, crlf.read(write("one.txt", new byte[] {'a'})).lineSeparator());
    }

    @Test
    void readingInAChosenCharset() throws IOException {
        final var bytes = concat(Bom.of(StandardCharsets.UTF_8), "ä".getBytes(StandardCharsets.UTF_8));
        final var file = write("text.txt", bytes);
        assertEquals(new TextFile("ä", new Encoding(StandardCharsets.UTF_8, true), LineSeparator.LF),
                this.reader.read(file, StandardCharsets.UTF_8));
        assertEquals(new TextFile("ï»¿Ã¤", new Encoding(StandardCharsets.ISO_8859_1, false), LineSeparator.LF),
                this.reader.read(file, StandardCharsets.ISO_8859_1));
        final var bad = this.reader.read(write("bad.txt", new byte[] {(byte) 0xE4}), StandardCharsets.UTF_8);
        assertEquals(new TextFile("\uFFFD", Encoding.UTF_8, LineSeparator.LF, false, true), bad,
                "the replaced byte is reported");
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
        DocumentWriter.write(file, new TextFile("ä\nb\n", new Encoding(StandardCharsets.ISO_8859_1, false),
                LineSeparator.CRLF));
        assertArrayEquals(new byte[] {(byte) 0xE4, '\r', '\n', 'b', '\r', '\n'}, Files.readAllBytes(file));
        DocumentWriter.write(file, new TextFile("new", Encoding.UTF_8, LineSeparator.LF));
        assertEquals("new", Files.readString(file));
        try (var files = Files.list(this.directory)) {
            assertEquals(1, files.count(), "no temporary file is left");
        }
    }

    @Test
    void unmappableCharactersStopTheWritingUnlessReplaced() throws IOException {
        final var file = write("out.txt", "old".getBytes(StandardCharsets.US_ASCII));
        final var ascii = new TextFile("a€\nb€c", new Encoding(StandardCharsets.US_ASCII, false), LineSeparator.LF);
        final var e = assertThrows(UnmappableException.class, () -> DocumentWriter.write(file, ascii));
        assertEquals(StandardCharsets.US_ASCII, e.charset());
        assertEquals(List.of(new Unmappable(1, 2, '€'), new Unmappable(2, 2, '€')), e.characters());
        assertEquals("old", Files.readString(file));

        assertEquals("a?\nb?c", DocumentWriter.write(file, ascii, true), "the text as written");
        assertEquals("a?\nb?c", Files.readString(file));
    }

    @Test
    void aLargeFileIsReadAndWrittenInPiecesWithProgress() throws Exception {
        final var text = "0123456789abcdef\n".repeat(200_000);
        final var file = write("large.txt", text.getBytes(StandardCharsets.US_ASCII));
        try (var tasks = new TaskService()) {
            final var reading = tasks.run("Reading", () -> this.reader.read(file));
            assertEquals(text, reading.result().get(10, TimeUnit.SECONDS).text());
            assertEquals(-1.0, reading.progress(), "decoding, the last step, has no known length");

            final var copy = this.directory.resolve("copy.txt");
            final var writing = tasks.run("Writing", () -> DocumentWriter.write(copy,
                    new TextFile(text, Encoding.UTF_8, LineSeparator.LF), false));
            writing.result().get(10, TimeUnit.SECONDS);
            assertEquals(1.0, writing.progress());
            assertEquals(text, Files.readString(copy));
        }
    }

    private Path write(final String name, final byte[] bytes) throws IOException {
        return Files.write(this.directory.resolve(name), bytes);
    }

    private static byte[] concat(final byte[] first, final byte[] second) {
        final var out = new ByteArrayOutputStream();
        out.writeBytes(first);
        out.writeBytes(second);
        return out.toByteArray();
    }
}
