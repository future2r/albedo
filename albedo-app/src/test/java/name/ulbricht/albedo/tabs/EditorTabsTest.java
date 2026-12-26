package name.ulbricht.albedo.tabs;

import static name.ulbricht.albedo.FxTesting.await;
import static name.ulbricht.albedo.FxTesting.eventually;
import static name.ulbricht.albedo.FxTesting.onFx;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.nio.file.attribute.FileTime;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalDouble;
import java.util.OptionalInt;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.concurrent.CancellationException;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

import javafx.application.Platform;
import javafx.scene.Node;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.TextField;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.VBox;
import javafx.scene.text.Font;

import name.ulbricht.albedo.Messages;
import name.ulbricht.albedo.core.edit.Search;
import name.ulbricht.albedo.core.io.DocumentReader;
import name.ulbricht.albedo.core.language.LanguageChoice;
import name.ulbricht.albedo.core.language.LanguageRegistry;
import name.ulbricht.albedo.core.language.LanguageResolver;
import name.ulbricht.albedo.core.settings.EditorSettings;
import name.ulbricht.albedo.core.settings.IndentChoice;
import name.ulbricht.albedo.core.settings.SettingsStore;
import name.ulbricht.albedo.core.task.Task;
import name.ulbricht.albedo.core.task.TaskService;
import name.ulbricht.albedo.core.testing.InMemoryPreferences;
import name.ulbricht.albedo.core.testing.TestLanguage;
import name.ulbricht.albedo.core.text.Encoding;
import name.ulbricht.albedo.core.text.LineSeparator;
import name.ulbricht.albedo.core.workspace.DiskWatcher;
import name.ulbricht.albedo.dialog.FileDialogs;
import name.ulbricht.albedo.dialog.UnsavedChangesDialog.Choice;
import name.ulbricht.albedo.editor.EditorView;
import name.ulbricht.albedo.editor.Mark;
import name.ulbricht.albedo.spi.CommandResult;
import name.ulbricht.albedo.spi.Diagnostic;
import name.ulbricht.albedo.spi.EditingRules;
import name.ulbricht.albedo.spi.Fix;
import name.ulbricht.albedo.spi.FormatSettings;
import name.ulbricht.albedo.spi.Formatter;
import name.ulbricht.albedo.spi.IndentRule;
import name.ulbricht.albedo.spi.Language;
import name.ulbricht.albedo.spi.LanguageCommand;
import name.ulbricht.albedo.spi.Severity;
import name.ulbricht.albedo.spi.Validator;
import name.ulbricht.albedo.theme.Theme;
import name.ulbricht.albedo.theme.ThemeManager;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import jfx.incubator.scene.control.richtext.CodeArea;
import jfx.incubator.scene.control.richtext.TextPos;
import jfx.incubator.scene.control.richtext.model.StyleAttributeMap;

final class EditorTabsTest {

    private static final TestLanguage ALPHA = TestLanguage.of("alpha");
    private static final TestLanguage BETA = TestLanguage.of("beta");
    // a language whose Tab always inserts a tab
    private static final Language GAMMA = new Language() {

        @Override
        public String id() {
            return "gamma";
        }

        @Override
        public String displayName() {
            return "Gamma";
        }

        @Override
        public Set<String> extensions() {
            return Set.of("gamma");
        }

        @Override
        public EditingRules editingRules() {
            return EditingRules.NONE.withIndent(IndentRule.fixed("\t"));
        }
    };

    // a language whose validator marks every text, but fails at "boom"
    private static final Language DELTA = new Language() {

        @Override
        public String id() {
            return "delta";
        }

        @Override
        public String displayName() {
            return "Delta";
        }

        @Override
        public Set<String> extensions() {
            return Set.of("delta");
        }

        @Override
        public Optional<Validator> validator() {
            return Optional.of(text -> {
                if (text.contains("boom")) {
                    throw new IllegalStateException("boom (expected by the test)");
                }
                return List.of(new Diagnostic(0, 1, Severity.ERROR, "Marked"));
            });
        }
    };
    // a language that fails at everything it may bring
    private static final Language EPSILON = new Language() {

        @Override
        public String id() {
            return "epsilon";
        }

        @Override
        public String displayName() {
            return "Epsilon";
        }

        @Override
        public Set<String> extensions() {
            return Set.of("epsilon");
        }

        @Override
        public Optional<Validator> validator() {
            throw new IllegalStateException("broken (expected by the test)");
        }

        @Override
        public Optional<Formatter> formatter() {
            throw new IllegalStateException("broken (expected by the test)");
        }
    };

    // a language whose formatter writes the prescribed indentation for ">", but fails at "boom"
    private static final Language ZETA = new Language() {

        @Override
        public String id() {
            return "zeta";
        }

        @Override
        public String displayName() {
            return "Zeta";
        }

        @Override
        public Set<String> extensions() {
            return Set.of("zeta");
        }

        @Override
        public Optional<Formatter> formatter() {
            return Optional.of((text, settings) -> {
                if (text.contains("boom")) {
                    throw new IllegalStateException("boom (expected by the test)");
                }
                return text.replace(">", settings.indent().orElse("none"));
            });
        }
    };

    private final TaskService tasks = new TaskService();
    private DiskWatcher watcher;
    private Locale locale;
    private EditorTabs tabs;

    @TempDir
    private Path directory;

    @BeforeEach
    void createTabs() throws Exception {
        this.locale = Locale.getDefault();
        Locale.setDefault(Locale.ROOT);
        // the tests pass changes on the disk themselves
        this.watcher = new DiskWatcher(_ -> { });
        final var reader = new DocumentReader(StandardCharsets.ISO_8859_1, LineSeparator.LF);
        final var resolver = new LanguageResolver(new LanguageRegistry(List.of(ALPHA, BETA, GAMMA, DELTA,
                EPSILON, ZETA)));
        final var dialogs = new FileDialogs(new SettingsStore(InMemoryPreferences.root()).lastDirectories(),
                this.tasks);
        this.tabs = onFx(() -> new EditorTabs(this.tasks, reader, resolver, dialogs, new ThemeManager(Theme.LIGHT),
                this.watcher));
    }

    @AfterEach
    void stop() throws Exception {
        this.watcher.close();
        this.tasks.close();
        Locale.setDefault(this.locale);
    }

    @Test
    void newFilesAreNumbered() throws Exception {
        final var names = onFx(() -> {
            this.tabs.newFile();
            final var second = this.tabs.newFile();
            this.tabs.newFile();
            await(this.tabs.close(second));
            this.tabs.newFile();
            return this.tabs.tabs().stream().map(tab -> tab.tab().getText()).toList();
        });
        assertEquals(List.of("Untitled-1", "Untitled-3", "Untitled-2"), names);
    }

    @Test
    void aNewFileHasACaretToTypeAt() throws Exception {
        // without a caret position the editor shows no caret and ignores what is typed
        assertEquals(TextPos.ZERO, onFx(() -> this.tabs.newFile().editor().area().getCaretPosition()));
    }

    @Test
    void editsMarkTheTabUntilItIsSaved() throws Exception {
        final var file = Files.writeString(this.directory.resolve("notes.txt"), "one\r\ntwo\r\n");
        final var tab = open(file);
        assertEquals("one\ntwo\n", onFx(() -> tab.editor().text()));
        assertEquals("notes.txt", onFx(() -> tab.tab().getText()));
        assertEquals(file.toString(), onFx(() -> tab.tab().getTooltip().getText()));

        onFx(() -> tab.editor().area().appendText("three"));
        assertEquals("notes.txt ●", onFx(() -> tab.tab().getText()));
        assertTrue(save(tab));
        assertEquals("notes.txt", onFx(() -> tab.tab().getText()));
        assertEquals("one\r\ntwo\r\nthree", Files.readString(file), "the line separator of the file is kept");
    }

    @Test
    void aNewSeparatorAndByteOrderMarkAreSaved() throws Exception {
        final var file = Files.writeString(this.directory.resolve("mixed.txt"), "a\nb\r\nc\r\n");
        final var tab = open(file);
        assertEquals(LineSeparator.CRLF, onFx(() -> tab.lineSeparatorProperty().get()));
        assertTrue(onFx(() -> tab.mixedSeparatorsProperty().get()));

        onFx(() -> {
            this.tabs.changeLineSeparator(tab, LineSeparator.LF);
            this.tabs.changeByteOrderMark(tab, true);
            return null;
        });
        assertFalse(onFx(() -> tab.mixedSeparatorsProperty().get()));
        assertEquals(new Encoding(StandardCharsets.UTF_8, true), onFx(() -> tab.encodingProperty().get()));
        assertEquals("mixed.txt ●", onFx(() -> tab.tab().getText()));
        assertTrue(save(tab));
        assertEquals("\uFEFFa\nb\nc\n", Files.readString(file));
    }

    @Test
    void theNameFollowsTheFileOfTheDocument() throws Exception {
        final var names = onFx(() -> {
            final var tab = this.tabs.newFile();
            final var before = tab.nameProperty().get();
            tab.document().savedAs(this.directory.resolve("saved.txt"));
            tab.update();
            return List.of(before, tab.nameProperty().get());
        });
        assertEquals(List.of("Untitled-1", "saved.txt"), names);
    }

    @Test
    void theEditorShowsTheSubstitutesThatWereSaved() throws Exception {
        final var state = onFx(() -> {
            final var editor = this.tabs.newFile().editor();
            editor.load("a\u20AC\nb\u20ACc");
            editor.area().select(TextPos.ofLeading(1, 2));
            editor.showFile("a?\nb?c");
            return List.of(editor.text(), editor.area().getCaretPosition(), editor.isModified());
        });
        assertEquals(List.of("a?\nb?c", TextPos.ofLeading(1, 2), false), state);
    }

    @Test
    void anOpenFileIsSelectedInsteadOfOpenedAgain() throws Exception {
        final var file = Files.writeString(this.directory.resolve("a.txt"), "a");
        open(file);
        onFx(this.tabs::newFile);
        open(file);
        assertEquals(2, onFx(() -> this.tabs.tabs().size()));
        assertEquals("a.txt", onFx(() -> this.tabs.selectedProperty().get().name()));
    }

    @Test
    void closingAnUnmodifiedDocumentAsksNothing() throws Exception {
        final var tab = open(Files.writeString(this.directory.resolve("a.txt"), "a"));
        assertTrue(onFx(() -> await(this.tabs.closeAll())));
        assertFalse(onFx(() -> this.tabs.tabs().contains(tab)));
    }

    @Test
    void closingAllKeepsEveryDocumentOpenIfTheUserKeepsOne() throws Exception {
        final var saved = this.directory.resolve("saved.txt");
        final var asked = modified("saved.txt", "discarded.txt", "kept.txt");
        final var answers = Map.of("saved.txt", Choice.SAVE, "discarded.txt", Choice.DISCARD, "kept.txt",
                Choice.CANCEL);
        onFx(() -> {
            this.tabs.unsaved(name -> {
                asked.add(name);
                return answers.get(name);
            });
            return null;
        });
        assertFalse(await(onFx(this.tabs::closeAll)));
        assertEquals(List.of("saved.txt", "discarded.txt", "kept.txt"), asked);
        assertEquals("a!", Files.readString(saved));
        assertEquals(List.of("saved.txt", "discarded.txt ●", "kept.txt ●"), onFx(() -> this.tabs.tabs().stream()
                .map(tab -> tab.tab().getText()).toList()), "the changes given up are still there");
        assertEquals("kept.txt", onFx(() -> this.tabs.selectedProperty().get().name()));
    }

    @Test
    void closingAllAsksAgainForADocumentEditedSinceItsAnswer() throws Exception {
        final var asked = modified("a.txt", "b.txt");
        onFx(() -> {
            final var first = this.tabs.tabs().getFirst();
            this.tabs.unsaved(name -> {
                if (name.equals("b.txt")) {
                    first.editor().area().appendText("?");
                }
                asked.add(name);
                return Choice.DISCARD;
            });
            return null;
        });
        assertTrue(await(onFx(this.tabs::closeAll)));
        assertEquals(List.of("a.txt", "b.txt", "a.txt"), asked);
        assertEquals(List.of(), onFx(this.tabs::tabs));
        assertEquals("a", Files.readString(this.directory.resolve("a.txt")));
    }

    @Test
    void textTypedWhileAClosingDocumentIsSavedIsAskedForAgain() throws Exception {
        for (final var all : List.of(true, false)) {
            final var asked = modified("typed.txt");
            final var tab = onFx(() -> this.tabs.selectedProperty().get());
            final var answers = new ArrayList<>(List.of(Choice.SAVE, Choice.CANCEL));
            whileRunning("task.save", "typed.txt", () -> tab.editor().area().appendText("late"));
            onFx(() -> {
                this.tabs.unsaved(name -> {
                    asked.add(name);
                    return answers.removeFirst();
                });
                return null;
            });
            assertFalse(await(onFx(() -> all ? this.tabs.closeAll() : this.tabs.close(tab))));
            assertEquals(List.of("typed.txt", "typed.txt"), asked);
            assertEquals("a!late", onFx(() -> tab.editor().text()));
            assertEquals("a!", Files.readString(this.directory.resolve("typed.txt")));
            assertTrue(onFx(() -> this.tabs.tabs().contains(tab)), "still open");
            onFx(() -> {
                this.tabs.unsaved(_ -> Choice.DISCARD);
                return null;
            });
            assertTrue(await(onFx(() -> this.tabs.close(tab))));
        }
    }

    @Test
    void aDocumentClosedTwiceLeavesItsFolderWatchedForTheOthers() throws Exception {
        open(Files.writeString(this.directory.resolve("other.txt"), "o"));
        modified("twice.txt");
        final var tab = onFx(() -> this.tabs.selectedProperty().get());
        final var answers = new ArrayList<>(List.of(Choice.SAVE, Choice.DISCARD));
        whileRunning("task.save", "twice.txt", () -> this.tabs.close(tab));
        onFx(() -> {
            this.tabs.unsaved(_ -> answers.removeFirst());
            return null;
        });
        assertTrue(await(onFx(() -> this.tabs.close(tab))));
        assertEquals(List.of(), answers);
        assertEquals(List.of("other.txt"), onFx(() -> this.tabs.tabs().stream().map(EditorTab::name).toList()));
        // folders are watched in the order of the calls, so what came before is done when the next one is watched
        final var next = Files.createDirectory(this.directory.resolve("next"));
        open(Files.writeString(next.resolve("next.txt"), "n"));
        eventually("the next folder is watched", () -> this.watcher.isWatched(next));
        assertTrue(this.watcher.isWatched(this.directory));
    }

    /// Runs an action on the JavaFX thread once, while a task is running.
    ///
    /// @param title the key of the title of the task
    /// @param name the name of the document in the title
    /// @param action the action
    private void whileRunning(final String title, final String name, final Runnable action) {
        final var done = new AtomicBoolean();
        // the task starts on the JavaFX thread; what happens right then comes before its result
        this.tasks.addListener(() -> {
            if (Platform.isFxApplicationThread() && this.tasks.running().stream()
                    .anyMatch(task -> task.title().equals(Messages.format(title, name)))
                    && done.compareAndSet(false, true)) {
                action.run();
            }
        });
    }

    /// Opens new files with the text `a` and adds `!` to each.
    ///
    /// @return an empty list for the names asked for
    private List<String> modified(final String... names) throws Exception {
        for (final var name : names) {
            final var tab = open(Files.writeString(this.directory.resolve(name), "a"));
            onFx(() -> {
                tab.editor().area().appendText("!");
                return null;
            });
        }
        return new ArrayList<>();
    }

    @Test
    void aFileChangedOnTheDiskIsReadAgain() throws Exception {
        final var file = Files.writeString(this.directory.resolve("a.txt"), "one\ntwo\n");
        final var tab = open(file);
        eventually("the folder of an open file is watched", () -> this.watcher.isWatched(this.directory));
        changeOnDisk(file, "one\ntwo\nthree\n");
        assertEquals("one\ntwo\nthree\n", onFx(() -> tab.editor().text()), "read again");
        assertFalse(onFx(() -> tab.editor().isModified()));
    }

    @Test
    void unsavedChangesAreKeptUntilTheUserDecides() throws Exception {
        final var file = Files.writeString(this.directory.resolve("a.txt"), "one\n");
        final var tab = open(file);
        onFx(() -> {
            tab.editor().area().appendText("mine");
            return null;
        });
        changeOnDisk(file, "theirs\n");
        assertTrue(onFx(tab::isChangedShown), "asked");
        assertEquals("one\nmine", onFx(() -> tab.editor().text()));
    }

    @Test
    void aDocumentIsComparedWithItsFileInThePlaceOfItsEditor() throws Exception {
        final var file = Files.writeString(this.directory.resolve("a.txt"), "one\ntwo\n");
        final var tab = open(file);
        onFx(() -> {
            tab.editor().area().appendText("mine");
            return null;
        });
        assertTrue(onFx(() -> tab.comparableProperty().getValue()));
        await(onFx(() -> this.tabs.compareWithFile(tab)));
        final var view = onFx(() -> tab.comparison().orElseThrow());
        eventually("compared", () -> view.count() == 1);
        assertFalse(onFx(tab::isChangedShown), "the bar of the comparison tells about no change");
        assertTrue(onFx(() -> isInside(tab.editor().area(), view.node())), "the editor is part of the comparison");

        changeOnDisk(file, "zero\none\ntwo\n");
        eventually("the comparison follows the file", () -> view.count() == 2);
        assertEquals(Optional.of(view), onFx(tab::comparison), "still compared");

        assertTrue(save(tab));
        assertFalse(onFx(tab::isChangedShown), "the file holds the document now");
        assertEquals(Optional.empty(), onFx(tab::comparison));
        assertFalse(onFx(() -> isInside(tab.editor().area(), view.node())), "the editor got its place back");
        assertEquals("one\ntwo\nmine", Files.readString(file));
    }

    @Test
    void aSecondComparisonTakesTheEditorFromTheFirst() throws Exception {
        final var file = Files.writeString(this.directory.resolve("a.txt"), "one\n");
        final var tab = open(file);
        onFx(() -> {
            tab.editor().area().appendText("mine");
            return null;
        });
        await(onFx(() -> this.tabs.compareWithFile(tab)));
        final var first = onFx(() -> tab.comparison().orElseThrow());
        await(onFx(() -> this.tabs.compareWithFile(tab)));
        final var second = onFx(() -> tab.comparison().orElseThrow());
        assertFalse(first == second, "a new comparison");
        assertTrue(onFx(() -> isInside(tab.editor().area(), second.node())), "the editor is part of the new one");
        assertTrue(onFx(() -> isInside(second.node(), tab.tab().getContent())), "the new one is shown");
        eventually("compared", () -> second.count() == 1);
    }

    @Test
    void aDocumentWithoutUnsavedChangesOrFileIsNotCompared() throws Exception {
        final var file = Files.writeString(this.directory.resolve("a.txt"), "one\n");
        final var tab = open(file);
        assertFalse(onFx(() -> tab.comparableProperty().getValue()), "no unsaved changes");
        final var untitled = onFx(() -> {
            final var created = this.tabs.newFile();
            created.editor().area().appendText("text");
            return created;
        });
        assertFalse(onFx(() -> untitled.comparableProperty().getValue()), "no file");
        await(onFx(() -> this.tabs.compareWithFile(untitled)));
        assertEquals(Optional.empty(), onFx(untitled::comparison));
    }

    private static boolean isInside(final Node node, final Node ancestor) {
        for (var parent = node.getParent(); parent != null; parent = parent.getParent()) {
            if (parent == ancestor) {
                return true;
            }
        }
        return false;
    }

    @Test
    void textTypedWhileTheFileIsReadAgainIsKept() throws Exception {
        final var file = Files.writeString(this.directory.resolve("a.txt"), "one\n");
        final var tab = open(file);
        final var typed = new AtomicBoolean();
        // the reading starts on the FX thread; typing right then comes before its result
        this.tasks.addListener(() -> {
            if (Platform.isFxApplicationThread() && !this.tasks.running().isEmpty() && typed.compareAndSet(false,
                    true)) {
                tab.editor().area().appendText("mine");
            }
        });
        changeOnDisk(file, "theirs\n");
        assertTrue(typed.get(), "typed while reading");
        assertEquals("one\nmine", onFx(() -> tab.editor().text()));
        assertTrue(onFx(tab::isChangedShown), "asked instead of replaced");
    }

    @Test
    void anUnmodifiedDocumentThatIsReadAgainTwiceAsksNothing() throws Exception {
        final var file = Files.writeString(this.directory.resolve("a.txt"), "one\n");
        final var tab = open(file);
        Files.writeString(file, "theirs\n");
        Files.setLastModifiedTime(file, FileTime.from(Files.getLastModifiedTime(file).toInstant().plusSeconds(2)));
        final var folder = Set.of(this.directory.toAbsolutePath());
        final var checks = onFx(() -> List.of(this.tabs.changedOnDisk(folder), this.tabs.changedOnDisk(folder)));
        await(checks.get(0));
        await(checks.get(1));
        assertEquals("theirs\n", onFx(() -> tab.editor().text()));
        assertFalse(onFx(tab::isChangedShown));
    }

    @Test
    void aChangeOfATextThatIsReadAgainMeanwhileIsDropped() throws Exception {
        final var file = Files.writeString(this.directory.resolve("again.alpha"), "one\ntwo\nthree");
        final var tab = open(file);
        final var started = new CountDownLatch(1);
        final var release = new CountDownLatch(1);
        final var slow = new LanguageCommand("slow", "Slow Change", context -> {
            started.countDown();
            waitFor(release);
            return new CommandResult.Replace(context.text().replace("three", "3"));
        });
        final var running = onFx(() -> this.tabs.run(tab, slow));
        assertTrue(started.await(10, TimeUnit.SECONDS));
        changeOnDisk(file, "theirs\nand\nmore\nlines");
        release.countDown();
        assertFalse(await(running));
        assertEquals("theirs\nand\nmore\nlines", onFx(() -> tab.editor().text()));
    }

    private static void waitFor(final CountDownLatch latch) {
        try {
            latch.await(10, TimeUnit.SECONDS);
        } catch (InterruptedException _) {
            Thread.currentThread().interrupt();
        }
    }

    @Test
    void theBarAboutAChangeOnTheDiskFollowsARenamedFile() throws Exception {
        final var file = Files.writeString(this.directory.resolve("before.txt"), "one\n");
        final var tab = open(file);
        onFx(() -> tab.editor().area().appendText("mine"));
        changeOnDisk(file, "theirs\n");
        final var renamed = this.directory.resolve("after.txt");
        Files.move(file, renamed);
        final var content = onFx(() -> {
            this.tabs.moved(file, renamed);
            return (BorderPane) tab.tab().getContent();
        });
        assertEquals("after.txt was changed on the disk.",
                onFx(() -> ((Label) content.getTop().lookup(".label")).getText()));
        onFx(() -> press(content, "changed.reload"));
        eventually("read again", () -> tab.editor().text().equals("theirs\n"));
    }

    // presses a button of the bar above the editor
    private static Button press(final BorderPane content, final String key) {
        final var button = ((HBox) content.getTop()).getChildren().stream().filter(Button.class::isInstance)
                .map(Button.class::cast).filter(shown -> shown.getText().equals(Messages.get(key))).findFirst()
                .orElseThrow();
        button.fire();
        return button;
    }

    @Test
    void keptChangesCountAsModifiedAlsoAfterTheyAreUndone() throws Exception {
        final var file = Files.writeString(this.directory.resolve("a.txt"), "one\n");
        final var tab = open(file);
        final var content = onFx(() -> {
            final var pane = (BorderPane) tab.tab().getContent();
            // the area undoes through its skin, which it gets with the style sheets of a scene
            new Scene(pane).getRoot().applyCss();
            tab.editor().area().appendText("mine");
            return pane;
        });
        changeOnDisk(file, "theirs\n");
        onFx(() -> press(content, "changed.keep"));
        assertFalse(onFx(tab::isChangedShown));
        onFx(() -> {
            tab.editor().area().undo();
            return null;
        });
        assertEquals("one\n", onFx(() -> tab.editor().text()));
        assertTrue(onFx(() -> tab.editor().isModified()), "the file holds another text");
    }

    @Test
    void whatIsSavedWhileTheFileIsReadAgainStays() throws Exception {
        final var file = Files.writeString(this.directory.resolve("a.txt"), "one\n".repeat(100_000));
        final var tab = open(file);
        final var content = onFx(() -> {
            tab.editor().area().appendText("mine");
            return (BorderPane) tab.tab().getContent();
        });
        changeOnDisk(file, "theirs\n".repeat(100_000));
        final var saved = onFx(() -> {
            press(content, "changed.reload");
            // the first attempt asks again, the second one overwrites the file
            return this.tabs.save(tab).thenCompose(_ -> this.tabs.save(tab));
        });
        assertTrue(await(saved));
        eventually("nothing runs", () -> this.tasks.running().isEmpty());
        assertEquals(Files.readString(file), onFx(() -> tab.editor().text()));
    }

    @Test
    void aChangeNobodyNoticedIsNotOverwrittenWithoutAsking() throws Exception {
        final var file = Files.writeString(this.directory.resolve("a.txt"), "one\n");
        final var tab = open(file);
        type(tab, "mine ");
        Files.writeString(file, "theirs\n");
        Files.setLastModifiedTime(file, FileTime.from(Files.getLastModifiedTime(file).toInstant().plusSeconds(2)));
        assertFalse(save(tab));
        assertEquals("theirs\n", Files.readString(file));
        assertTrue(onFx(tab::isChangedShown));
        assertTrue(save(tab), "the user knows about the change now");
        assertEquals("mine one\n", Files.readString(file));

        // also while the document is compared with the file as it was
        type(tab, "again ");
        await(onFx(() -> this.tabs.compareWithFile(tab)));
        Files.writeString(file, "theirs\n");
        Files.setLastModifiedTime(file, FileTime.from(Files.getLastModifiedTime(file).toInstant().plusSeconds(2)));
        assertFalse(save(tab));
        assertEquals("theirs\n", Files.readString(file));
    }

    @Test
    void aFileRenamedWhileItsSavingStartsIsNotCreatedAgain() throws Exception {
        final var file = Files.writeString(this.directory.resolve("a.txt"), "one\n");
        final var other = this.directory.resolve("b.txt");
        final var tab = open(file);
        type(tab, "mine ");
        assertFalse(await(onFx(() -> {
            final var saved = this.tabs.save(tab);
            Files.move(file, other);
            this.tabs.moved(file, other);
            return saved;
        })));
        assertFalse(Files.exists(file));
        assertEquals("one\n", Files.readString(other));
        assertTrue(save(tab));
        assertEquals("mine one\n", Files.readString(other));
    }

    @Test
    void theProblemsOfATextStayCurrentWhenItsLineSeparatorChanges() throws Exception {
        final var tab = open(Files.writeString(this.directory.resolve("a.delta"), "text\n"));
        eventually("marked", () -> tab.editor().marksCurrent());
        onFx(() -> {
            this.tabs.changeLineSeparator(tab, LineSeparator.CRLF);
            return null;
        });
        eventually("marked again", () -> tab.editor().marksCurrent());
    }

    @Test
    void aFileThatIsReadAgainFindsItsLanguageAndItsEditorConfigAgain() throws Exception {
        final var config = Files.writeString(this.directory.resolve(".editorconfig"),
                "root = true\n[*]\nindent_style = space\nindent_size = 3\n");
        final var file = Files.writeString(this.directory.resolve("unknown"), "");
        final var tab = open(file);
        assertEquals("   ", onFx(() -> tab.indentProperty().get().unit()));
        Files.writeString(config, "root = true\n[*]\nindent_style = space\nindent_size = 5\n");
        changeOnDisk(file, "!beta\n");
        assertEquals(new LanguageChoice.ByContent(BETA), onFx(() -> tab.languageProperty().get()));
        eventually("the new indentation", () -> tab.indentProperty().get().unit().equals("     "));
    }

    @Test
    void savingHidesTheQuestionAboutAChangeOnTheDisk() throws Exception {
        final var file = Files.writeString(this.directory.resolve("a.txt"), "one\n");
        final var tab = open(file);
        onFx(() -> {
            tab.editor().area().appendText("mine");
            return null;
        });
        changeOnDisk(file, "theirs\n");
        assertTrue(onFx(tab::isChangedShown));
        assertTrue(save(tab));
        assertFalse(onFx(tab::isChangedShown), "the file holds the document now");
        assertEquals("one\nmine", Files.readString(file));
    }

    @Test
    void savingAsAnOpenFileClosesItsOtherTab() throws Exception {
        final var file = Files.writeString(this.directory.resolve("a.txt"), "old");
        final var other = open(file);
        final var saved = onFx(() -> {
            final var tab = this.tabs.newFile();
            tab.editor().area().appendText("new");
            return this.tabs.saveAs(tab, file);
        });
        assertTrue(await(saved));
        assertEquals("new", Files.readString(file));
        assertFalse(onFx(() -> this.tabs.tabs().contains(other)), "one tab for one file");
        assertEquals(List.of("a.txt"), onFx(() -> this.tabs.tabs().stream().map(EditorTab::name).toList()));
    }

    @Test
    void whatIsTypedIntoTheOtherTabMeanwhileIsNotLost() throws Exception {
        final var file = Files.writeString(this.directory.resolve("a.txt"), "old");
        final var other = open(file);
        assertTrue(await(onFx(() -> {
            final var tab = this.tabs.newFile();
            tab.editor().area().appendText("new");
            final var saved = this.tabs.saveAs(tab, file);
            other.editor().area().appendText(" and typed");
            return saved;
        })));
        assertEquals("new", Files.readString(file));
        assertTrue(onFx(() -> this.tabs.tabs().contains(other)));
        assertTrue(onFx(other::isChangedShown), "the user decides");
        assertEquals("old and typed", onFx(() -> other.editor().text()));
    }

    @Test
    void aFileReadAgainInAnotherCharsetShowsItsText() throws Exception {
        final var file = Files.write(this.directory.resolve("a.txt"), "ä\n".getBytes(StandardCharsets.ISO_8859_1));
        final var tab = open(file);
        await(onFx(() -> this.tabs.reopen(tab, StandardCharsets.UTF_16LE)));
        assertEquals(StandardCharsets.UTF_16LE, onFx(() -> tab.document().encoding().charset()));
        await(onFx(() -> this.tabs.reopen(tab, StandardCharsets.ISO_8859_1)));
        assertEquals("ä\n", onFx(() -> tab.editor().text()));
        assertFalse(onFx(() -> tab.editor().isModified()));

        // what is saved while the file is read is not replaced by the text before
        type(tab, "b");
        reopenWhileSaving(tab, () -> this.tabs.save(tab));
        assertEquals("bä\n", onFx(() -> tab.editor().text()));
        assertEquals("bä\n", Files.readString(file, StandardCharsets.ISO_8859_1));

        // nor is that of another file it is saved in
        type(tab, "c");
        final var other = this.directory.resolve("b.txt");
        reopenWhileSaving(tab, () -> this.tabs.saveAs(tab, other));
        assertEquals("cbä\n", onFx(() -> tab.editor().text()));
        assertTrue(onFx(() -> tab.document().isFile(other)));
    }

    // starts to read the file again once it is being written, not while saving still looks at the file on the disk
    private void reopenWhileSaving(final EditorTab tab, final Callable<CompletableFuture<Boolean>> save)
            throws Exception {
        final var reopened = new CompletableFuture<Void>();
        whileRunning("task.save", "a.txt", () -> this.tabs.reopen(tab, StandardCharsets.ISO_8859_1)
                .whenComplete((_, _) -> reopened.complete(null)));
        assertTrue(await(onFx(save)));
        await(reopened);
    }

    @Test
    void aComparisonFollowsTheLanguageOfTheDocument() throws Exception {
        final var tab = open(Files.writeString(this.directory.resolve("a.txt"), "a KEY b\n"));
        await(onFx(() -> this.tabs.compareWithFile(tab)));
        final var segments = onFx(() -> {
            this.tabs.chooseLanguage(tab, Optional.of(ALPHA));
            return tab.comparison().orElseThrow().node().lookupAll(".code-area").stream()
                    .map(area -> ((CodeArea) area).getModel().getParagraph(0).getSegmentCount()).toList();
        });
        assertEquals(2, segments.size());
        assertTrue(segments.getFirst() > 1, "coloured");
        assertEquals(segments.getFirst(), segments.getLast());
    }

    @Test
    void withoutAFileToReadThereIsNoComparison() throws Exception {
        final var file = Files.writeString(this.directory.resolve("a.txt"), "a\n");
        final var tab = open(file);
        Files.delete(file);
        final var errors = new ArrayList<String>();
        await(onFx(() -> {
            this.tabs.errors((header, _) -> errors.add(header));
            return this.tabs.compareWithFile(tab);
        }));
        assertEquals(1, onFx(errors::size));
        assertEquals(Optional.empty(), onFx(tab::comparison));
        assertEquals(onFx(() -> tab.editor().area()), onFx(() -> ((BorderPane) tab.tab().getContent()).getCenter()));
        assertEquals(null, onFx(() -> ((BorderPane) tab.tab().getContent()).getTop()), "no bar");
    }

    @Test
    void aFileThatCannotBeSavedKeepsItsOtherTab() throws Exception {
        final var folder = Files.createDirectory(this.directory.resolve("gone"));
        final var file = Files.writeString(folder.resolve("a.txt"), "old");
        final var other = open(file);
        Files.delete(file);
        Files.delete(folder);
        final var errors = new ArrayList<String>();
        final var saved = onFx(() -> {
            this.tabs.errors((header, _) -> errors.add(header));
            final var tab = this.tabs.newFile();
            tab.editor().area().appendText("new");
            return this.tabs.saveAs(tab, file);
        });
        assertFalse(await(saved));
        assertEquals(1, onFx(errors::size));
        assertTrue(onFx(() -> this.tabs.tabs().contains(other)), "nothing took its place");
    }

    @Test
    void theFilesTheUserOpensOrSavesUnderANewNameAreTold() throws Exception {
        final var used = new ArrayList<Path>();
        onFx(() -> {
            this.tabs.onFileUsed(used::add);
            return null;
        });
        final var first = Files.writeString(this.directory.resolve("first.txt"), "1");
        final var second = Files.writeString(this.directory.resolve("second.txt"), "2");
        await(onFx(() -> this.tabs.restore(List.of(second), Optional.empty(), Map.of())));
        assertEquals(List.of(), onFx(() -> List.copyOf(used)), "the last session is not told");
        await(onFx(() -> this.tabs.open(List.of(first))));
        await(onFx(() -> this.tabs.open(List.of(second))));
        assertEquals(List.of(first, second), onFx(() -> List.copyOf(used)), "also a file that was open already");

        final var third = this.directory.resolve("third.txt");
        assertTrue(await(onFx(() -> {
            final var tab = this.tabs.newFile();
            tab.editor().area().appendText("3");
            return this.tabs.saveAs(tab, third);
        })));
        assertEquals(List.of(first, second, third), onFx(() -> List.copyOf(used)));
        assertTrue(save(onFx(() -> this.tabs.selectedProperty().get())));
        assertEquals(3, onFx(used::size), "saving under the same name is not told");
    }

    @Test
    void savingIsNoChangeOnTheDisk() throws Exception {
        final var file = Files.writeString(this.directory.resolve("a.txt"), "one\n");
        final var tab = open(file);
        onFx(() -> {
            tab.editor().area().appendText("two");
            return null;
        });
        assertTrue(save(tab));
        await(onFx(() -> {
            tab.editor().area().appendText("three");
            return this.tabs.changedOnDisk(Set.of(this.directory.toAbsolutePath()));
        }));
        assertFalse(onFx(tab::isChangedShown));
        assertEquals("one\ntwothree", onFx(() -> tab.editor().text()));
    }

    @Test
    void aFileWhoseTabWasClosedWhileWaitingIsOpenedAgain() throws Exception {
        final var waiting = Files.writeString(this.directory.resolve("waiting.txt"), "w");
        final var other = Files.writeString(this.directory.resolve("other.txt"), "o");
        open(waiting);
        // the open tab of waiting.txt waits behind the reading of other.txt and is closed meanwhile
        final var opened = onFx(() -> {
            final var future = this.tabs.open(List.of(other, waiting));
            await(this.tabs.close(this.tabs.selectedProperty().get()));
            return future;
        });
        await(opened);
        assertEquals(List.of("other.txt", "waiting.txt"),
                onFx(() -> this.tabs.tabs().stream().map(EditorTab::name).toList()));
    }

    @Test
    void theLastSessionIsRestoredInItsOrder() throws Exception {
        final var first = Files.writeString(this.directory.resolve("first.txt"), "1");
        final var second = Files.writeString(this.directory.resolve("second.txt"), "2");
        final var missing = this.directory.resolve("missing.txt");
        await(onFx(() -> this.tabs.restore(List.of(second, missing, first), Optional.of(second), Map.of())));
        assertEquals(List.of("second.txt", "first.txt"),
                onFx(() -> this.tabs.tabs().stream().map(EditorTab::name).toList()));
        assertEquals("second.txt", onFx(() -> this.tabs.selectedProperty().get().name()));
    }

    @Test
    void aCancelledOpenLeavesNoTabAndNoError() throws Exception {
        final var file = Files.writeString(this.directory.resolve("big.txt"), "text");
        // cancelled as soon as it starts: a small file would be read before a later cancel
        final var cancelled = new AtomicBoolean();
        this.tasks.addListener(() -> this.tasks.running().forEach(task -> {
            task.cancel();
            cancelled.set(true);
        }));
        await(onFx(() -> this.tabs.open(List.of(file))));
        assertTrue(cancelled.get(), "the reading was cancelled");
        assertTrue(onFx(() -> this.tabs.tabs().isEmpty()), "no tab and no error dialog");
    }

    @Test
    void buildingTheModelOfALargeTextStopsWhenItsTaskIsCancelled() throws Exception {
        final var text = "a line of text\n".repeat(500_000);
        final var started = new CountDownLatch(1);
        final var task = this.tasks.run("Building", () -> {
            started.countDown();
            // wait for the cancel without being interrupted by it
            while (!Thread.currentThread().isInterrupted()) {
                Thread.onSpinWait();
            }
            return EditorView.model(text);
        });
        started.await(5, TimeUnit.SECONDS);
        task.cancel();
        assertThrows(CancellationException.class, () -> task.result().get(5, TimeUnit.SECONDS));
        assertEquals(500_001, EditorView.model(text).size(), "outside of a task the model is complete");
    }

    @Test
    void aLargeFileOpensWhileTheUserInterfaceKeepsResponding() throws Exception {
        final var file = this.directory.resolve("large.txt");
        Files.writeString(file, "a line of text that is repeated many times\n".repeat(500_000));
        final var opened = onFx(() -> this.tabs.open(List.of(file)));
        var slowest = 0L;
        while (!opened.isDone()) {
            final var start = System.nanoTime();
            onFx(() -> null);
            slowest = Math.max(slowest, (System.nanoTime() - start) / 1_000_000);
            Thread.sleep(5);
        }
        await(opened);
        assertEquals(500_001, onFx(() -> this.tabs.selectedProperty().get().editor().area().getParagraphCount()));
        // generous for slow machines; reading the file on the JavaFX thread fails anyway
        assertTrue(slowest < 1000, "the user interface waited " + slowest + " ms");
    }

    @Test
    void aFileGetsTheLanguageOfItsNameOrOfItsContent() throws Exception {
        final var named = open(Files.writeString(this.directory.resolve("notes.alpha"), "!beta\n"));
        assertEquals(new LanguageChoice.ByFileName(ALPHA), onFx(() -> named.languageProperty().get()));
        final var detected = open(Files.writeString(this.directory.resolve("notes.txt"), "!beta\nKEY"));
        assertEquals(new LanguageChoice.ByContent(BETA), onFx(() -> detected.languageProperty().get()));
        final var plain = open(Files.writeString(this.directory.resolve("plain.txt"), "text"));
        assertEquals(new LanguageChoice.Fallback(), onFx(() -> plain.languageProperty().get()));
    }

    @Test
    void aNewFileFollowsWhatIsTypedUntilTheUserChooses() throws Exception {
        final var tab = onFx(this.tabs::newFile);
        type(tab, "!alpha\n");
        eventually("detected after typing pauses",
                () -> new LanguageChoice.ByContent(ALPHA).equals(tab.languageProperty().get()));
        assertEquals(StandardCharsets.ISO_8859_1, onFx(() -> tab.document().encoding().charset()),
                "a new file takes the charset of its language");

        onFx(() -> {
            this.tabs.chooseLanguage(tab, Optional.empty());
            return null;
        });
        type(tab, "!beta\n");
        // a second new file, typed into later, shows when the detection of the first one has run
        final var witness = onFx(this.tabs::newFile);
        type(witness, "!beta\n");
        eventually("the later file is detected",
                () -> new LanguageChoice.ByContent(BETA).equals(witness.languageProperty().get()));
        assertEquals(new LanguageChoice.ByUser(Optional.empty()), onFx(() -> tab.languageProperty().get()),
                "the user's choice stays");
        assertEquals(Encoding.UTF_8, onFx(() -> tab.document().encoding()), "plain text is UTF-8");
    }

    @Test
    void theStructureIsFoundWhenAFileIsOpenedAndWhenTypingPauses() throws Exception {
        final var tab = open(Files.writeString(this.directory.resolve("outlined.alpha"), "[one]\na=1\n"));
        eventually("found after opening", () -> tab.outlineProperty().get().nodes().size() == 2);
        assertEquals("one › a", onFx(() -> tab.outlineProperty().get().nodes().get(1).path()));
        onFx(() -> tab.editor().area().insertText(TextPos.ofLeading(2, 0), "b=2", StyleAttributeMap.EMPTY));
        eventually("found again after typing", () -> tab.outlineProperty().get().nodes().size() == 3);
        onFx(() -> tab.editor().area().insertText(TextPos.ofLeading(2, 0), "[!]\n", StyleAttributeMap.EMPTY));
        eventually("a failing outliner leaves the structure empty",
                () -> tab.outlineProperty().get().nodes().isEmpty() && !tab.outlineProperty().get().complete());
        assertTrue(onFx(() -> tab.outlineProperty().get().available()));
        onFx(() -> {
            this.tabs.chooseLanguage(tab, Optional.empty());
            return null;
        });
        assertFalse(onFx(() -> tab.outlineProperty().get().available()), "plain text has no outliner");
        assertTrue(onFx(() -> {
            this.tabs.chooseLanguage(tab, Optional.of(ALPHA));
            return tab.outlineProperty().get().pending();
        }), "while the structure is found it is on its way, not missing");
        eventually("found again", () -> !tab.outlineProperty().get().pending());
    }

    @Test
    void problemsAreMarkedWhenAFileIsOpenedAndWhenTypingPauses() throws Exception {
        final var tab = open(Files.writeString(this.directory.resolve("marked.alpha"), "a bad word\nodd"));
        eventually("marked after opening", () -> tab.editor().marksProperty().get().size() == 2);
        assertEquals(List.of(
                new Mark(0, 2, 5, Severity.ERROR, "Word bad", List.of(Fix.replace("Write good", 2, 3, "good"))),
                new Mark(1, 0, 3, Severity.WARNING, "Word odd", List.of(Fix.delete("Remove odd", 11, 3)))),
                onFx(() -> tab.editor().marksProperty().get()));
        onFx(() -> tab.editor().area().insertText(TextPos.ofLeading(1, 3), " bad", StyleAttributeMap.EMPTY));
        eventually("marked again after typing", () -> tab.editor().marksProperty().get().size() == 3);
        onFx(() -> {
            this.tabs.chooseLanguage(tab, Optional.empty());
            return null;
        });
        assertEquals(List.of(), onFx(() -> tab.editor().marksProperty().get()), "plain text has no validator");
    }

    @Test
    void aValidatorThatFailsTakesTheOldMarksAway() throws Exception {
        final var tab = open(Files.writeString(this.directory.resolve("a.delta"), "text\n"));
        eventually("marked after opening", () -> tab.editor().marksProperty().get().size() == 1);
        onFx(() -> tab.editor().area().insertText(TextPos.ofLeading(1, 0), "boom", StyleAttributeMap.EMPTY));
        assertEquals(1, onFx(() -> tab.editor().marksProperty().get().size()), "the first line keeps its mark");
        eventually("no marks of a text that was not checked", () -> tab.editor().marksProperty().get().isEmpty());
        onFx(() -> tab.editor().area().replaceText(TextPos.ofLeading(1, 0), TextPos.ofLeading(1, 4), "fine"));
        eventually("marked again", () -> tab.editor().marksProperty().get().size() == 1);
    }

    @Test
    void aFileOpensEvenIfItsLanguageFails() throws Exception {
        final var tab = open(Files.writeString(this.directory.resolve("a.epsilon"), "text"));
        assertEquals("text", onFx(() -> tab.editor().text()));
        assertFalse(await(onFx(() -> this.tabs.format(tab, FormatSettings.defaults()))), "it cannot format");
    }

    @Test
    void anOpenNeighbourCountsWithTheTextThatIsNotSaved() throws Exception {
        final var other = Files.writeString(this.directory.resolve("b.alpha"), "nothing");
        final var lonely = open(Files.writeString(this.directory.resolve("a.alpha"), "a lonely word"));
        eventually("marked while no other file has the word", () -> lonely.editor().marksProperty().get().size() == 1);
        final var neighbour = open(other);
        type(neighbour, "lonely ");
        eventually("not marked once the neighbour has the word, before it is saved",
                () -> lonely.editor().marksProperty().get().isEmpty());
        assertEquals("nothing", Files.readString(this.directory.resolve("b.alpha")), "not saved");
        onFx(() -> {
            // the neighbour has a single line
            neighbour.editor().deleteLines();
            return null;
        });
        eventually("marked again when the word is gone", () -> lonely.editor().marksProperty().get().size() == 1);
    }

    @Test
    void aClosedNeighbourCountsWithItsFileAgain() throws Exception {
        final var lonely = open(Files.writeString(this.directory.resolve("a.alpha"), "a lonely word"));
        final var file = Files.writeString(this.directory.resolve("b.alpha"), "nothing");
        final var neighbour = open(file);
        eventually("marked", () -> lonely.editor().marksProperty().get().size() == 1);
        // the file changes without its document being told, so only the document has no such word
        Files.writeString(file, "lonely too");
        assertTrue(await(onFx(() -> this.tabs.close(neighbour))));
        eventually("checked again with the file", () -> lonely.editor().marksProperty().get().isEmpty());
    }

    @Test
    void aNeighbourThatIsReadAgainCountsWithItsNewText() throws Exception {
        final var other = Files.writeString(this.directory.resolve("b.alpha"), "nothing");
        final var lonely = open(Files.writeString(this.directory.resolve("a.alpha"), "a lonely word"));
        open(other);
        eventually("marked", () -> lonely.editor().marksProperty().get().size() == 1);
        // the open neighbour is read again only after the documents of the folder were checked
        changeOnDisk(other, "lonely too");
        eventually("checked again with the text read again", () -> lonely.editor().marksProperty().get().isEmpty());
    }

    @Test
    void aChangeOnTheDiskChecksTheDocumentsThatCompareAgain() throws Exception {
        final var lonely = open(Files.writeString(this.directory.resolve("a.alpha"), "a lonely word"));
        eventually("marked", () -> lonely.editor().marksProperty().get().size() == 1);
        Files.writeString(this.directory.resolve("c.beta"), "lonely, but of another extension");
        Files.writeString(this.directory.resolve("c.alpha"), "lonely as well");
        await(onFx(() -> this.tabs.changedOnDisk(Set.of(this.directory.toAbsolutePath()))));
        eventually("a new file in the folder counts", () -> lonely.editor().marksProperty().get().isEmpty());
    }

    @Test
    void formattingAndCommandsReplaceTheTextAsOneEdit() throws Exception {
        final var tab = open(Files.writeString(this.directory.resolve("format.alpha"), "first  \nsecond \n"));
        assertTrue(await(onFx(() -> this.tabs.format(tab, FormatSettings.defaults().with(TestLanguage.UPPER, true)))));
        assertEquals("FIRST\nSECOND\n", onFx(() -> tab.editor().text()));
        assertTrue(onFx(() -> tab.editor().isModified()));
        assertTrue(await(onFx(() -> this.tabs.run(tab, ALPHA.commands().getFirst()))));
        assertEquals("SECOND\nFIRST", onFx(() -> tab.editor().text()));
        onFx(() -> {
            // the area undoes through its skin, which it has only in a window
            tab.editor().area().getModel().undo(null);
            tab.editor().area().getModel().undo(null);
            return null;
        });
        assertEquals("first  \nsecond \n", onFx(() -> tab.editor().text()));

        final var plain = open(Files.writeString(this.directory.resolve("plain.txt"), "text  "));
        assertFalse(await(onFx(() -> this.tabs.format(plain, FormatSettings.defaults()))), "no formatter");
    }

    @Test
    void aFixReplacesTheTextAsOneEditAndPutsTheCaretBehindIt() throws Exception {
        final var tab = open(Files.writeString(this.directory.resolve("fix.alpha"), "one\na bad word"));
        eventually("marked", () -> tab.editor().marksProperty().get().size() == 1);
        onFx(() -> {
            tab.editor().moveTo(1, 3);
            return null;
        });
        final var fixes = await(onFx(() -> this.tabs.fixesAtCaret(tab)));
        assertEquals(List.of(Fix.replace("Write good", 6, 3, "good")), fixes);
        assertTrue(await(onFx(() -> this.tabs.applyFix(tab, fixes.getFirst()))));
        assertEquals("one\na good word", onFx(() -> tab.editor().text()));
        assertEquals(TextPos.ofLeading(1, 6), onFx(() -> tab.editor().area().getCaretPosition()));
        onFx(() -> {
            // the area undoes through its skin, which it has only in a window
            tab.editor().area().getModel().undo(null);
            return null;
        });
        assertEquals("one\na bad word", onFx(() -> tab.editor().text()), "one edit");
    }

    @Test
    void afterAnEditTheFixesWaitForTheNextCheckAndOldOnesNoLongerApply() throws Exception {
        final var tab = open(Files.writeString(this.directory.resolve("stale.alpha"), "odd one"));
        eventually("marked", () -> tab.editor().marksProperty().get().size() == 1);
        final var old = onFx(() -> tab.editor().fixesAtCaret()).getFirst();
        type(tab, "x ");
        assertFalse(await(onFx(() -> this.tabs.applyFix(tab, old))), "the text was edited since the check");
        assertEquals("x odd one", onFx(() -> tab.editor().text()));
        onFx(() -> {
            tab.editor().moveTo(0, 3);
            return null;
        });
        final var fixes = await(onFx(() -> this.tabs.fixesAtCaret(tab)));
        assertEquals(List.of(Fix.delete("Remove odd", 2, 3)), fixes, "found by a check of the text as it is");
        assertTrue(await(onFx(() -> this.tabs.applyFix(tab, fixes.getFirst()))));
        assertEquals("x  one", onFx(() -> tab.editor().text()));

        final var plain = open(Files.writeString(this.directory.resolve("plain.txt"), "odd"));
        assertEquals(List.of(), await(onFx(() -> this.tabs.fixesAtCaret(plain))), "no validator");
    }

    @Test
    void aCommandSeesTheCaretAndTheSelectionAndMayFillTheClipboard() throws Exception {
        final var copied = new ArrayList<String>();
        onFx(() -> {
            this.tabs.clipboard(copied::add);
            return null;
        });
        final var tab = open(Files.writeString(this.directory.resolve("copy.alpha"), "first\nsecond\nthird"));
        onFx(() -> {
            tab.editor().select(2, 1, 4);
            return null;
        });
        assertTrue(await(onFx(() -> this.tabs.run(tab, command(ALPHA, "where")))));
        assertEquals(List.of("3:hir"), copied, "the line of the caret and the selected text");
        assertEquals("first\nsecond\nthird", onFx(() -> tab.editor().text()));
        assertFalse(onFx(() -> tab.editor().isModified()), "copying leaves the document alone");
    }

    @Test
    void aCommandThatFailsShowsWhyAndMovesTheCaretThere() throws Exception {
        final var errors = new ArrayList<String>();
        onFx(() -> {
            this.tabs.errors((header, details) -> errors.add(header + " " + details));
            return null;
        });
        final var tab = open(Files.writeString(this.directory.resolve("refused.alpha"), "calm\nloud!"));
        assertFalse(await(onFx(() -> this.tabs.run(tab, command(ALPHA, "refuse")))));
        assertEquals(List.of(Messages.format("error.command", "Refuse Exclamations", "refused.alpha")
                + " No exclamations"), errors);
        assertEquals(TextPos.ofLeading(1, 4), onFx(() -> tab.editor().area().getCaretPosition()));
        assertEquals("calm\nloud!", onFx(() -> tab.editor().text()), "the text stays as it was");
    }

    @Test
    void nothingIsCopiedWhenTheTextWasEditedMeanwhile() throws Exception {
        final var copied = new ArrayList<String>();
        onFx(() -> {
            this.tabs.clipboard(copied::add);
            return null;
        });
        final var tab = open(Files.writeString(this.directory.resolve("edited.alpha"), "text"));
        final var started = new CountDownLatch(1);
        final var release = new CountDownLatch(1);
        final var slow = new LanguageCommand("slow", "Slow Copy", context -> {
            started.countDown();
            waitFor(release);
            return new CommandResult.Copy(context.text());
        });
        final var running = onFx(() -> this.tabs.run(tab, slow));
        assertTrue(started.await(10, TimeUnit.SECONDS));
        onFx(() -> {
            tab.editor().area().appendText(" more");
            return null;
        });
        release.countDown();
        assertFalse(await(running));
        assertEquals(List.of(), copied);
    }

    private static LanguageCommand command(final TestLanguage language, final String id) {
        return language.commands().stream().filter(command -> command.id().equals(id)).findFirst().orElseThrow();
    }

    @Test
    void savingInAnotherCharsetLetsTheLanguageNameIt() throws Exception {
        final var file = Files.writeString(this.directory.resolve("declared.alpha"), "CHARSET UTF-8\n\u00e4\n");
        final var tab = open(file);
        assertTrue(await(onFx(() -> this.tabs.saveWithEncoding(tab, StandardCharsets.ISO_8859_1))));
        assertEquals("CHARSET ISO-8859-1\n\u00e4\n", Files.readString(file, StandardCharsets.ISO_8859_1));
        assertEquals(StandardCharsets.ISO_8859_1, onFx(() -> tab.document().encoding().charset()));
    }

    @Test
    void savingInUtf16Or32WritesAByteOrderMark() throws Exception {
        final var file = Files.writeString(this.directory.resolve("wide.txt"), "ä");
        final var tab = open(file);
        assertTrue(await(onFx(() -> this.tabs.saveWithEncoding(tab, StandardCharsets.UTF_16LE))));
        assertEquals(new Encoding(StandardCharsets.UTF_16LE, true), onFx(() -> tab.document().encoding()));
        assertArrayEquals(new byte[] {(byte) 0xFF, (byte) 0xFE, (byte) 0xE4, 0}, Files.readAllBytes(file));
        assertTrue(await(onFx(() -> this.tabs.saveWithEncoding(tab, Charset.forName("UTF-32BE")))));
        assertArrayEquals(new byte[] {0, 0, (byte) 0xFE, (byte) 0xFF, 0, 0, 0, (byte) 0xE4},
                Files.readAllBytes(file));
        assertTrue(await(onFx(() -> this.tabs.saveWithEncoding(tab, StandardCharsets.ISO_8859_1))));
        assertArrayEquals(new byte[] {(byte) 0xE4}, Files.readAllBytes(file));
        assertTrue(await(onFx(() -> this.tabs.saveWithEncoding(tab, StandardCharsets.UTF_8))));
        assertEquals(Encoding.UTF_8, onFx(() -> tab.document().encoding()), "UTF-8 gets none by itself");
    }

    @Test
    void aFolderDeletedInPartClosesTheDocumentsOfTheFilesThatAreGone() throws Exception {
        final var folder = Files.createDirectory(this.directory.resolve("folder"));
        final var gone = open(Files.writeString(folder.resolve("gone.txt"), "g"));
        final var kept = open(Files.writeString(folder.resolve("kept.txt"), "k"));
        Files.delete(folder.resolve("gone.txt"));
        await(onFx(() -> this.tabs.deletedInPart(folder)));
        assertFalse(onFx(() -> this.tabs.tabs().contains(gone)));
        assertTrue(onFx(() -> this.tabs.tabs().contains(kept)));
    }

    @Test
    void aCharsetThatWasNotSavedIsNotDeclared() throws Exception {
        final var file = Files.writeString(this.directory.resolve("declared.alpha"), "CHARSET UTF-8\nä\n");
        final var tab = open(file);
        // the saving is cancelled as soon as it starts, after the charset was declared
        final var saving = Messages.format("task.save", "declared.alpha");
        this.tasks.addListener(() -> this.tasks.running().stream()
                .filter(task -> task.title().equals(saving))
                .forEach(Task::cancel));
        assertFalse(await(onFx(() -> this.tabs.saveWithEncoding(tab, StandardCharsets.ISO_8859_1))));
        eventually("the declaration is taken back", () -> tab.editor().text().startsWith("CHARSET UTF-8\n"));
        assertEquals(StandardCharsets.UTF_8, onFx(() -> tab.document().encoding().charset()));
        assertEquals("CHARSET UTF-8\nä\n", Files.readString(file));
    }

    @Test
    void aCharsetThatWasNotSavedIsNotDeclaredInACleanedUpTextEither() throws Exception {
        Files.writeString(this.directory.resolve(".editorconfig"), "root = true\n[*]\ntrim_trailing_whitespace = true");
        final var file = Files.writeString(this.directory.resolve("declared.alpha"), "CHARSET UTF-8\nä  \n");
        final var tab = open(file);
        final var saving = Messages.format("task.save", "declared.alpha");
        this.tasks.addListener(() -> this.tasks.running().stream()
                .filter(task -> task.title().equals(saving))
                .forEach(Task::cancel));
        assertFalse(await(onFx(() -> this.tabs.saveWithEncoding(tab, StandardCharsets.ISO_8859_1))));
        eventually("the declaration is taken back", () -> tab.editor().text().equals("CHARSET UTF-8\nä\n"));
    }

    @Test
    void theFindBarFindsCountsAndReplaces() throws Exception {
        final var tab = open(Files.writeString(this.directory.resolve("find.alpha"), "one two\nTwo three two\n"));
        final var bar = onFx(() -> {
            this.tabs.find(tab, true);
            final var shown = tab.findBar().orElseThrow();
            shown.query(new Search.Query("two", true, false, false), "2");
            return shown;
        });
        eventually("the first match is counted", () -> bar.status().equals("1 of 2"));
        await(onFx(() -> bar.next(true)));
        assertEquals("2 of 2", onFx(() -> bar.status()));
        assertEquals(TextPos.ofLeading(1, 13), onFx(() -> tab.editor().area().getCaretPosition()));
        await(onFx(() -> bar.replaceOne()));
        assertEquals("one two\nTwo three 2\n", onFx(() -> tab.editor().text()));
        assertEquals("1 of 1", onFx(() -> bar.status()), "the next match is selected");

        onFx(() -> {
            bar.query(new Search.Query("t(\\w+)", false, true, true), "<$1>");
            return null;
        });
        assertTrue(await(onFx(() -> bar.replaceAll())));
        assertEquals("one <wo>\n<wo> <hree> 2\n", onFx(() -> tab.editor().text()));
        assertEquals("3 replaced", onFx(() -> bar.status()));
        onFx(() -> {
            tab.hideFindBar();
            return null;
        });
        assertTrue(onFx(() -> tab.findBar().isEmpty()));
    }

    @Test
    void theFindBarFindsTheMatchesOfATextThatIsReadAgain() throws Exception {
        final var file = Files.writeString(this.directory.resolve("again.txt"), "two\n");
        final var tab = open(file);
        onFx(() -> {
            this.tabs.find(tab, false);
            tab.findBar().orElseThrow().query(new Search.Query("two", true, false, false), "");
            return null;
        });
        eventually("the match is shown", () -> tab.findBar().orElseThrow().status().equals("1 of 1"));
        final var shown = new AtomicBoolean();
        onFx(() -> tab.editor().area().modelProperty().subscribe((_, model) -> Platform.runLater(() ->
                model.addListener(change -> shown.compareAndSet(false, !change.isEdit())))));
        changeOnDisk(file, "one\ntwo\n");
        eventually("the matches of the new text are shown", shown::get);
        await(onFx(() -> tab.findBar().orElseThrow().next(true)));
        assertEquals(TextPos.ofLeading(1, 3), onFx(() -> tab.editor().area().getCaretPosition()));
    }

    @Test
    void theMatchIsSelectedEvenIfTheSearchTakesLongerThanTypingPauses() throws Exception {
        // the expression tries every way to split the line before it fails there
        final var tab = open(Files.writeString(this.directory.resolve("slow.txt"), "x".repeat(23) + "\nneedle\n"));
        final var bar = onFx(() -> {
            this.tabs.find(tab, false);
            final var shown = tab.findBar().orElseThrow();
            shown.query(new Search.Query("(x+x+)+\\1y|needle", true, false, true), "");
            return shown;
        });
        type(tab, "x");
        await(onFx(() -> bar.next(true)));
        assertEquals("1 of 1", onFx(() -> bar.status()));
    }

    @Test
    void aSearchStopsWhenTheUserLooksForSomethingElse() throws Exception {
        // the expression tries every way to split the line before it fails
        final var tab = open(Files.writeString(this.directory.resolve("stop.txt"), "x".repeat(40) + "\nneedle\n"));
        final var bar = onFx(() -> {
            this.tabs.find(tab, false);
            final var shown = tab.findBar().orElseThrow();
            shown.query(new Search.Query("(x+x+)+\\1y", true, false, true), "");
            return shown;
        });
        final var slow = onFx(() -> bar.next(true));
        onFx(() -> {
            bar.query(new Search.Query("needle", true, false, false), "");
            return null;
        });
        await(slow);
        eventually("the match is shown", () -> bar.status().equals("1 of 1"));
    }

    @Test
    void aSearchThatFailsIsShownInTheFindBar() throws Exception {
        // the alternatives in the group need more stack than there is for so long a line
        final var tab = open(Files.writeString(this.directory.resolve("long.alpha"), "ab".repeat(500_000)));
        final var bar = onFx(() -> {
            this.tabs.find(tab, false);
            final var shown = tab.findBar().orElseThrow();
            shown.query(new Search.Query("ab", true, false, false), "");
            return shown;
        });
        eventually("the matches are counted", () -> bar.status().equals("1 of 500000"));
        onFx(() -> {
            bar.query(new Search.Query("(a|b)*c", true, false, true), "");
            return null;
        });
        eventually("the failure is shown", () -> bar.status().equals("Search failed"));
        await(onFx(() -> bar.next(true)));
        assertEquals("Search failed", onFx(() -> bar.status()));
        // the first match is still selected
        await(onFx(() -> bar.replaceOne()));
        assertEquals("Search failed", onFx(() -> bar.status()));
    }

    @Test
    void theLanguagesTheUserChoseAreRestored() throws Exception {
        final var first = Files.writeString(this.directory.resolve("first.alpha"), "KEY");
        final var second = Files.writeString(this.directory.resolve("second.alpha"), "KEY");
        await(onFx(() -> this.tabs.restore(List.of(first, second), Optional.empty(),
                Map.of(first.toAbsolutePath(), "beta", second.toAbsolutePath(), ""))));
        assertEquals(List.of(new LanguageChoice.ByUser(Optional.of(BETA)), new LanguageChoice.ByUser(Optional.empty())),
                onFx(() -> this.tabs.tabs().stream().map(tab -> tab.languageProperty().get()).toList()));
    }

    @Test
    void theIndentationComesFromTheUserTheEditorConfigFilesOrTheLanguage() throws Exception {
        Files.writeString(this.directory.resolve(".editorconfig"), """
                root = true
                [*]
                indent_style = tab
                tab_width = 3
                [*.alpha]
                indent_style = space
                indent_size = 4
                """);
        final var alpha = open(Files.writeString(this.directory.resolve("a.alpha"), "a"));
        assertEquals(new Indent("    ", onFx(() -> alpha.editor().tabSize()), Indent.Source.EDITOR_CONFIG),
                onFx(() -> alpha.indentProperty().get()));
        assertEquals("    ", onFx(() -> alpha.editor().editingRules().indent().unit()));
        assertTrue(onFx(() -> alpha.editor().editingRules().brackets().size() == 2), "the rules of the language stay");
        assertTrue(onFx(() -> this.tabs.indentPrescribed(alpha)));

        final var text = open(Files.writeString(this.directory.resolve("b.txt"), "b"));
        assertEquals(new Indent("\t", 3, Indent.Source.EDITOR_CONFIG), onFx(() -> text.indentProperty().get()));
        assertEquals(3, onFx(() -> text.editor().tabSize()));

        onFx(() -> {
            this.tabs.chooseIndent(text, Optional.of("  "));
            return null;
        });
        assertEquals(new Indent("  ", 3, Indent.Source.USER), onFx(() -> text.indentProperty().get()));
        assertEquals("  ", onFx(() -> text.editor().editingRules().indent().unit()));
        onFx(() -> {
            this.tabs.chooseIndent(text, Optional.empty());
            return null;
        });
        assertEquals(Indent.Source.EDITOR_CONFIG, onFx(() -> text.indentProperty().get().source()));
    }

    @Test
    void aFixedUnitOfTheLanguageStaysWhateverIsPrescribed() throws Exception {
        Files.writeString(this.directory.resolve(".editorconfig"), """
                root = true
                [*]
                indent_style = space
                indent_size = 4
                """);
        final var gamma = open(Files.writeString(this.directory.resolve("a.gamma"), "a\tb"));
        assertEquals("\t", onFx(() -> gamma.editor().editingRules().indent().unit()));
        assertEquals(Indent.Source.LANGUAGE, onFx(() -> gamma.indentProperty().get().source()));
        assertFalse(onFx(() -> this.tabs.indentPrescribed(gamma)));
        onFx(() -> {
            this.tabs.editorSettings(new EditorSettings(Optional.empty(), OptionalInt.empty(), IndentChoice.spaces(2),
                    Optional.empty(), OptionalDouble.empty()));
            this.tabs.chooseIndent(gamma, Optional.of("  "));
            return null;
        });
        assertEquals("\t", onFx(() -> gamma.editor().editingRules().indent().unit()),
                "neither the settings nor the user replace it");
    }

    @Test
    void withoutEditorConfigTheLanguageIndents() throws Exception {
        Files.writeString(this.directory.resolve(".editorconfig"), "root = true\n");
        final var alpha = open(Files.writeString(this.directory.resolve("a.alpha"), "a"));
        assertEquals(new Indent("  ", onFx(() -> alpha.editor().tabSize()), Indent.Source.LANGUAGE),
                onFx(() -> alpha.indentProperty().get()));
        assertFalse(onFx(() -> this.tabs.indentPrescribed(alpha)));
    }

    @Test
    void theSettingsComeAfterTheEditorConfigFilesAndBeforeTheLanguage() throws Exception {
        Files.writeString(this.directory.resolve(".editorconfig"), """
                root = true
                [*.txt]
                indent_style = tab
                tab_width = 3
                """);
        final var alpha = open(Files.writeString(this.directory.resolve("a.alpha"), "a"));
        final var text = open(Files.writeString(this.directory.resolve("b.txt"), "b"));
        final var untitled = onFx(() -> this.tabs.newFile());
        eventually("the new file has no EditorConfig files", () -> untitled.indentProperty().get() != null);
        final var other = LineSeparator.system() == LineSeparator.CR ? LineSeparator.LF : LineSeparator.CR;
        final var settings = new EditorSettings(Optional.of(other), OptionalInt.of(5), IndentChoice.spaces(3),
                Optional.of("Serif"), OptionalDouble.of(21));
        onFx(() -> {
            this.tabs.editorSettings(settings);
            return null;
        });

        assertEquals(new Indent("   ", 5, Indent.Source.SETTINGS), onFx(() -> alpha.indentProperty().get()));
        assertEquals("   ", onFx(() -> alpha.editor().editingRules().indent().unit()));
        assertTrue(onFx(() -> this.tabs.indentPrescribed(alpha)), "formatting takes the indentation of the settings");
        assertEquals(new Indent("\t", 3, Indent.Source.EDITOR_CONFIG), onFx(() -> text.indentProperty().get()),
                "the EditorConfig files come first");
        assertEquals(21.0, onFx(() -> alpha.editor().area().getFont().getSize()));
        assertEquals(Font.font("Serif", 21).getFamily(), onFx(() -> text.editor().area().getFont().getFamily()));
        assertTrue(onFx(() -> alpha.editor().area().getStyle()).contains("-fx-font-size: 21"),
                "a style sheet does not take the place of the font");
        assertEquals(other, onFx(() -> untitled.lineSeparatorProperty().get()),
                "a new file takes the line separator of the settings");
        assertEquals(LineSeparator.LF, onFx(() -> text.lineSeparatorProperty().get()), "a file keeps its own");
        assertEquals(other, onFx(() -> this.tabs.newFile().lineSeparatorProperty().get()));

        onFx(() -> {
            this.tabs.chooseIndent(alpha, Optional.of("\t"));
            this.tabs.editorSettings(EditorSettings.DEFAULTS);
            return null;
        });
        assertEquals(Indent.Source.USER, onFx(() -> alpha.indentProperty().get().source()),
                "the choice for the document comes first");
        onFx(() -> {
            this.tabs.chooseIndent(alpha, Optional.empty());
            return null;
        });
        assertEquals(new Indent("  ", EditorView.defaultTabSize(), Indent.Source.LANGUAGE),
                onFx(() -> alpha.indentProperty().get()), "as the language, again");
        assertEquals(EditorView.defaultFont(), onFx(() -> alpha.editor().area().getFont()));
        assertEquals(LineSeparator.system(), onFx(() -> untitled.lineSeparatorProperty().get()));
    }

    @Test
    void aLineSeparatorTheUserChoseStays() throws Exception {
        final var untitled = onFx(() -> this.tabs.newFile());
        final var other = LineSeparator.system() == LineSeparator.CR ? LineSeparator.LF : LineSeparator.CR;
        onFx(() -> {
            this.tabs.changeLineSeparator(untitled, LineSeparator.system());
            this.tabs.editorSettings(new EditorSettings(Optional.of(other), OptionalInt.empty(),
                    IndentChoice.LANGUAGE, Optional.empty(), OptionalDouble.empty()));
            return null;
        });
        assertEquals(LineSeparator.system(), onFx(() -> untitled.lineSeparatorProperty().get()));
    }

    @Test
    void spacesWithoutANumberTakeTheTabWidthOfTheSettingsInPlaceOfTabs() throws Exception {
        Files.writeString(this.directory.resolve(".editorconfig"), """
                root = true
                [*]
                indent_style = space
                """);
        final var alpha = open(Files.writeString(this.directory.resolve("a.alpha"), "a"));
        onFx(() -> {
            this.tabs.editorSettings(new EditorSettings(Optional.empty(), OptionalInt.of(6), IndentChoice.TABS,
                    Optional.empty(), OptionalDouble.empty()));
            return null;
        });
        assertEquals(new Indent("      ", 6, Indent.Source.EDITOR_CONFIG), onFx(() -> alpha.indentProperty().get()));
    }

    @Test
    void savingCleansUpWhiteSpaceAsOneEdit() throws Exception {
        Files.writeString(this.directory.resolve(".editorconfig"), """
                root = true
                [*]
                trim_trailing_whitespace = true
                insert_final_newline = true
                """);
        final var file = Files.writeString(this.directory.resolve("clean.txt"), "a  \nb\t");
        final var tab = open(file);
        onFx(() -> tab.editor().area().appendText(" c "));
        assertTrue(save(tab));
        assertEquals("a\nb\t c\n", Files.readString(file));
        assertEquals("a\nb\t c\n", onFx(() -> tab.editor().text()));
        assertFalse(onFx(() -> tab.editor().isModified()));
        onFx(() -> {
            tab.editor().area().getModel().undo(null);
            return null;
        });
        assertEquals("a  \nb\t c ", onFx(() -> tab.editor().text()), "the clean-up is one edit");
    }

    @Test
    void savingFormatsOnlyIfTheUserChoseSo() throws Exception {
        final var file = Files.writeString(this.directory.resolve("a.alpha"), "one  \ntwo");
        final var tab = open(file);
        assertTrue(save(tab));
        assertEquals("one  \ntwo", Files.readString(file), "not by default");

        formatOnSave();
        onFx(() -> {
            this.tabs.formatOptions(language -> FormatSettings.defaults().with(TestLanguage.UPPER,
                    language.equals(ALPHA)));
            tab.editor().area().select(TextPos.ofLeading(0, 1), TextPos.ofLeading(1, 2));
            return null;
        });
        assertTrue(save(tab));
        assertEquals("ONE\nTWO", Files.readString(file), "with the options the user chose");
        assertEquals("ONE\nTWO", onFx(() -> tab.editor().text()));
        assertFalse(onFx(() -> tab.editor().isModified()));
        final var selection = onFx(() -> tab.editor().area().getSelection());
        assertEquals(List.of(TextPos.ofLeading(0, 1), TextPos.ofLeading(1, 2)),
                List.of(selection.getAnchor(), selection.getCaret()));
        onFx(() -> {
            tab.editor().area().getModel().undo(null);
            return null;
        });
        assertEquals("one  \ntwo", onFx(() -> tab.editor().text()), "formatting is one edit");
    }

    @Test
    void aTextThatCannotBeFormattedIsSavedAsItIs() throws Exception {
        formatOnSave();
        final var errors = new ArrayList<String>();
        this.tabs.errors((header, _) -> errors.add(header));
        for (final var name : List.of("invalid.alpha", "broken.zeta", "none.txt")) {
            final var file = Files.writeString(this.directory.resolve(name), "a");
            final var tab = open(file);
            type(tab, "boom!!  \n");
            assertTrue(save(tab), name);
            assertEquals("boom!!  \na", Files.readString(file), name);
            assertFalse(onFx(() -> tab.editor().isModified()), name);
        }
        assertEquals(List.of(), errors);
    }

    @Test
    void savingAsFormatsAsTheNewFileSays() throws Exception {
        Files.writeString(this.directory.resolve(".editorconfig"), """
                root = true
                [*.zeta]
                indent_style = space
                indent_size = 3
                """);
        formatOnSave();
        final var file = this.directory.resolve("new.zeta");
        final var saved = onFx(() -> {
            final var tab = this.tabs.newFile();
            tab.editor().area().appendText(">text");
            return this.tabs.saveAs(tab, file);
        });
        assertTrue(await(saved));
        assertEquals("   text", Files.readString(file));
    }

    @Test
    void aChangeOnTheDiskWhileSavingFormatsIsNotOverwritten() throws Exception {
        formatOnSave();
        final var file = Files.writeString(this.directory.resolve("a.alpha"), "a");
        final var tab = open(file);
        type(tab, "mine ");
        final var saved = onFx(() -> {
            this.tabs.formatOptions(_ -> {
                // the change is noticed after saving looked for one and before the file is written
                tab.showChanged(() -> { }, () -> { }, () -> { });
                return FormatSettings.defaults();
            });
            return this.tabs.save(tab);
        });
        assertFalse(await(saved));
        assertEquals("a", Files.readString(file));
        assertTrue(onFx(tab::isChangedShown));
        assertTrue(save(tab), "saving again overwrites it");
        assertEquals("mine a", Files.readString(file));
    }

    private void formatOnSave() throws Exception {
        onFx(() -> {
            this.tabs.editorSettings(new EditorSettings(Optional.empty(), OptionalInt.empty(), IndentChoice.LANGUAGE,
                    Optional.empty(), OptionalDouble.empty(), true, true));
            return null;
        });
    }

    @Test
    void savingChangesNeitherTheFocusNorTheSelection() throws Exception {
        Files.writeString(this.directory.resolve(".editorconfig"), "root = true\n[*]\ntrim_trailing_whitespace = true");
        final var tab = open(Files.writeString(this.directory.resolve("clean.txt"), "one  \ntwo  "));
        final var field = onFx(() -> {
            final var other = new TextField();
            new Scene(new VBox(tab.tab().getContent(), other));
            tab.editor().area().select(TextPos.ofLeading(0, 1), TextPos.ofLeading(1, 5));
            return other;
        });
        // opening the document asked for the focus of its editor first
        onFx(() -> {
            field.requestFocus();
            return null;
        });
        assertEquals(field, onFx(() -> field.getScene().getFocusOwner()));
        assertTrue(save(tab));
        assertEquals("one\ntwo", onFx(() -> tab.editor().text()));
        assertEquals(field, onFx(() -> field.getScene().getFocusOwner()));
        final var selection = onFx(() -> tab.editor().area().getSelection());
        assertEquals(List.of(TextPos.ofLeading(0, 1), TextPos.ofLeading(1, 3)),
                List.of(selection.getAnchor(), selection.getCaret()));
    }

    @Test
    void anErrorOfATextThatWasEditedMeanwhileMovesNoCaret() throws Exception {
        final var tab = open(Files.writeString(this.directory.resolve("a.alpha"), "one\ntwo !!\n"));
        this.tabs.errors((_, _) -> { });
        final var caret = onFx(() -> {
            final var formatted = this.tabs.format(tab, FormatSettings.defaults());
            tab.editor().area().insertText(TextPos.ZERO, "x", StyleAttributeMap.EMPTY);
            tab.editor().moveTo(0, 1);
            return formatted.thenApply(done -> List.of(done, tab.editor().area().getCaretPosition()));
        });
        assertEquals(List.of(false, TextPos.ofLeading(0, 1)), await(caret));
    }

    @Test
    void aNewFileFollowsTheEditorConfigFilesOfTheFolder() throws Exception {
        Files.writeString(this.directory.resolve(".editorconfig"), """
                root = true
                [*]
                charset = latin1
                end_of_line = crlf
                [*.alpha]
                indent_style = tab
                """);
        onFx(() -> {
            this.tabs.editorConfigFolder(() -> Optional.of(this.directory));
            return null;
        });
        final var tab = onFx(() -> this.tabs.newFile());
        eventually("the EditorConfig files are read", () -> !tab.document().editorConfig().isEmpty());
        assertEquals(new Encoding(StandardCharsets.ISO_8859_1, false), onFx(() -> tab.encodingProperty().get()));
        assertEquals(LineSeparator.CRLF, onFx(() -> tab.lineSeparatorProperty().get()));
        assertEquals(Indent.Source.LANGUAGE, onFx(() -> tab.indentProperty().get().source()));

        onFx(() -> {
            this.tabs.chooseLanguage(tab, Optional.of(ALPHA));
            return null;
        });
        eventually("a new extension matches other sections",
                () -> tab.indentProperty().get().source() == Indent.Source.EDITOR_CONFIG);
        assertEquals("\t", onFx(() -> tab.indentProperty().get().unit()));
        assertEquals(new Encoding(StandardCharsets.ISO_8859_1, false), onFx(() -> tab.encodingProperty().get()),
                "the charset of the EditorConfig files comes before the one of the language");
    }

    @Test
    void savingAsFollowsTheEditorConfigFilesOfTheNewFile() throws Exception {
        Files.writeString(this.directory.resolve(".editorconfig"), """
                root = true
                [sub/*]
                indent_style = space
                indent_size = 8
                insert_final_newline = true
                """);
        Files.createDirectories(this.directory.resolve("sub"));
        final var file = this.directory.resolve("sub/new.txt");
        final var tab = onFx(() -> this.tabs.newFile());
        final var saved = onFx(() -> {
            tab.editor().area().appendText("text");
            return this.tabs.saveAs(tab, file);
        });
        assertTrue(await(saved));
        assertEquals("text" + LineSeparator.system().separator(), Files.readString(file),
                "cleaned up as the new file says");
        eventually("the new file decides the indentation",
                () -> tab.indentProperty().get().source() == Indent.Source.EDITOR_CONFIG);
        assertEquals(" ".repeat(8), onFx(() -> tab.indentProperty().get().unit()));
    }

    /// Writes a file as someone else would, a little later than Albedo saw it, and reports the change.
    private void changeOnDisk(final Path file, final String text) throws Exception {
        final var time = Files.getLastModifiedTime(file).toInstant();
        Files.writeString(file, text);
        Files.setLastModifiedTime(file, FileTime.from(time.plusSeconds(2)));
        await(onFx(() -> this.tabs.changedOnDisk(Set.of(file.toAbsolutePath().getParent()))));
    }

    private static void type(final EditorTab tab, final String text) throws Exception {
        onFx(() -> tab.editor().area().insertText(TextPos.ZERO, text, StyleAttributeMap.EMPTY));
    }

    private EditorTab open(final Path file) throws Exception {
        await(onFx(() -> this.tabs.open(List.of(file))));
        final var tab = onFx(() -> this.tabs.selectedProperty().get());
        assertTrue(onFx(() -> tab.document().isFile(file)));
        return tab;
    }

    private boolean save(final EditorTab tab) throws Exception {
        return await(onFx(() -> this.tabs.save(tab)));
    }
}
