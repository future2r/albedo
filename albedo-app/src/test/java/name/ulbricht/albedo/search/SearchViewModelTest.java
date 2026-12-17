package name.ulbricht.albedo.search;

import static name.ulbricht.albedo.FxTesting.await;
import static name.ulbricht.albedo.FxTesting.eventually;
import static name.ulbricht.albedo.FxTesting.onFx;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Stream;

import javafx.collections.ListChangeListener;
import javafx.scene.Scene;
import javafx.scene.control.TreeCell;
import javafx.scene.layout.StackPane;

import name.ulbricht.albedo.Messages;
import name.ulbricht.albedo.core.edit.Search.Match;
import name.ulbricht.albedo.core.editorconfig.EditorConfigLookup;
import name.ulbricht.albedo.core.io.DocumentReader;
import name.ulbricht.albedo.core.search.FileFilter;
import name.ulbricht.albedo.core.search.FileMatches;
import name.ulbricht.albedo.core.search.FileSearch;
import name.ulbricht.albedo.core.settings.SearchSettings;
import name.ulbricht.albedo.core.settings.SettingsStore;
import name.ulbricht.albedo.core.task.TaskService;
import name.ulbricht.albedo.core.testing.InMemoryPreferences;
import name.ulbricht.albedo.core.text.LineSeparator;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

final class SearchViewModelTest {

    private final TaskService tasks = new TaskService();
    private final SettingsStore settings = new SettingsStore(InMemoryPreferences.root());
    private final List<String> opened = new ArrayList<>();
    private Map<Path, FileSearch.OpenText> openTexts = Map.of();
    private Optional<String> selected = Optional.empty();
    private Locale locale;
    private SearchViewModel model;

    @TempDir
    private Path directory;

    @BeforeEach
    void create() throws Exception {
        this.locale = Locale.getDefault();
        Locale.setDefault(Locale.ROOT);
        write("a.txt", "one tree\ntwo trees tree\n");
        write("b/c.txt", "no match here\n");
        write("b/d.txt", "a tree\n");
        write("target/e.txt", "tree in the build output\n");
        this.model = onFx(() -> new SearchViewModel(this.tasks,
                new FileSearch(new DocumentReader(StandardCharsets.UTF_8, LineSeparator.LF), _ -> Optional.empty(),
                        new EditorConfigLookup()),
                this.settings, new Context()));
    }

    @AfterEach
    void stop() {
        this.tasks.close();
        Locale.setDefault(this.locale);
    }

    @Test
    void theSettingsComeFromTheStoreAndAreKept() throws Exception {
        assertEquals(FileFilter.DEFAULT_EXCLUDE, onFx(() -> this.model.excludeProperty().get()));
        onFx(() -> {
            this.model.regexProperty().set(true);
            this.model.includeProperty().set("*.txt");
            this.model.shownProperty().set(true);
            this.model.textProperty().set("tre+");
            this.model.search();
            return null;
        });
        assertEquals(new SearchSettings(false, false, true, "*.txt", FileFilter.DEFAULT_EXCLUDE, true),
                this.settings.searchSettings());
    }

    @Test
    void theMatchesArriveByFileAndAreCounted() throws Exception {
        search("tree");
        assertEquals(List.of("a.txt", "d.txt"),
                onFx(() -> this.model.results().stream().map(result -> result.file().getFileName().toString())
                        .toList()),
                "the build output is excluded");
        assertEquals("4 matches in 2 files", onFx(() -> this.model.summaryProperty().get()));
        assertEquals("b", onFx(() -> this.model.folderOf(this.model.results().get(1))));
        assertEquals("", onFx(() -> this.model.folderOf(this.model.results().getFirst())));
        assertTrue(onFx(() -> this.model.foundProperty().get()));
    }

    @Test
    void wholeWordsLeaveOutLongerWords() throws Exception {
        onFx(() -> {
            this.model.wholeWordProperty().set(true);
            return null;
        });
        search("tree");
        assertEquals("3 matches in 2 files", onFx(() -> this.model.summaryProperty().get()));
    }

    @Test
    void aChangedSwitchSearchesAgain() throws Exception {
        search("TREE");
        onFx(() -> {
            this.model.matchCaseProperty().set(true);
            return null;
        });
        eventually("searched again", () -> !this.model.runningProperty().get()
                && this.model.summaryProperty().get().equals(Messages.get("search.none")));
        assertFalse(onFx(() -> this.model.foundProperty().get()));
    }

    @Test
    void nextAndPreviousGoRoundAndOpenTheFile() throws Exception {
        search("tree");
        await(onFx(() -> this.model.next(true)));
        await(onFx(() -> this.model.next(true)));
        assertEquals(List.of("a.txt 0 4", "a.txt 1 4"), this.opened);
        await(onFx(() -> this.model.next(false)));
        await(onFx(() -> this.model.next(false)));
        assertEquals("d.txt 0 2", this.opened.getLast(), "round to the last");
        assertEquals(new Match(0, 2, 6), onFx(() -> this.model.currentProperty().get().match()));
    }

    @Test
    void anOpenDocumentIsSearchedWithItsChanges() throws Exception {
        final var file = this.directory.toAbsolutePath().normalize().resolve("b").resolve("c.txt");
        this.openTexts = Map.of(file, new FileSearch.OpenText(List.of("a tree typed now"), true));
        search("tree");
        final var open = onFx(() -> this.model.results().stream().filter(result -> result.file().equals(file))
                .findFirst().orElseThrow());
        assertTrue(open.unsaved());
        assertEquals("a tree typed now", open.lines().getFirst().text());
    }

    @Test
    void skippedFilesAreToldAbout() throws Exception {
        Files.write(this.directory.resolve("image.bin"), new byte[] {'t', 'r', 'e', 'e', 0});
        search("tree");
        assertEquals("4 matches in 2 files · 1 skipped", onFx(() -> this.model.summaryProperty().get()));
        assertTrue(onFx(() -> this.model.skippedProperty().get()).endsWith("image.bin: not a text file"));
    }

    @Test
    void ofManySkippedFilesOnlySomeAreListed() throws Exception {
        for (var i = 0; i < SearchViewModel.LISTED + 3; i++) {
            Files.write(this.directory.resolve(i + ".bin"), new byte[] {'t', 0});
        }
        search("tree");
        final var lines = onFx(() -> this.model.skippedProperty().get()).lines().toList();
        assertEquals(SearchViewModel.LISTED + 1, lines.size());
        assertEquals("and 3 more", lines.getLast());
    }

    @Test
    void aScreenReaderHearsTheResults() throws Exception {
        search("tree");
        final var texts = onFx(() -> this.model.results().stream().flatMap(file -> Stream.concat(
                Stream.of(this.model.accessibleText(file)),
                file.lines().stream().map(SearchViewModel::accessibleText))).toList());
        assertEquals(List.of("a.txt, 3 matches", "1: one tree", "2: two trees tree", "d.txt, b, 1 match", "1: a tree"),
                texts);
    }

    @Test
    void aFileWithALineTooLongForTheExpressionIsToldAbout() throws Exception {
        // the alternatives in the group need more stack than there is for so long a line
        write("a/long.txt", "re".repeat(500_000));
        onFx(() -> {
            this.model.regexProperty().set(true);
            return null;
        });
        search("t(r|e)*e|(r|e)*!");
        assertEquals("4 matches in 2 files · 1 skipped", onFx(() -> this.model.summaryProperty().get()));
        assertTrue(onFx(() -> this.model.skippedProperty().get())
                .endsWith("long.txt: a line is too long for the regular expression"));
    }

    @Test
    void anInvalidExpressionSearchesNothing() throws Exception {
        onFx(() -> {
            this.model.regexProperty().set(true);
            this.model.textProperty().set("tree(");
            this.model.search();
            return null;
        });
        assertTrue(onFx(() -> this.model.invalidProperty().get()));
        assertFalse(onFx(() -> this.model.runningProperty().get()));
        assertTrue(onFx(() -> this.model.results().isEmpty()));
    }

    @Test
    void aSearchThatDoesNotStartStillDropsTheOneBefore() throws Exception {
        for (var i = 0; i < 300; i++) {
            write("many/file" + i + ".txt", "a tree\n");
        }
        final var before = onFx(() -> {
            this.model.textProperty().set("tree");
            this.model.search();
            final var running = List.copyOf(this.tasks.running());
            this.model.textProperty().set("");
            this.model.search();
            return running;
        });
        for (final var task : before) {
            task.result().handle((_, _) -> null).join();
        }
        // what the search before handed to the JavaFX thread has arrived by now
        Thread.sleep(200);
        onFx(() -> null);
        assertTrue(onFx(() -> this.model.results().isEmpty()));
        assertEquals("", onFx(() -> this.model.summaryProperty().get()));
        assertFalse(onFx(() -> this.model.runningProperty().get()));
    }

    @Test
    void aResetForgetsTheMatches() throws Exception {
        search("tree");
        onFx(() -> {
            this.model.reset();
            return null;
        });
        assertTrue(onFx(() -> this.model.results().isEmpty()));
        assertFalse(onFx(() -> this.model.foundProperty().get()));
    }

    @Test
    void theViewShowsMatchesThatArriveAfterItWasLaidOut() throws Exception {
        final var view = onFx(() -> {
            final var loaded = SearchView.load(this.model);
            final var scene = new Scene(new StackPane(loaded.node()), 300, 400);
            loaded.node().setVisible(false);
            scene.getRoot().applyCss();
            scene.getRoot().layout();
            return loaded;
        });
        onFx(() -> {
            view.node().setVisible(true);
            return null;
        });
        search("tree");
        final var rows = onFx(() -> {
            final var root = view.node().getScene().getRoot();
            root.applyCss();
            root.layout();
            return view.node().lookupAll(".tree-cell").stream()
                    .filter(cell -> cell.isVisible() && ((TreeCell<?>) cell).getItem() != null).count();
        });
        assertEquals(5, rows, "two files with three lines");
    }

    @Test
    void aListenerToTheResultsOutlivesTheGarbageCollector() throws Exception {
        final var changes = new AtomicInteger();
        onFx(() -> {
            this.model.results().addListener((ListChangeListener<FileMatches>) _ -> changes.incrementAndGet());
            return null;
        });
        System.gc();
        search("tree");
        assertTrue(changes.get() > 0, "the view hears of the matches");
    }

    @Test
    void openingTakesASelectionWithinOneLine() throws Exception {
        this.selected = Optional.of("two");
        onFx(() -> {
            this.model.open();
            return null;
        });
        assertEquals("two", onFx(() -> this.model.textProperty().get()));
        assertTrue(onFx(() -> this.model.shownProperty().get()));
    }

    private void search(final String text) throws Exception {
        onFx(() -> {
            this.model.textProperty().set(text);
            this.model.search();
            return null;
        });
        eventually("searched", () -> !this.model.runningProperty().get());
    }

    private void write(final String name, final String text) throws IOException {
        final var file = this.directory.resolve(name);
        Files.createDirectories(file.getParent());
        Files.writeString(file, text);
    }

    private final class Context implements SearchViewModel.Context {

        @Override
        public Optional<Path> folder() {
            return Optional.of(SearchViewModelTest.this.directory.toAbsolutePath().normalize());
        }

        @Override
        public Map<Path, FileSearch.OpenText> openTexts(final Path folder) {
            return SearchViewModelTest.this.openTexts;
        }

        @Override
        public Optional<String> selectedText() {
            return SearchViewModelTest.this.selected;
        }

        @Override
        public CompletableFuture<Void> open(final Path file, final Match match) {
            SearchViewModelTest.this.opened.add(file.getFileName() + " " + match.line() + " " + match.start());
            return CompletableFuture.completedFuture(null);
        }

        @Override
        public void focusEditor() {
        }
    }
}
