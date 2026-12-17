package name.ulbricht.albedo.core.io;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UnsupportedEncodingException;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.nio.file.AccessDeniedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.DosFileAttributeView;
import java.nio.file.attribute.PosixFileAttributeView;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.TimeUnit;

import name.ulbricht.albedo.core.editorconfig.EditorConfig;
import name.ulbricht.albedo.core.task.TaskService;
import name.ulbricht.albedo.core.text.Bom;
import name.ulbricht.albedo.core.text.Encoding;
import name.ulbricht.albedo.core.text.LineSeparator;
import name.ulbricht.albedo.core.text.Unmappable;
import name.ulbricht.albedo.spi.Language;

import org.junit.jupiter.api.Assumptions;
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

        DocumentWriter.write(file, new TextFile(TEXT, encoding, LineSeparator.CRLF), false);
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
    void bytesTheFallbackCannotDecodeAreReported() throws IOException {
        final var file = write("text.txt", new byte[] {'a', (byte) 0xE9, 'b'});
        final var ascii = new DocumentReader(StandardCharsets.US_ASCII, LineSeparator.LF);
        final var read = ascii.read(file);
        assertEquals("a�b", read.text());
        assertEquals(StandardCharsets.US_ASCII, read.encoding().charset());
        assertTrue(read.replacedBytes(), "the user is told that bytes were replaced");
    }

    @Test
    void theMostFrequentSeparatorWinsMixedSeparators() throws IOException {
        final var file = write("mixed.txt", "a\nb\r\nc\r\nd".getBytes(StandardCharsets.US_ASCII));
        assertEquals(new TextFile("a\nb\nc\nd", Encoding.UTF_8, LineSeparator.CRLF, true, false),
                this.reader.read(file));
    }

    @Test
    void ofTheSeparatorsFoundMostOftenTheFirstOneWins() throws IOException {
        final var file = write("tie.txt", "a\rb\r\nc\r\nd\ne\nf".getBytes(StandardCharsets.US_ASCII));
        assertEquals(LineSeparator.CRLF, this.reader.read(file).lineSeparator());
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
                LineSeparator.CRLF), false);
        assertArrayEquals(new byte[] {(byte) 0xE4, '\r', '\n', 'b', '\r', '\n'}, Files.readAllBytes(file));
        DocumentWriter.write(file, new TextFile("new", Encoding.UTF_8, LineSeparator.LF), false);
        assertEquals("new", Files.readString(file));
        try (var files = Files.list(this.directory)) {
            assertEquals(1, files.count(), "no temporary file is left");
        }
    }

    @Test
    void unmappableCharactersStopTheWritingUnlessReplaced() throws IOException {
        final var file = write("out.txt", "old".getBytes(StandardCharsets.US_ASCII));
        final var ascii = new TextFile("a€\nb€c", new Encoding(StandardCharsets.US_ASCII, false), LineSeparator.LF);
        final var e = assertThrows(UnmappableException.class, () -> DocumentWriter.write(file, ascii, false));
        assertEquals(StandardCharsets.US_ASCII, e.charset());
        assertEquals(List.of(new Unmappable(1, 2, '€'), new Unmappable(2, 2, '€')), e.characters());
        assertEquals("old", Files.readString(file));

        assertEquals("a?\nb?c", DocumentWriter.write(file, ascii, true), "the text as written");
        assertEquals("a?\nb?c", Files.readString(file));
    }

    @Test
    void aCharsetThatCanOnlyBeReadStopsTheWriting() throws IOException {
        Assumptions.assumeTrue(Charset.isSupported("ISO-2022-CN"));
        final var file = write("out.txt", "old".getBytes(StandardCharsets.US_ASCII));
        final var content = new TextFile("new", new Encoding(Charset.forName("ISO-2022-CN"), false),
                LineSeparator.LF);
        for (final var replace : List.of(false, true)) {
            assertEquals("ISO-2022-CN", assertThrows(UnsupportedEncodingException.class,
                    () -> DocumentWriter.write(file, content, replace)).getMessage());
        }
        assertEquals("old", Files.readString(file));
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

    @Test
    void writingFollowsASymbolicLink() throws IOException {
        final var file = write("real.txt", "old".getBytes(StandardCharsets.UTF_8));
        final var link = this.directory.resolve("link.txt");
        try {
            Files.createSymbolicLink(link, file);
        } catch (final IOException | UnsupportedOperationException e) {
            Assumptions.abort("symbolic links cannot be created here: " + e);
        }
        DocumentWriter.write(link, new TextFile("new", Encoding.UTF_8, LineSeparator.LF), false);
        assertTrue(Files.isSymbolicLink(link), "the link stays a link");
        assertEquals("new", Files.readString(file));

        Files.delete(file);
        DocumentWriter.write(link, new TextFile("again", Encoding.UTF_8, LineSeparator.LF), false);
        assertTrue(Files.isSymbolicLink(link), "also when its file was gone");
        assertEquals("again", Files.readString(file));
    }

    @Test
    void writingKeepsThePermissionsAndAttributes() throws IOException {
        final var file = write("kept.txt", "old".getBytes(StandardCharsets.UTF_8));
        final var posix = Files.getFileAttributeView(file, PosixFileAttributeView.class) != null;
        final var dos = Files.getFileAttributeView(file, DosFileAttributeView.class) != null;
        if (posix) {
            Files.setPosixFilePermissions(file, PosixFilePermissions.fromString("rw-r--r--"));
        } else if (dos) {
            Files.setAttribute(file, "dos:hidden", true);
        }
        DocumentWriter.write(file, new TextFile("new", Encoding.UTF_8, LineSeparator.LF), false);
        assertEquals("new", Files.readString(file));
        if (posix) {
            assertEquals(PosixFilePermissions.fromString("rw-r--r--"), Files.getPosixFilePermissions(file));
        } else if (dos) {
            assertEquals(Boolean.TRUE, Files.getAttribute(file, "dos:hidden"));
        }
    }

    @Test
    void aFileProtectedAgainstWritingIsNotReplaced() throws IOException {
        final var file = write("protected.txt", "old".getBytes(StandardCharsets.UTF_8));
        assertTrue(file.toFile().setReadOnly());
        try {
            Assumptions.assumeFalse(Files.isWritable(file), "the administrator may write every file");
            final var content = new TextFile("new", Encoding.UTF_8, LineSeparator.LF);
            assertThrows(AccessDeniedException.class, () -> DocumentWriter.write(file, content, false));
            assertEquals("old", Files.readString(file));
            try (var files = Files.list(this.directory)) {
                assertEquals(List.of(file), files.toList(), "no temporary file is left");
            }
        } finally {
            assertTrue(file.toFile().setWritable(true));
        }
    }

    @Test
    void aNewFileHasThePermissionsOfEveryNewFile() throws IOException {
        Assumptions.assumeTrue(Files.getFileAttributeView(this.directory, PosixFileAttributeView.class) != null);
        final var other = write("other.txt", new byte[0]);
        final var file = this.directory.resolve("new.txt");
        DocumentWriter.write(file, new TextFile("new", Encoding.UTF_8, LineSeparator.LF), false);
        assertEquals(Files.getPosixFilePermissions(other), Files.getPosixFilePermissions(file));
    }

    @Test
    void aFileWithALongNameIsWritten() throws IOException {
        final var file = write("x".repeat(250) + ".txt", "old".getBytes(StandardCharsets.UTF_8));
        DocumentWriter.write(file, new TextFile("new", Encoding.UTF_8, LineSeparator.LF), false);
        assertEquals("new", Files.readString(file));
    }

    @Test
    void theLanguageTakesPartInFindingTheCharset() throws IOException {
        final var latin = "caf\u00e9".getBytes(StandardCharsets.ISO_8859_1);
        final var declaring = new Declaring();
        final var file = write("declared.txt", latin);
        assertEquals(new Encoding(StandardCharsets.UTF_16BE, false),
                this.reader.read(file, Optional.of(declaring)).encoding(), "the declared charset comes first");
        final var wide = write("wide.txt", "caf\u00e9".getBytes(StandardCharsets.UTF_16BE));
        assertEquals("caf\u00e9", this.reader.read(wide, Optional.of(declaring)).text(),
                "zero bytes are no binary file if the charset is declared");

        final var unknown = write("fallback.txt", latin);
        final var withFallback = new DocumentReader(StandardCharsets.US_ASCII, LineSeparator.LF);
        assertEquals(StandardCharsets.ISO_8859_1, withFallback.read(unknown, Optional.of(new Falling())).encoding()
                .charset(), "the fallback of the language comes before the one of the reader");
        assertEquals(StandardCharsets.US_ASCII, withFallback.read(unknown).encoding().charset());

        final var valid = write("valid.txt", "caf\u00e9".getBytes(StandardCharsets.UTF_8));
        assertEquals(Encoding.UTF_8, withFallback.read(valid, Optional.of(new Falling())).encoding(),
                "valid UTF-8 comes before the fallback");
    }

    @Test
    void theEditorConfigCharsetComesAfterWhatTheFileSays() throws IOException {
        final var latin = new EditorConfig(Map.of("charset", "latin1", "end_of_line", "crlf"), List.of());
        final var configured = new DocumentReader(StandardCharsets.US_ASCII, LineSeparator.LF).with(latin);
        final var bytes = "café".getBytes(StandardCharsets.ISO_8859_1);
        assertEquals(new TextFile("café", new Encoding(StandardCharsets.ISO_8859_1, false), LineSeparator.CRLF),
                configured.read(write("latin.txt", bytes)),
                "before the fallback of the reader, and its separator for a single line");
        assertEquals(Encoding.UTF_8, configured.read(write("utf8.txt", "café".getBytes(StandardCharsets.UTF_8)))
                .encoding(), "valid UTF-8 comes first");
        final var marked = concat(Bom.of(StandardCharsets.UTF_8), "a".getBytes(StandardCharsets.UTF_8));
        assertEquals(new Encoding(StandardCharsets.UTF_8, true), configured.read(write("bom.txt", marked)).encoding());
        assertEquals(LineSeparator.LF, configured.read(write("lines.txt", "a\nb".getBytes(StandardCharsets.UTF_8)))
                .lineSeparator(), "a file with more lines keeps its separator");

        final var utf8 = new DocumentReader(StandardCharsets.US_ASCII, LineSeparator.LF)
                .with(new EditorConfig(Map.of("charset", "utf-8"), List.of()));
        assertEquals(StandardCharsets.ISO_8859_1, utf8.read(write("invalid.txt", bytes), Optional.of(new Falling()))
                .encoding().charset(), "UTF-8 that is not valid leaves the fallback of the language");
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

    /// A language whose files declare UTF-16BE.
    private static final class Declaring implements Language {

        @Override
        public String id() {
            return "declaring";
        }

        @Override
        public String displayName() {
            return "Declaring";
        }

        @Override
        public Set<String> extensions() {
            return Set.of();
        }

        @Override
        public Optional<Charset> declaredCharset(final byte[] head) {
            return Optional.of(StandardCharsets.UTF_16BE);
        }
    }

    /// A language whose files are ISO-8859-1 if they are not UTF-8.
    private static final class Falling implements Language {

        @Override
        public String id() {
            return "falling";
        }

        @Override
        public String displayName() {
            return "Falling";
        }

        @Override
        public Set<String> extensions() {
            return Set.of();
        }

        @Override
        public Optional<Charset> fallbackCharset() {
            return Optional.of(StandardCharsets.ISO_8859_1);
        }
    }
}
