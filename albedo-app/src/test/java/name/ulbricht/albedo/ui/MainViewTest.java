package name.ulbricht.albedo.ui;

import static name.ulbricht.albedo.FxTesting.await;
import static name.ulbricht.albedo.FxTesting.eventually;
import static name.ulbricht.albedo.FxTesting.onFx;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalDouble;
import java.util.OptionalInt;
import java.util.function.Consumer;

import javafx.event.Event;
import javafx.scene.Node;
import javafx.scene.Scene;
import javafx.scene.control.Label;
import javafx.scene.control.Menu;
import javafx.scene.control.MenuBar;
import javafx.scene.control.TreeItem;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyCombination;
import javafx.scene.input.KeyEvent;
import javafx.scene.layout.BorderPane;

import name.ulbricht.albedo.Messages;

import name.ulbricht.albedo.core.language.LanguageRegistry;
import name.ulbricht.albedo.core.language.PluginProblem;
import name.ulbricht.albedo.core.language.PluginProblem.Kind;
import name.ulbricht.albedo.core.settings.EditorSettings;
import name.ulbricht.albedo.core.settings.IndentChoice;
import name.ulbricht.albedo.core.settings.Session;
import name.ulbricht.albedo.core.settings.SettingsStore;
import name.ulbricht.albedo.core.task.TaskService;
import name.ulbricht.albedo.core.testing.InMemoryPreferences;
import name.ulbricht.albedo.core.testing.TestLanguage;
import name.ulbricht.albedo.core.text.LineSeparator;
import name.ulbricht.albedo.core.workspace.DiskWatcher;
import name.ulbricht.albedo.dialog.SettingsDialog;
import name.ulbricht.albedo.spi.FormatSettings;
import name.ulbricht.albedo.theme.Theme;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

final class MainViewTest {

    private final TaskService tasks = new TaskService();
    private DiskWatcher watcher;
    private MainView window;

    @TempDir
    private Path directory;

    @BeforeEach
    void createWindow() throws Exception {
        this.watcher = new DiskWatcher(_ -> { });
        this.window = onFx(() -> MainView.load(new SettingsStore(InMemoryPreferences.root()),
                new LanguageRegistry(List.of(TestLanguage.of("alpha"))), this.tasks, this.watcher));
    }

    @AfterEach
    void stop() throws Exception {
        this.watcher.close();
        this.tasks.close();
    }

    @Test
    void pluginsThatWereNotLoadedAreNoticedInTheStatusBar() throws Exception {
        final var problems = List.of(new PluginProblem(this.directory.resolve("broken.jar"), Kind.UNREADABLE, "x"));
        final var registry = new LanguageRegistry(List.of(), Optional.of(this.directory), problems);
        final var notice = onFx(() -> MainView.load(new SettingsStore(InMemoryPreferences.root()), registry,
                this.tasks, this.watcher).root().lookup(".status-notice"));
        assertEquals(Messages.format("status.plugins", 1), ((Label) notice).getText());
        assertTrue(onFx(notice::isVisible), "the notice is shown");
        assertFalse(onFx(() -> this.window.root().lookup(".status-notice").isVisible()), "no notice without problems");
    }

    @Test
    void aLanguageNoPluginBringsIsKeptForTheNextSession() throws Exception {
        final var file = Files.writeString(this.directory.resolve("data.gone"), "text").toAbsolutePath();
        final var settings = new SettingsStore(InMemoryPreferences.root());
        settings.session(new Session(Optional.empty(), List.of(file), Optional.of(file), Map.of(file, "gone")));
        final var window = onFx(() -> MainView.load(settings, new LanguageRegistry(List.of(TestLanguage.of("alpha"))),
                this.tasks, this.watcher));
        onFx(() -> {
            window.restore();
            return null;
        });
        eventually("the file is open", () -> window.tabs().tabs().size() == 1);
        final var session = onFx(() -> window.session(window.tabs().tabs(), null));
        assertEquals(Map.of(file, "gone"), session.languages());
    }

    @Test
    void theTreeSelectsTheFileOfTheCurrentDocumentOrNothing() throws Exception {
        final var folder = Files.createDirectory(this.directory.resolve("folder"));
        final var inside = Files.writeString(folder.resolve("notes.txt"), "text");
        await(onFx(() -> this.window.tree().open(folder)));
        await(onFx(() -> this.window.tabs().open(List.of(inside))));
        eventually("the opened file is selected", () -> inside.toAbsolutePath().equals(selected()));

        onFx(() -> this.window.tabs().newFile());
        eventually("a new file is not in the tree", () -> selected() == null);

        onFx(() -> {
            this.window.tabs().pane().getSelectionModel().select(0);
            return null;
        });
        eventually("the file of the first tab again", () -> inside.toAbsolutePath().equals(selected()));

        // saved under the same name in another folder: the name stays, the file changes; the tab shows it with its
        // next change
        final var other = Files.createDirectory(this.directory.resolve("other")).resolve("notes.txt");
        onFx(() -> {
            final var tabs = this.window.tabs();
            final var tab = tabs.selectedProperty().get();
            tab.document().savedAs(other);
            final var current = tab.document().lineSeparator();
            tabs.changeLineSeparator(tab, Arrays.stream(LineSeparator.values())
                    .filter(separator -> separator != current).findFirst().orElseThrow());
            return null;
        });
        eventually("a file outside of the folder is not in the tree", () -> selected() == null);
    }

    @Test
    void formattingIsEnabledByTheLanguageOfTheSelectedDocumentWithoutOpeningTheMenu() throws Exception {
        final var format = onFx(() -> codeMenu().getItems().getFirst());
        assertTrue(onFx(format::isDisable), "no document");
        final var file = Files.writeString(this.directory.resolve("text.alpha"), "text");
        await(onFx(() -> this.window.tabs().open(List.of(file))));
        assertFalse(onFx(format::isDisable), "its language has a formatter");
        onFx(() -> this.window.tabs().newFile());
        assertTrue(onFx(format::isDisable), "plain text has none");
    }

    @Test
    void onlyADocumentWithAFileAndUnsavedChangesCanBeCompared() throws Exception {
        final var compare = onFx(() -> menu("menu.file").getItems().stream()
                .filter(item -> Messages.get("menu.file.compare").equals(item.getText())).findFirst().orElseThrow());
        assertTrue(onFx(compare::isDisable), "no document");
        final var file = Files.writeString(this.directory.resolve("text.alpha"), "text");
        await(onFx(() -> this.window.tabs().open(List.of(file))));
        assertTrue(onFx(compare::isDisable), "no unsaved changes");
        onFx(() -> {
            this.window.tabs().selectedProperty().get().editor().area().appendText(" more");
            return null;
        });
        assertFalse(onFx(compare::isDisable), "unsaved changes");
        onFx(() -> this.window.tabs().newFile().editor().area().appendText("new"));
        assertTrue(onFx(compare::isDisable), "no file");
    }

    @Test
    void theSettingsAreOfferedWithTheirShortcut() throws Exception {
        final var item = onFx(() -> menu("menu.file").getItems().stream()
                .filter(found -> Messages.get("menu.file.settings").equals(found.getText())).findFirst()
                .orElseThrow());
        assertEquals(KeyCombination.keyCombination("Shortcut+Comma"), onFx(item::getAccelerator));
        assertFalse(onFx(item::isDisable), "also without a document");
    }

    @Test
    void appliedSettingsAreUsedAndKept() throws Exception {
        final var store = new SettingsStore(InMemoryPreferences.root());
        final var stored = new EditorSettings(Optional.of(LineSeparator.CR), OptionalInt.of(6), IndentChoice.TABS,
                Optional.empty(), OptionalDouble.of(18));
        store.editorSettings(stored);
        final var model = onFx(() -> new MainViewModel(store, new LanguageRegistry(List.of(TestLanguage.of("alpha"))),
                this.tasks, this.watcher));
        assertEquals(stored, onFx(() -> model.tabs().editorSettings()), "the stored settings are used at once");

        final var pages = onFx(model::formatLanguages);
        assertEquals(List.of("alpha"), pages.stream().map(SettingsDialog.LanguagePage::id).toList());
        assertEquals(List.of(TestLanguage.UPPER, TestLanguage.WIDTH), pages.getFirst().options());
        final var current = onFx(model::settingsValues);
        assertEquals(stored, current.editor());

        final var upper = FormatSettings.defaults().with(TestLanguage.UPPER, true);
        onFx(() -> {
            model.applySettings(new SettingsDialog.Values(EditorSettings.DEFAULTS, Theme.DARK,
                    Map.of("alpha", upper)));
            return null;
        });
        assertEquals(EditorSettings.DEFAULTS, store.editorSettings());
        assertEquals(EditorSettings.DEFAULTS, onFx(() -> model.tabs().editorSettings()));
        assertEquals(Theme.DARK, onFx(() -> model.themes().themeProperty().get()));
        final var kept = store.formatSettings("alpha", List.of(TestLanguage.UPPER, TestLanguage.WIDTH));
        assertEquals(List.of(true, 80), List.of(kept.get(TestLanguage.UPPER), kept.get(TestLanguage.WIDTH)));
    }

    @Test
    void theKeysOfTheLineCommandsChangeTheDocumentOnlyFromItsEditor() throws Exception {
        final var file = Files.writeString(this.directory.resolve("text.alpha"), "a\nb");
        await(onFx(() -> this.window.tabs().open(List.of(file))));
        final var texts = onFx(() -> {
            // the menu bar registers its shortcuts with its scene
            new Scene(this.window.root());
            this.window.root().applyCss();
            final var editor = this.window.tabs().selectedProperty().get().editor();
            final var mac = System.getProperty("os.name").startsWith("Mac");
            final Consumer<Node> deleteLine = node -> Event.fireEvent(node,
                    new KeyEvent(KeyEvent.KEY_PRESSED, "", "", KeyCode.K, true, !mac, false, mac));
            deleteLine.accept(this.window.tree().view());
            final var fromTree = editor.text();
            deleteLine.accept(editor.area());
            return List.of(fromTree, editor.text());
        });
        assertEquals(List.of("a\nb", "b"), texts);
    }

    private Menu codeMenu() {
        return menu("menu.code");
    }

    private Menu menu(final String key) {
        final var bar = (MenuBar) ((BorderPane) this.window.root()).getTop();
        return bar.getMenus().stream().filter(menu -> menu.getText().equals(Messages.get(key)))
                .findFirst().orElseThrow();
    }

    /// Returns the file selected in the tree; called on the JavaFX thread.
    private Path selected() {
        return Optional.ofNullable(this.window.tree().view().getSelectionModel().getSelectedItem())
                .map(TreeItem::getValue)
                .orElse(null);
    }
}
