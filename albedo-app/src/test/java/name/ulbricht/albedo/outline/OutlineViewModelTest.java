package name.ulbricht.albedo.outline;

import static name.ulbricht.albedo.FxTesting.await;
import static name.ulbricht.albedo.FxTesting.eventually;
import static name.ulbricht.albedo.FxTesting.onFx;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import javafx.scene.control.TreeView;

import name.ulbricht.albedo.Messages;
import name.ulbricht.albedo.core.io.DocumentReader;
import name.ulbricht.albedo.core.language.LanguageRegistry;
import name.ulbricht.albedo.core.language.LanguageResolver;
import name.ulbricht.albedo.core.outline.OutlineIndex;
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

final class OutlineViewModelTest {

    private final TaskService tasks = new TaskService();
    private DiskWatcher watcher;
    private EditorTabs tabs;
    private OutlineViewModel model;

    @TempDir
    private Path directory;

    @BeforeEach
    void createModel() throws Exception {
        this.watcher = new DiskWatcher(_ -> { });
        final var resolver = new LanguageResolver(new LanguageRegistry(List.of(TestLanguage.of("alpha"))));
        final var dialogs = new FileDialogs(new SettingsStore(InMemoryPreferences.root()).lastDirectories(),
                this.tasks);
        this.tabs = onFx(() -> new EditorTabs(this.tasks, new DocumentReader(StandardCharsets.UTF_8,
                LineSeparator.LF), resolver, dialogs, new ThemeManager(Theme.LIGHT), this.watcher));
        this.model = onFx(() -> new OutlineViewModel(this.tabs.selectedProperty()));
    }

    @AfterEach
    void stop() throws Exception {
        this.watcher.close();
        this.tasks.close();
    }

    private EditorTab open(final String name, final String text) throws Exception {
        final var file = Files.writeString(this.directory.resolve(name), text);
        await(onFx(() -> this.tabs.open(List.of(file))));
        return onFx(() -> this.tabs.selectedProperty().get());
    }

    private static List<String> names(final List<OutlineIndex.Node> nodes) {
        return nodes.stream().map(node -> node.symbol().name() + names(node.children())).toList();
    }

    @Test
    void withoutADocumentOrAStructureTheViewSaysWhy() throws Exception {
        assertEquals(Messages.get("outline.noDocument"), onFx(() -> this.model.placeholderProperty().getValue()));
        open("plain.txt", "[one]\na=1");
        assertEquals(Messages.get("outline.none"), onFx(() -> this.model.placeholderProperty().getValue()));
        open("empty.alpha", "nothing here");
        eventually("found", () -> this.model.placeholderProperty().getValue()
                .equals(Messages.get("outline.empty")));
    }

    @Test
    void theFilterKeepsThePartsAroundTheNamesThatHoldIt() throws Exception {
        open("parts.alpha", "[one]\nalpha=1\nbeta=2\n[two]\ngamma=3\n");
        eventually("found", () -> this.model.shownProperty().get().size() == 2);
        assertEquals(List.of("one[alpha[], beta[]]", "two[gamma[]]"), onFx(() -> names(this.model.shownProperty()
                .get())));
        assertEquals("", onFx(() -> this.model.placeholderProperty().getValue()));
        onFx(() -> {
            this.model.filterProperty().set("ET");
            return null;
        });
        assertEquals(List.of("one[beta[]]"), onFx(() -> names(this.model.shownProperty().get())));
        onFx(() -> {
            this.model.filterProperty().set("tw");
            return null;
        });
        assertEquals(List.of("two[gamma[]]"), onFx(() -> names(this.model.shownProperty().get())),
                "a part that holds the filter keeps its parts");
    }

    @Test
    void theViewFollowsTheCaretInAStructureThatIsFoundAgainWithoutAChange() throws Exception {
        final var tab = open("same.alpha", "[one]\nalpha=1\n[two]\nbeta=2\n");
        eventually("found", () -> !this.model.shownProperty().get().isEmpty());
        final var tree = onFx(() -> (TreeView<?>) OutlineView.load(this.model).node().lookup(".tree-view"));
        final var before = onFx(() -> tab.outlineProperty().getValue());
        onFx(() -> {
            tab.editor().area().appendText("\n");
            tab.editor().moveTo(1, 0);
            return null;
        });
        eventually("found again", () -> tab.outlineProperty().getValue() != before
                && !tab.outlineProperty().getValue().pending());
        assertEquals("alpha", onFx(() -> selected(tree)));
        onFx(() -> {
            tab.editor().moveTo(3, 0);
            return null;
        });
        assertEquals("beta", onFx(() -> selected(tree)));
    }

    @Test
    void aFilterThatKeepsEveryPartOpensThemOnlyForItself() throws Exception {
        open("one.alpha", "[one]\nalpha=1\n");
        eventually("found", () -> !this.model.shownProperty().get().isEmpty());
        final var opened = onFx(() -> {
            final var tree = (TreeView<?>) OutlineView.load(this.model).node().lookup(".tree-view");
            tree.getRoot().getChildren().getFirst().setExpanded(false);
            final var states = new ArrayList<Boolean>();
            for (final var text : List.of("one", "on", "")) {
                this.model.filterProperty().set(text);
                states.add(tree.getRoot().getChildren().getFirst().isExpanded());
            }
            return states;
        });
        assertEquals(List.of(true, true, false), opened);
    }

    private static String selected(final TreeView<?> tree) {
        final var item = tree.getSelectionModel().getSelectedItem();
        return item == null ? "" : ((OutlineIndex.Node) item.getValue()).symbol().name();
    }

    @Test
    void thePartAtTheCaretIsFollowedAndAPartMovesTheCaret() throws Exception {
        final var tab = open("caret.alpha", "[one]\nalpha=1\nbeta=2\n[two]\ngamma=3\n");
        eventually("found", () -> !this.model.shownProperty().get().isEmpty());
        onFx(() -> {
            tab.editor().moveTo(2, 3);
            return null;
        });
        assertEquals(Optional.of("one › beta"), onFx(() -> this.model.atCaretProperty().get()
                .map(OutlineIndex.Node::path)));
        final var gamma = onFx(() -> this.model.shownProperty().get().get(1).children().getFirst());
        onFx(() -> {
            this.model.go(gamma);
            return null;
        });
        assertEquals(TextPos.ofLeading(4, 0), onFx(() -> tab.editor().area().getCaretPosition()));
        assertEquals(Optional.of("two › gamma"), onFx(() -> this.model.atCaretProperty().get()
                .map(OutlineIndex.Node::path)));
    }

    @Test
    void confirmingTheFilterGoesToTheFirstPartThatHoldsIt() throws Exception {
        open("first.alpha", "[window]\nwidth=1\n[zoom]\nlevel=2\n");
        eventually("found", () -> this.model.shownProperty().get().size() == 2);
        assertEquals(Optional.of("window"), onFx(() -> this.model.first().map(node -> node.symbol().name())),
                "without a filter the first part");
        onFx(() -> {
            this.model.filterProperty().set("dth");
            return null;
        });
        assertEquals(Optional.of("width"), onFx(() -> this.model.first().map(node -> node.symbol().name())),
                "not the part around it");
        onFx(() -> {
            this.model.filterProperty().set("nothing");
            return null;
        });
        assertEquals(Optional.empty(), onFx(() -> this.model.first()));
    }

    @Test
    void eachDocumentKeepsWhichPartsTheUserOpened() throws Exception {
        open("one.alpha", "[same]\na=1\n");
        eventually("found", () -> !this.model.shownProperty().get().isEmpty());
        final var same = onFx(() -> this.model.shownProperty().get().getFirst());
        assertTrue(onFx(() -> this.model.expanded(same)), "the parts at the top are open at first");
        onFx(() -> {
            this.model.expanded(same, false);
            return null;
        });
        assertFalse(onFx(() -> this.model.expanded(same)));
        open("two.alpha", "[same]\nb=2\n");
        eventually("found", () -> names(this.model.shownProperty().get()).equals(List.of("same[b[]]")));
        assertTrue(onFx(() -> this.model.expanded(this.model.shownProperty().get().getFirst())),
                "the same path in another document");
    }

    @Test
    void anErrorIsNoted() throws Exception {
        open("broken.alpha", "[one]\na=1\n[broken\n");
        eventually("found", () -> !this.model.shownProperty().get().isEmpty());
        assertTrue(onFx(() -> this.model.incompleteProperty().getValue()));
        open("fine.alpha", "[one]\na=1\n");
        eventually("found again", () -> !this.model.incompleteProperty().getValue());
        assertFalse(onFx(() -> this.model.incompleteProperty().getValue()));
    }
}
