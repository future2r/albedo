package name.ulbricht.albedo.problems;

import static name.ulbricht.albedo.FxTesting.await;
import static name.ulbricht.albedo.FxTesting.eventually;
import static name.ulbricht.albedo.FxTesting.onFx;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;

import javafx.scene.control.TreeItem;
import javafx.scene.control.TreeView;

import name.ulbricht.albedo.core.io.DocumentReader;
import name.ulbricht.albedo.core.language.LanguageRegistry;
import name.ulbricht.albedo.core.language.LanguageResolver;
import name.ulbricht.albedo.core.settings.SettingsStore;
import name.ulbricht.albedo.core.task.TaskService;
import name.ulbricht.albedo.core.testing.InMemoryPreferences;
import name.ulbricht.albedo.core.testing.TestLanguage;
import name.ulbricht.albedo.core.text.LineSeparator;
import name.ulbricht.albedo.core.workspace.DiskWatcher;
import name.ulbricht.albedo.dialog.FileDialogs;
import name.ulbricht.albedo.tabs.EditorTab;
import name.ulbricht.albedo.tabs.EditorTabs;
import name.ulbricht.albedo.theme.Theme;
import name.ulbricht.albedo.theme.ThemeManager;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import jfx.incubator.scene.control.richtext.TextPos;
import jfx.incubator.scene.control.richtext.model.StyleAttributeMap;

final class ProblemsViewModelTest {

    private final TaskService tasks = new TaskService();
    private Locale locale;
    private DiskWatcher watcher;
    private EditorTabs tabs;
    private ProblemsViewModel model;

    @TempDir
    private Path directory;

    @BeforeEach
    void createModel() throws Exception {
        this.locale = Locale.getDefault();
        Locale.setDefault(Locale.ROOT);
        this.watcher = new DiskWatcher(_ -> { });
        final var resolver = new LanguageResolver(new LanguageRegistry(List.of(TestLanguage.of("alpha"))));
        final var dialogs = new FileDialogs(new SettingsStore(InMemoryPreferences.root()).lastDirectories(),
                this.tasks);
        this.tabs = onFx(() -> new EditorTabs(this.tasks, new DocumentReader(StandardCharsets.UTF_8,
                LineSeparator.LF), resolver, dialogs, new ThemeManager(Theme.LIGHT), this.watcher));
        this.model = onFx(() -> new ProblemsViewModel(this.tabs));
    }

    @AfterEach
    void stop() throws Exception {
        Locale.setDefault(this.locale);
        this.watcher.close();
        this.tasks.close();
    }

    private EditorTab open(final String name, final String text) throws Exception {
        final var file = Files.writeString(this.directory.resolve(name), text);
        await(onFx(() -> this.tabs.open(List.of(file))));
        return onFx(() -> this.tabs.selectedProperty().get());
    }

    // the documents with the lines and messages of their problems
    private List<String> listed() {
        return this.model.filesProperty().get().stream().map(file -> file.name() + file.marks().stream()
                .map(mark -> " " + (mark.line() + 1) + ":" + mark.message()).toList()).toList();
    }

    private void awaitListed(final String... expected) throws Exception {
        eventually(String.join(", ", expected), () -> listed().equals(List.of(expected)));
    }

    @Test
    void theProblemsOfEveryOpenDocumentAreListedByDocument() throws Exception {
        assertEquals("No document is open", onFx(() -> this.model.placeholderProperty().get()));
        final var first = open("one.alpha", "fine\nbad\nodd\n");
        open("fine.alpha", "fine\n");
        open("two.alpha", "a bad word\n");
        awaitListed("one.alpha[ 2:Word bad,  3:Word odd]", "two.alpha[ 1:Word bad]");
        assertEquals("2 errors, 1 warning", onFx(() -> this.model.summaryProperty().get()));
        assertEquals("", onFx(() -> this.model.placeholderProperty().get()));
        assertEquals(this.directory.getFileName().toString(),
                onFx(() -> this.model.filesProperty().get().getFirst().folder()));

        await(onFx(() -> this.tabs.close(first)));
        awaitListed("two.alpha[ 1:Word bad]");
        await(onFx(this.tabs::closeAll));
        awaitListed();
        assertEquals("", onFx(() -> this.model.summaryProperty().get()));
        open("fine.alpha", "fine\n");
        eventually("nothing found", () -> this.model.placeholderProperty().get()
                .equals("No problems in the open documents"));
    }

    @Test
    void theListFollowsAnEditAndGoesToAProblemOfAnotherDocument() throws Exception {
        final var first = open("one.alpha", "a bad word\n");
        open("two.alpha", "fine\n");
        awaitListed("one.alpha[ 1:Word bad]");
        onFx(() -> first.editor().area().insertText(TextPos.ZERO, "new\n", StyleAttributeMap.EMPTY));
        awaitListed("one.alpha[ 2:Word bad]");
        onFx(() -> {
            final var file = this.model.filesProperty().get().getFirst();
            this.model.go(file, file.marks().getFirst());
            return null;
        });
        assertSame(first, onFx(() -> this.tabs.selectedProperty().get()));
        assertEquals(TextPos.ofLeading(1, 2), onFx(() -> first.editor().area().getCaretPosition()));
    }

    @Test
    void theTreeKeepsWhatIsSelectedAndFoldedWhenAnotherProblemComes() throws Exception {
        final var first = open("one.alpha", "bad\nodd\n");
        open("two.alpha", "bad\n");
        awaitListed("one.alpha[ 1:Word bad,  2:Word odd]", "two.alpha[ 1:Word bad]");
        final var tree = onFx(() -> (TreeView<?>) ProblemsView.load(this.model).node().lookup(".tree-view"));
        onFx(() -> {
            tree.getRoot().getChildren().get(1).setExpanded(false);
            // the second problem of the first document
            tree.getSelectionModel().select(2);
            first.editor().area().appendText("bad\n");
            return null;
        });
        awaitListed("one.alpha[ 1:Word bad,  2:Word odd,  3:Word bad]", "two.alpha[ 1:Word bad]");
        assertEquals("Word odd", onFx(() -> message(tree.getSelectionModel().getSelectedItem())));
        assertFalse(onFx(() -> tree.getRoot().getChildren().get(1).isExpanded()));
        // the document has no problems for a while and is folded still when they come back
        final var second = onFx(() -> this.tabs.tabs().get(1));
        onFx(() -> {
            second.editor().area().replaceText(TextPos.ZERO, TextPos.ofLeading(0, 3), "good");
            return null;
        });
        awaitListed("one.alpha[ 1:Word bad,  2:Word odd,  3:Word bad]");
        onFx(() -> {
            second.editor().area().replaceText(TextPos.ZERO, TextPos.ofLeading(0, 4), "bad");
            return null;
        });
        awaitListed("one.alpha[ 1:Word bad,  2:Word odd,  3:Word bad]", "two.alpha[ 1:Word bad]");
        assertFalse(onFx(() -> tree.getRoot().getChildren().get(1).isExpanded()));
    }

    @Test
    void theSelectionGoesWithItsDocument() throws Exception {
        final var first = open("one.alpha", "bad\n");
        open("two.alpha", "bad\nodd\n");
        awaitListed("one.alpha[ 1:Word bad]", "two.alpha[ 1:Word bad,  2:Word odd]");
        final var tree = onFx(() -> (TreeView<?>) ProblemsView.load(this.model).node().lookup(".tree-view"));
        for (final var row : List.of(1, 0)) {
            onFx(() -> {
                tree.getSelectionModel().select((int) row);
                return null;
            });
            await(onFx(() -> this.tabs.close(this.tabs.tabs().getFirst())));
            eventually("closed", () -> this.model.filesProperty().get().size() == row);
            assertTrue(onFx(() -> tree.getSelectionModel().isEmpty()), "no other row is selected instead");
        }
        assertFalse(onFx(() -> this.tabs.tabs().contains(first)));
        assertEquals(0, onFx(tree::getExpandedItemCount));
    }

    private static String message(final TreeItem<?> item) {
        return item != null && item.getValue() instanceof ProblemsController.MarkRow(_, final var mark)
                ? mark.message() : "";
    }
}
