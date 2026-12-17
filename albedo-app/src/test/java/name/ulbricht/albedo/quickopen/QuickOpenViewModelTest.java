package name.ulbricht.albedo.quickopen;

import static name.ulbricht.albedo.FxTesting.eventually;
import static name.ulbricht.albedo.FxTesting.onFx;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.stream.IntStream;

import name.ulbricht.albedo.Messages;
import name.ulbricht.albedo.core.edit.LinePosition;
import name.ulbricht.albedo.core.outline.OutlineIndex;
import name.ulbricht.albedo.core.search.FileIndex;
import name.ulbricht.albedo.core.task.TaskService;
import name.ulbricht.albedo.quickopen.QuickOpenViewModel.FileRow;
import name.ulbricht.albedo.quickopen.QuickOpenViewModel.LineRow;
import name.ulbricht.albedo.quickopen.QuickOpenViewModel.Message;
import name.ulbricht.albedo.quickopen.QuickOpenViewModel.OpenDocument;
import name.ulbricht.albedo.quickopen.QuickOpenViewModel.Row;
import name.ulbricht.albedo.quickopen.QuickOpenViewModel.Section;
import name.ulbricht.albedo.quickopen.QuickOpenViewModel.SymbolRow;
import name.ulbricht.albedo.spi.Outline;
import name.ulbricht.albedo.spi.Outliner;
import name.ulbricht.albedo.spi.Symbol;
import name.ulbricht.albedo.spi.SymbolKind;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

final class QuickOpenViewModelTest {

    private static final Path ROOT = Path.of("work").toAbsolutePath();

    private final TaskService tasks = new TaskService();
    private final TestContext context = new TestContext();
    private final QuickOpenViewModel model = new QuickOpenViewModel(this.tasks, this.context);

    @AfterEach
    void stop() {
        this.tasks.close();
    }

    @Test
    void withoutAQueryTheOpenDocumentsAndTheFilesUsedLastAreListed() throws Exception {
        // the folder is open, but not yet indexed
        this.context.indexed();
        final var open = this.context.open("src/Main.java");
        this.context.documents.add(new Document("Untitled-1", Optional.empty()));
        this.context.recent.addAll(List.of(open.path().orElseThrow(), ROOT.resolve("docs/notes.txt")));
        final var rows = onFx(() -> {
            this.model.open("");
            return this.model.rows();
        });
        assertEquals(List.of("[" + Messages.get("quickOpen.open") + "]", "Main.java src open", "Untitled-1  open",
                "[" + Messages.get("quickOpen.recent") + "]", "notes.txt docs"), describe(rows),
                "a recent file that is open is listed only once");
        assertEquals(1, onFx(() -> this.model.selectedProperty().get()), "the first file is selected");
        assertEquals("", onFx(() -> this.model.statusProperty().get()));
        assertEquals(List.of(Messages.get("quickOpen.open"),
                "Main.java, src, " + Messages.get("quickOpen.openTag"),
                "Untitled-1, " + Messages.get("quickOpen.openTag"),
                Messages.get("quickOpen.recent"), "notes.txt, docs"),
                rows.stream().map(Row::accessibleText).toList(), "what a screen reader says");
    }

    @Test
    void openedAgainTheFirstRowIsSelected() throws Exception {
        this.context.indexed();
        this.context.open("a.txt");
        this.context.open("b.txt");
        final var selected = onFx(() -> {
            this.model.open("");
            this.model.move(1);
            final var moved = this.model.selectedProperty().get();
            this.model.close();
            this.model.open("");
            return List.of(moved, this.model.selectedProperty().get());
        });
        assertEquals(List.of(2, 1), selected);
    }

    @Test
    void aScreenReaderHearsTheLineToGoToAndWhyNothingWasFound() throws Exception {
        this.context.indexed("src/Main.java");
        final var texts = onFx(() -> {
            this.model.open("main:7");
            final var file = this.model.rows().getFirst().accessibleText();
            this.model.queryProperty().set("xyz");
            return List.of(file, this.model.rows().getFirst().accessibleText());
        });
        assertEquals(List.of("Main.java, src, " + Messages.format("quickOpen.line", 7),
                Messages.get("quickOpen.none") + ", " + Messages.format("quickOpen.excluded", "target, node_modules")),
                texts);
    }

    @Test
    void filesAreFoundByTheCharactersOfTheQueryAndOpenDocumentsRankHigher() throws Exception {
        this.context.indexed("app/EditorTabs.java", "core/EditTabs.java", "docs/readme.md");
        this.context.open("core/EditTabs.java");
        final var rows = onFx(() -> {
            this.model.open("edtabs");
            return List.copyOf(this.model.rows());
        });
        assertEquals(List.of("EditTabs.java core open", "EditorTabs.java app"), describe(rows));
        final var best = (FileRow) rows.getFirst();
        assertEquals(List.of(0, 1, 4, 5, 6, 7), best.nameHits(), "the characters of the query in the name");
        assertEquals(Messages.format("quickOpen.count", 2, 3), onFx(() -> this.model.statusProperty().get()));
    }

    @Test
    void openDocumentsAndFilesUsedLastComeFirstOnlyAmongEqualMatches() throws Exception {
        this.context.indexed("a/main.txt", "b/main.txt", "c/main.txt", "d/main.txt", "e/domain.txt");
        this.context.open("e/domain.txt");
        this.context.recent.addAll(List.of(ROOT.resolve("e/domain.txt"), ROOT.resolve("d/main.txt"),
                ROOT.resolve("c/main.txt")));
        this.context.open("b/main.txt");
        final var rows = onFx(() -> {
            this.model.open("main");
            return describe(this.model.rows());
        });
        assertEquals(List.of("main.txt b open", "main.txt d", "main.txt c", "main.txt a", "domain.txt e open"),
                rows, "the better match wins, also over an open document that was used last");
    }

    @Test
    void aFileIsOpenedAtTheLineAfterItsName() throws Exception {
        this.context.indexed("src/Main.java");
        onFx(() -> {
            this.model.open("main:12:3");
            this.model.accept();
            return null;
        });
        assertEquals(List.of("open " + ROOT.resolve("src/Main.java") + " " + new LinePosition(12, 3)),
                this.context.calls);
        assertFalse(onFx(() -> this.model.shownProperty().get()), "Quick Open is hidden");
    }

    @Test
    void anOpenDocumentIsShownInsteadOfOpenedAgain() throws Exception {
        this.context.indexed("src/Main.java");
        this.context.open("src/Main.java");
        onFx(() -> {
            this.model.open("main");
            this.model.accept();
            return null;
        });
        assertEquals(List.of("show Main.java"), this.context.calls);
    }

    @Test
    void aColonGoesToALineOfTheSelectedDocument() throws Exception {
        this.context.lines = OptionalInt.of(40);
        final var rows = onFx(() -> {
            this.model.open(":12");
            final var line = List.copyOf(this.model.rows());
            this.model.queryProperty().set(":41");
            final var beyond = List.copyOf(this.model.rows());
            this.model.queryProperty().set(":12:5");
            this.model.accept();
            return List.of(line, beyond);
        });
        assertEquals(List.of(new LineRow(new LinePosition(12, 1), Messages.format("quickOpen.goToLine", 12, 40))),
                rows.getFirst());
        assertEquals(List.of(new Message(Messages.format("quickOpen.lineInvalid", 40), "")), rows.getLast());
        assertEquals(List.of("line " + new LinePosition(12, 5)), this.context.calls);
    }

    @Test
    void aLineIsWrittenWithoutSeparatorsInItsNumber() throws Exception {
        this.context.lines = OptionalInt.of(20_000);
        final var text = onFx(() -> {
            this.model.open(":12345");
            return this.model.rows().getFirst().accessibleText();
        });
        assertTrue(text.contains("12345") && text.contains("20000"), text);
    }

    @Test
    void anAtFindsAPartOfTheStructureOfTheSelectedDocument() throws Exception {
        this.context.lines = OptionalInt.of(3);
        final var server = Symbol.leaf("server", "", SymbolKind.PROPERTY, 9, 15, 9);
        final var port = Symbol.leaf("port", "80", SymbolKind.PROPERTY, 18, 22, 18);
        final var outline = new Outline(List.of(new Symbol("config", "", SymbolKind.OBJECT, 0, 22, 0,
                List.of(server, port))), true);
        final Outliner paths = _ -> outline;
        this.context.outline = OutlineIndex.of(outline, paths, List.of("config", "  server", "  port"));
        final var rows = onFx(() -> {
            this.model.open("@");
            final var all = describe(this.model.rows());
            this.model.queryProperty().set("@prt");
            final var found = describe(this.model.rows());
            final var status = this.model.statusProperty().get();
            final var spoken = this.model.rows().getFirst().accessibleText();
            this.model.accept();
            return List.of(all, found, List.of(status, spoken));
        });
        assertEquals(List.of("@config 1", "@config › server 2", "@config › port 3"), rows.get(0));
        assertEquals(List.of("@config › port 3"), rows.get(1));
        assertEquals(Messages.format("quickOpen.symbols", 1, 3), rows.get(2).getFirst());
        assertEquals("port, config › port, 80, " + Messages.format("quickOpen.line", 3), rows.get(2).getLast());
        assertEquals(List.of("line " + new LinePosition(3, 3)), this.context.calls);
    }

    @Test
    void anAtSaysWhenTheLanguageFindsNoStructure() throws Exception {
        this.context.lines = OptionalInt.of(3);
        final var rows = onFx(() -> {
            this.model.open("@x");
            return List.copyOf(this.model.rows());
        });
        assertEquals(List.of(new Message(Messages.get("quickOpen.noStructure"), "")), rows);
        this.context.outline = OutlineIndex.PENDING;
        assertEquals(List.of(new Message(Messages.get("quickOpen.structurePending"), "")), onFx(() -> {
            this.model.queryProperty().set("@xy");
            return List.copyOf(this.model.rows());
        }), "shown again when it is found");
    }

    @Test
    void withoutADocumentThereIsNoLineToGoTo() throws Exception {
        final var rows = onFx(() -> {
            this.model.open(":3");
            this.model.accept();
            return List.copyOf(this.model.rows());
        });
        assertEquals(List.of(new Message(Messages.get("quickOpen.noDocument"), "")), rows);
        assertTrue(onFx(() -> this.model.shownProperty().get()), "a message is not accepted");
        assertEquals(List.of(), this.context.calls);
    }

    @Test
    void whenNothingIsFoundTheFilesLeftOutAreNamed() throws Exception {
        this.context.indexed("src/Main.java");
        final var rows = onFx(() -> {
            this.model.open("xyz");
            return List.copyOf(this.model.rows());
        });
        assertEquals(List.of(new Message(Messages.get("quickOpen.none"),
                Messages.format("quickOpen.excluded", "target, node_modules"))), rows);
        assertEquals(-1, onFx(() -> this.model.selectedProperty().get()));
    }

    @Test
    void theKeysSkipHeadingsAndStopAtTheEnds() throws Exception {
        this.context.open("a.txt");
        this.context.recent.add(ROOT.resolve("b.txt"));
        final var selected = onFx(() -> {
            this.model.open("");
            final var seen = new ArrayList<Integer>();
            seen.add(this.model.selectedProperty().get());
            this.model.move(1);
            seen.add(this.model.selectedProperty().get());
            this.model.page(true);
            seen.add(this.model.selectedProperty().get());
            this.model.move(-1);
            seen.add(this.model.selectedProperty().get());
            this.model.page(false);
            seen.add(this.model.selectedProperty().get());
            return seen;
        });
        assertEquals(List.of(1, 3, 3, 1, 1), selected);
    }

    @Test
    void closingGivesTheEditorTheFocus() throws Exception {
        onFx(() -> {
            this.model.open("");
            this.model.close();
            return null;
        });
        assertEquals(List.of("refresh", "focus"), this.context.events);
        assertFalse(onFx(() -> this.model.shownProperty().get()));
    }

    @Test
    void hidingLeavesTheFocusWhereItIs() throws Exception {
        onFx(() -> {
            this.model.open("");
            this.model.hide();
            return null;
        });
        assertEquals(List.of("refresh"), this.context.events);
        assertFalse(onFx(() -> this.model.shownProperty().get()));
    }

    @Test
    void theSelectedFileStaysSelectedWhenTheIndexChanges() throws Exception {
        this.context.indexed("a/main.txt", "b/main.txt", "c/main.txt");
        final var selected = onFx(() -> {
            this.model.open("main");
            this.model.move(2);
            final var before = (FileRow) this.model.rows().get(this.model.selectedProperty().get());
            // a file that ranks first now
            this.context.indexed("0/main.txt", "a/main.txt", "b/main.txt", "c/main.txt");
            this.model.indexChanged();
            final var after = (FileRow) this.model.rows().get(this.model.selectedProperty().get());
            this.model.queryProperty().set("mai");
            return List.of(before.folder(), after.folder(), String.valueOf(this.model.selectedProperty().get()));
        });
        assertEquals(List.of("c", "c", "0"), selected, "a new query selects its best file again");
    }

    @Test
    void enterWhileTheFilesAreStillFoundOpensTheBestOfThemOnceTheyAreThere() throws Exception {
        this.context.indexed(IntStream.range(0, QuickOpenViewModel.AT_ONCE + 1)
                .mapToObj(i -> "dir" + i + "/file" + i + ".txt").toArray(String[]::new));
        onFx(() -> {
            this.model.open("file1999");
            return null;
        });
        eventually("the files are rated", () -> !this.model.rows().isEmpty());
        onFx(() -> {
            this.model.queryProperty().set("file2000");
            // the rows of the query before are still shown
            this.model.accept();
            return null;
        });
        eventually("the file is opened", () -> !this.context.calls.isEmpty());
        assertEquals(List.of("open " + ROOT.resolve("dir2000/file2000.txt")), this.context.calls);
    }

    @Test
    void manyFilesAreRatedInTheBackgroundAndOnlyTheLatestQueryIsShown() throws Exception {
        this.context.indexed(IntStream.range(0, QuickOpenViewModel.AT_ONCE + 1)
                .mapToObj(i -> "dir" + i + "/file" + i + ".txt").toArray(String[]::new));
        onFx(() -> {
            this.model.open("file1");
            this.model.queryProperty().set("file2000");
            return null;
        });
        eventually("the files are rated", () -> !this.model.rows().isEmpty());
        final var rows = onFx(() -> List.copyOf(this.model.rows()));
        assertEquals("file2000.txt dir2000", describe(rows).getFirst());
        assertEquals(Messages.format("quickOpen.count", 1, QuickOpenViewModel.AT_ONCE + 1),
                onFx(() -> this.model.statusProperty().get()));
    }

    @Test
    void whileTheFolderIsIndexedTheFooterSaysSo() throws Exception {
        this.context.index = new FileIndex.Snapshot(Optional.of(ROOT),
                List.of(new FileIndex.Entry(ROOT.resolve("a.txt"), "a.txt")), false, false);
        onFx(() -> {
            this.model.open("a");
            return null;
        });
        assertEquals(Messages.format("quickOpen.indexing", 1), onFx(() -> this.model.statusProperty().get()));
    }

    private static List<String> describe(final List<Row> rows) {
        return rows.stream().map(row -> switch (row) {
            case FileRow file -> file.name() + " " + file.folder() + (file.open() ? " open" : "");
            case Section(final var title) -> "[" + title + "]";
            case LineRow line -> line.text();
            case SymbolRow symbol -> "@" + symbol.path() + " " + symbol.position().line();
            case Message message -> message.text();
        }).toList();
    }

    private record Document(String name, Optional<Path> path) implements OpenDocument {
    }

    private static final class TestContext implements QuickOpenViewModel.Context {

        private final List<OpenDocument> documents = new ArrayList<>();
        private final List<Path> recent = new ArrayList<>();
        private final List<String> calls = new ArrayList<>();
        private final List<String> events = new ArrayList<>();
        private FileIndex.Snapshot index = FileIndex.Snapshot.EMPTY;
        private OptionalInt lines = OptionalInt.empty();
        private OutlineIndex outline = OutlineIndex.EMPTY;

        void indexed(final String... files) {
            this.index = new FileIndex.Snapshot(Optional.of(ROOT), List.of(files).stream()
                    .map(file -> new FileIndex.Entry(ROOT.resolve(file), file)).toList(), false, true);
        }

        OpenDocument open(final String file) {
            final var path = ROOT.resolve(file);
            final var document = new Document(path.getFileName().toString(), Optional.of(path));
            this.documents.add(document);
            return document;
        }

        @Override
        public FileIndex.Snapshot index() {
            return this.index;
        }

        @Override
        public void refresh() {
            this.events.add("refresh");
        }

        @Override
        public List<OpenDocument> documents() {
            return List.copyOf(this.documents);
        }

        @Override
        public List<Path> recentFiles() {
            return List.copyOf(this.recent);
        }

        @Override
        public String excluded() {
            return "target, node_modules";
        }

        @Override
        public OutlineIndex outline() {
            return this.outline;
        }

        @Override
        public OptionalInt lines() {
            return this.lines;
        }

        @Override
        public void show(final OpenDocument document, final Optional<LinePosition> position) {
            this.calls.add("show " + document.name() + position.map(at -> " " + at).orElse(""));
        }

        @Override
        public void open(final Path file, final Optional<LinePosition> position) {
            this.calls.add("open " + file + position.map(at -> " " + at).orElse(""));
        }

        @Override
        public void goToLine(final LinePosition position) {
            this.calls.add("line " + position);
        }

        @Override
        public void focusEditor() {
            this.events.add("focus");
        }
    }
}
