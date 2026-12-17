package name.ulbricht.albedo.core.search;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CancellationException;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.regex.Pattern;

import name.ulbricht.albedo.core.edit.Search.Match;
import name.ulbricht.albedo.core.edit.Search.Query;
import name.ulbricht.albedo.core.editorconfig.EditorConfigLookup;
import name.ulbricht.albedo.core.io.DocumentReader;
import name.ulbricht.albedo.core.task.TaskService;
import name.ulbricht.albedo.core.text.Bom;
import name.ulbricht.albedo.core.text.LineSeparator;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

final class FileSearchTest {

    private static final Pattern EURO = Pattern.compile("€uro");

    private final DocumentReader reader = new DocumentReader(StandardCharsets.ISO_8859_1, LineSeparator.LF);
    private final FileSearch search = new FileSearch(this.reader, _ -> Optional.empty(), new EditorConfigLookup());
    private final List<FileMatches> results = new ArrayList<>();

    @TempDir
    private Path directory;

    @Test
    void theMatchesAreGroupedByFileAndLine() throws IOException {
        write("b.txt", "one €uro\nnone\ntwo €uro €uro\n", StandardCharsets.UTF_8);
        write("a/c.txt", "nothing here", StandardCharsets.UTF_8);
        write("a/a.txt", "€uro", StandardCharsets.UTF_8);

        final var summary = search(EURO, FileFilter.ALL, Map.of());

        assertEquals(List.of(root().resolve("a/a.txt"), root().resolve("b.txt")),
                this.results.stream().map(FileMatches::file).toList(), "in the order of the paths");
        final var b = this.results.get(1);
        assertEquals(3, b.count());
        assertEquals(List.of(0, 2), b.lines().stream().map(LineMatches::line).toList());
        assertEquals("two €uro €uro", b.lines().get(1).text());
        assertEquals(List.of(new Match(2, 4, 8), new Match(2, 9, 13)), b.lines().get(1).matches());
        assertFalse(b.unsaved());
        assertEquals(new FileSearch.Summary(3, 2, 4, List.of(), false), summary);
    }

    @Test
    void eachFileIsReadInItsCharset() throws IOException {
        write("utf8.txt", "€uro", StandardCharsets.UTF_8);
        final var utf16 = this.directory.resolve("utf16.txt");
        Files.write(utf16, concat(Bom.of(StandardCharsets.UTF_16LE), "€uro".getBytes(StandardCharsets.UTF_16LE)));
        // the same bytes twice: by the fallback they are read as windows-1252, by the EditorConfig file as latin1,
        // which has no euro sign
        final var windows = Charset.forName("windows-1252");
        write("fallback/windows.txt", "Grüße, €uro", windows);
        write("configured/latin.txt", "Grüße, €uro", windows);
        // valid UTF-8 comes before the EditorConfig file
        write("configured/utf8.txt", "€uro", StandardCharsets.UTF_8);
        Files.writeString(root().resolve("configured").resolve(EditorConfigLookup.FILE_NAME),
                "[*.txt]\ncharset = latin1\n");
        final var withFallback = new FileSearch(new DocumentReader(windows, LineSeparator.LF), _ -> Optional.empty(),
                new EditorConfigLookup());

        withFallback.search(root(), EURO, FileFilter.ALL, Map.of(), this.results::add);

        assertEquals(List.of("utf8.txt", "windows.txt", "utf16.txt", "utf8.txt"), names(),
                "the EditorConfig file itself is hidden");
    }

    @Test
    void binaryLargeAndHiddenFilesAreLeftOut() throws IOException {
        Files.write(this.directory.resolve("image.bin"), new byte[] {'x', 0, 1, 2});
        write("large.txt", "€uro" + "x".repeat(100), StandardCharsets.UTF_8);
        write(".hidden.txt", "€uro", StandardCharsets.UTF_8);
        write(".git/config.txt", "€uro", StandardCharsets.UTF_8);
        write("small.txt", "€uro", StandardCharsets.UTF_8);
        final var limited = new FileSearch(this.reader, _ -> Optional.empty(), new EditorConfigLookup(), 50,
                FileSearch.MAX_MATCHES);

        final var summary = limited.search(root(), Pattern.compile("€uro|\\x00"), FileFilter.ALL, Map.of(),
                this.results::add);

        assertEquals(List.of("small.txt"), names());
        assertEquals(List.of(new Skipped(root().resolve("image.bin"), Skipped.Reason.BINARY),
                new Skipped(root().resolve("large.txt"), Skipped.Reason.TOO_LARGE)), summary.skipped());
        assertEquals(3, summary.files(), "hidden files are not counted");
    }

    @Test
    void aFileWithALineTooLongForTheExpressionIsLeftOut() throws IOException {
        // the alternatives in the group need more stack than there is for so long a line
        final var file = write("a.txt", "ab".repeat(500_000), StandardCharsets.UTF_8);
        write("b.txt", "abc", StandardCharsets.UTF_8);

        final var summary = search(Pattern.compile("(a|b)*c"), FileFilter.ALL, Map.of());

        assertEquals(List.of("b.txt"), names());
        assertEquals(new FileSearch.Summary(2, 1, 1, List.of(new Skipped(file, Skipped.Reason.LINE_TOO_LONG)), false),
                summary);
    }

    @Test
    void theFilterChoosesFilesAndFolders() throws IOException {
        write("a.json", "€uro", StandardCharsets.UTF_8);
        write("a.txt", "€uro", StandardCharsets.UTF_8);
        write("module/target/b.json", "€uro", StandardCharsets.UTF_8);
        write("module/c.json", "€uro", StandardCharsets.UTF_8);

        search(EURO, FileFilter.of("*.json", "target"), Map.of());

        assertEquals(List.of("a.json", "c.json"), names());
    }

    @Test
    void anOpenDocumentIsSearchedInItsEditor() throws IOException {
        final var file = write("open.txt", "€uro on the disk", StandardCharsets.UTF_8);
        write("closed.txt", "€uro", StandardCharsets.UTF_8);

        search(EURO, FileFilter.ALL,
                Map.of(file, new FileSearch.OpenText(List.of("edited", "now €uro and €uro"), true)));

        final var open = this.results.get(1);
        assertEquals(file, open.file());
        assertTrue(open.unsaved());
        assertEquals(2, open.count());
        assertEquals(1, open.lines().getFirst().line());
    }

    @Test
    void theSearchStopsAtTheMostMatches() throws IOException {
        write("a.txt", "€uro €uro", StandardCharsets.UTF_8);
        write("b.txt", "€uro €uro", StandardCharsets.UTF_8);
        write("c.txt", "€uro", StandardCharsets.UTF_8);
        final var limited = new FileSearch(this.reader, _ -> Optional.empty(), new EditorConfigLookup(),
                FileSearch.MAX_FILE_SIZE, 3);

        final var summary = limited.search(root(), EURO, FileFilter.ALL, Map.of(), this.results::add);

        assertTrue(summary.truncated());
        assertEquals(3, summary.matches());
        assertEquals(2, summary.files(), "c.txt is not looked at");
        assertEquals(List.of(2, 1), this.results.stream().map(FileMatches::count).toList());
    }

    @Test
    void theMostMatchesMayBeReachedAtTheEndOfAFile() throws IOException {
        write("a.txt", "€uro €uro", StandardCharsets.UTF_8);
        write("b.txt", "nothing", StandardCharsets.UTF_8);
        final var limited = new FileSearch(this.reader, _ -> Optional.empty(), new EditorConfigLookup(),
                FileSearch.MAX_FILE_SIZE, 2);

        final var all = limited.search(root(), EURO, FileFilter.ALL, Map.of(), this.results::add);
        assertFalse(all.truncated(), "there are no more matches");
        assertEquals(2, all.matches());

        write("c.txt", "€uro", StandardCharsets.UTF_8);
        write("d.txt", "€uro", StandardCharsets.UTF_8);
        this.results.clear();
        final var some = limited.search(root(), EURO, FileFilter.ALL, Map.of(), this.results::add);
        assertTrue(some.truncated());
        assertEquals(2, some.matches());
        assertEquals(1, some.filesWithMatches());
        assertEquals(List.of(2), this.results.stream().map(FileMatches::count).toList(), "no file without a match");
    }

    @Test
    void aTaskReportsItsProgressAndCanBeCancelled() throws Exception {
        for (var i = 0; i < 20; i++) {
            write("file" + i + ".txt", "€uro", StandardCharsets.UTF_8);
        }
        final var started = new CountDownLatch(1);
        final var go = new CountDownLatch(1);
        try (var tasks = new TaskService()) {
            final var task = tasks.run("search", () -> this.search.search(root(), EURO, FileFilter.ALL, Map.of(),
                    result -> {
                        started.countDown();
                        try {
                            go.await();
                        } catch (InterruptedException _) {
                            Thread.currentThread().interrupt();
                        }
                    }));
            assertTrue(started.await(10, TimeUnit.SECONDS));
            assertEquals(0.0, task.progress(), "the first of 20 files");
            task.cancel();
            go.countDown();
            assertThrows(CancellationException.class, () -> task.result().join());
        }
    }

    @Test
    void aMissingFolderFails() {
        assertThrows(IOException.class, () -> search(EURO, FileFilter.ALL, Map.of(), root().resolve("gone")));
    }

    @Test
    void aWholeWordQueryWorksAsInTheFindBar() throws IOException {
        write("a.txt", "Euro euros EURO", StandardCharsets.UTF_8);
        search(new Query("euro", false, true, false).pattern().orElseThrow(), FileFilter.ALL, Map.of());
        assertEquals(2, this.results.getFirst().count());
    }

    private FileSearch.Summary search(final Pattern pattern, final FileFilter filter,
            final Map<Path, FileSearch.OpenText> open) throws IOException {
        return search(pattern, filter, open, root());
    }

    private FileSearch.Summary search(final Pattern pattern, final FileFilter filter,
            final Map<Path, FileSearch.OpenText> open, final Path folder) throws IOException {
        return this.search.search(folder, pattern, filter, open, this.results::add);
    }

    private Path root() {
        return this.directory.toAbsolutePath().normalize();
    }

    private List<String> names() {
        return this.results.stream().map(result -> result.file().getFileName().toString()).toList();
    }

    private Path write(final String name, final String text, final Charset charset) throws IOException {
        final var file = root().resolve(name);
        Files.createDirectories(file.getParent());
        Files.writeString(file, text, charset);
        return file;
    }

    private static byte[] concat(final byte[] first, final byte[] second) {
        final var bytes = new byte[first.length + second.length];
        System.arraycopy(first, 0, bytes, 0, first.length);
        System.arraycopy(second, 0, bytes, first.length, second.length);
        return bytes;
    }
}
