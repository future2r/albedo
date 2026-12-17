package name.ulbricht.albedo.core.validation;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

import name.ulbricht.albedo.core.io.DocumentReader;
import name.ulbricht.albedo.core.testing.TestLanguage;
import name.ulbricht.albedo.core.text.LineSeparator;
import name.ulbricht.albedo.spi.ValidationContext;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

final class FolderContextTest {

    private final AtomicInteger reads = new AtomicInteger();
    private final DocumentReader reader = new DocumentReader(StandardCharsets.ISO_8859_1, LineSeparator.LF);
    private final DiskTexts disk = new DiskTexts(file -> {
        this.reads.incrementAndGet();
        return this.reader.read(file, Optional.of(TestLanguage.of("t"))).text();
    });

    @TempDir
    private Path directory;

    @Test
    void siblingsAreTheOtherFilesAndTheOpenDocuments() throws IOException {
        final var file = write("a.t", "own");
        write("b.t", "b");
        write("c.x", "c");
        Files.createDirectory(this.directory.resolve("folder.t"));
        final var context = new FolderContext(file, Map.of("unsaved.t", List.of("u")), this.disk);
        assertFalse(context.used(), "nothing asked yet");
        assertEquals(Optional.of("a.t"), context.fileName());
        assertEquals(List.of("b.t", "c.x", "unsaved.t"), context.siblings(), "sorted, without folders and itself");
        assertTrue(context.used());
    }

    @Test
    void foldersAreListedToo() throws IOException {
        final var file = write("a.t", "own");
        Files.createDirectory(this.directory.resolve("sub"));
        Files.createDirectory(this.directory.resolve("docs"));
        final var context = new FolderContext(file, Map.of("unsaved.t", List.of("u")), this.disk);
        assertEquals(List.of("docs", "sub"), context.folders());
        assertTrue(context.used(), "the text is checked again when the folder changes");
        assertEquals(List.of(), new FolderContext(this.directory.resolve("gone/a.t"), Map.of(), this.disk).folders());
    }

    @Test
    void anOpenDocumentCountsInsteadOfItsFile() {
        final var file = write("a.t", "own");
        write("b.t", "on disk");
        final var context = new FolderContext(file, Map.of("b.t", List.of("typed", "not saved")), this.disk);
        assertEquals(Optional.of("typed\nnot saved"), context.read("b.t"));
        assertEquals(0, this.reads.get(), "the disk is not read");
    }

    @Test
    void filesAreReadWithTheirCharsetAndLineSeparatorsBecomeNewLines() throws IOException {
        final var file = write("a.t", "own");
        // not valid UTF-8: the fallback of the reader decides
        Files.write(this.directory.resolve("b.t"), new byte[] {'x', (byte) 0xE4, '\r', '\n', 'y'});
        final var context = new FolderContext(file, Map.of(), this.disk);
        assertEquals(Optional.of("xä\ny"), context.read("b.t"));
        assertTrue(context.used());
    }

    @Test
    void onlyTextFilesOfTheFolderCanBeRead() throws IOException {
        final var file = write("a.t", "own");
        Files.write(this.directory.resolve("binary.t"), new byte[] {'a', 0, 'b', 0});
        Files.createDirectories(this.directory.resolve("sub"));
        write("sub/inner.t", "inner");
        final var context = new FolderContext(file, Map.of(), this.disk);
        assertEquals(Optional.empty(), context.read("binary.t"), "not text");
        assertEquals(Optional.empty(), context.read("missing.t"));
        assertEquals(Optional.empty(), context.read("a.t"), "not the file itself");
        assertEquals(Optional.empty(), context.read("sub/inner.t"), "not below the folder");
        assertEquals(Optional.empty(), context.read("../a.t"), "not above the folder");
        assertEquals(Optional.empty(), context.read("sub"), "not a folder");
    }

    @Test
    void aFileIsReadAgainOnlyWhenItChanged() {
        final var file = write("a.t", "own");
        write("b.t", "first");
        final var context = new FolderContext(file, Map.of(), this.disk);
        assertEquals(Optional.of("first"), context.read("b.t"));
        assertEquals(Optional.of("first"), context.read("b.t"));
        assertEquals(1, this.reads.get(), "kept");
        write("b.t", "second, longer");
        assertEquals(Optional.of("second, longer"), new FolderContext(file, Map.of(), this.disk).read("b.t"));
        assertEquals(2, this.reads.get(), "read again");
    }

    @Test
    void aFileThatCouldNotBeReadIsReadTheNextTime() {
        final var file = write("b.t", "text");
        final var locked = new AtomicBoolean(true);
        final var texts = new DiskTexts(path -> {
            if (locked.get()) {
                throw new IOException("used by another program");
            }
            return Files.readString(path);
        });
        assertEquals(Optional.empty(), texts.text(file));
        locked.set(false);
        assertEquals(Optional.of("text"), texts.text(file));
    }

    @Test
    void theFilesReadAreNoted() {
        final var file = write("a.t", "own");
        write("b.t", "b");
        final var context = new FolderContext(file, Map.of("c.t", List.of("c")), this.disk);
        context.read("b.t");
        context.read("c.t");
        context.read("missing.t");
        assertEquals(Set.of("b.t", "c.t", "missing.t"), context.readNames());
    }

    @Test
    void aForgottenFolderIsReadAgainEvenIfTimeAndSizeStayTheSame() throws IOException {
        final var file = write("a.t", "own");
        final var sibling = write("b.t", "first");
        final var time = Files.getLastModifiedTime(sibling);
        assertEquals(Optional.of("first"), new FolderContext(file, Map.of(), this.disk).read("b.t"));
        write("b.t", "other");
        Files.setLastModifiedTime(sibling, time);
        assertEquals(Optional.of("first"), new FolderContext(file, Map.of(), this.disk).read("b.t"), "not noticed");
        this.disk.forget(this.directory);
        assertEquals(Optional.of("other"), new FolderContext(file, Map.of(), this.disk).read("b.t"));
    }

    @Test
    void withoutAFileThereIsNothing() {
        assertEquals(Optional.empty(), ValidationContext.NONE.fileName());
        assertEquals(List.of(), ValidationContext.NONE.siblings());
        assertEquals(List.of(), ValidationContext.NONE.folders());
        assertEquals(Optional.empty(), ValidationContext.NONE.read("a.t"));
    }

    private Path write(final String name, final String text) {
        try {
            return Files.writeString(this.directory.resolve(name), text);
        } catch (final IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
