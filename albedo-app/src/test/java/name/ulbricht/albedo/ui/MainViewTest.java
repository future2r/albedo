package name.ulbricht.albedo.ui;

import static name.ulbricht.albedo.FxTesting.await;
import static name.ulbricht.albedo.FxTesting.eventually;
import static name.ulbricht.albedo.FxTesting.onFx;
import static name.ulbricht.albedo.FxTesting.runOnFx;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.OptionalDouble;
import java.util.OptionalInt;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import javafx.event.Event;
import javafx.scene.Node;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.CheckMenuItem;
import javafx.scene.control.Hyperlink;
import javafx.scene.control.Label;
import javafx.scene.control.ListView;
import javafx.scene.control.Menu;
import javafx.scene.control.MenuBar;
import javafx.scene.control.MenuItem;
import javafx.scene.control.SplitPane;
import javafx.scene.control.TextField;
import javafx.scene.control.ToggleButton;
import javafx.scene.control.TreeItem;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyCodeCombination;
import javafx.scene.input.KeyCombination;
import javafx.scene.input.KeyEvent;
import javafx.scene.input.MouseButton;
import javafx.scene.input.MouseEvent;
import javafx.scene.input.ScrollEvent;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.Pane;
import javafx.scene.layout.Region;
import javafx.scene.shape.SVGPath;

import name.ulbricht.albedo.Messages;
import name.ulbricht.albedo.core.language.LanguageRegistry;
import name.ulbricht.albedo.core.language.Plugin;
import name.ulbricht.albedo.core.language.PluginProblem;
import name.ulbricht.albedo.core.language.PluginProblem.Kind;
import name.ulbricht.albedo.core.settings.EditorSettings;
import name.ulbricht.albedo.core.settings.IndentChoice;
import name.ulbricht.albedo.core.settings.Session;
import name.ulbricht.albedo.core.settings.SettingsStore;
import name.ulbricht.albedo.core.settings.ViewSettings;
import name.ulbricht.albedo.core.task.TaskService;
import name.ulbricht.albedo.core.log.Log;
import name.ulbricht.albedo.core.testing.InMemoryPreferences;
import name.ulbricht.albedo.core.testing.TestLanguage;
import name.ulbricht.albedo.core.text.LineSeparator;
import name.ulbricht.albedo.core.workspace.DiskWatcher;
import name.ulbricht.albedo.dialog.SettingsDialog;
import name.ulbricht.albedo.editor.EditorView;
import name.ulbricht.albedo.quickopen.QuickOpenViewModel;
import name.ulbricht.albedo.spi.FormatSettings;
import name.ulbricht.albedo.spi.Formatter;
import name.ulbricht.albedo.spi.Language;
import name.ulbricht.albedo.spi.LanguageCommand;
import name.ulbricht.albedo.spi.Validator;
import name.ulbricht.albedo.theme.Theme;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.DisabledIfSystemProperty;
import org.junit.jupiter.api.io.TempDir;

import jfx.incubator.scene.control.richtext.CodeArea;
import jfx.incubator.scene.control.richtext.TextPos;
import jfx.incubator.scene.control.richtext.model.StyleAttributeMap;

final class MainViewTest {

    // the shortcut key is Command on macOS and Control elsewhere
    private static final boolean MAC = System.getProperty("os.name").startsWith("Mac");
    // longer than the pause of the zoom between two steps
    private static final long PAUSE = 150;

    // a language that fails at everything it may bring
    private static final Language BROKEN = new Language() {

        @Override
        public String id() {
            return "broken";
        }

        @Override
        public String displayName() {
            return "Broken";
        }

        @Override
        public Set<String> extensions() {
            return Set.of("broken");
        }

        @Override
        public Optional<Validator> validator() {
            throw new IllegalStateException("broken (expected by the test)");
        }

        @Override
        public Optional<Formatter> formatter() {
            throw new IllegalStateException("broken (expected by the test)");
        }

        @Override
        public List<LanguageCommand> commands() {
            throw new IllegalStateException("broken (expected by the test)");
        }
    };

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
        final var broken = this.directory.resolve("broken.jar");
        final var registry = new LanguageRegistry(List.of(new Plugin(Optional.of(broken), List.of(), List.of(),
                new Plugin.Failed(new PluginProblem(broken, Kind.UNREADABLE, "x")))), Optional.of(this.directory));
        final var store = new SettingsStore(InMemoryPreferences.root());
        final var requests = new ArrayList<PluginsDialog.Request>();
        final var window = onFx(() -> MainView.load(store, registry, this.tasks, this.watcher,
                (_, request) -> requests.add(request)));
        final var notice = onFx(() -> window.root().lookup(".status-notice"));
        assertEquals(Messages.format("status.plugins", 1), ((Label) notice).getText());
        assertTrue(onFx(notice::isVisible), "the notice is shown");
        assertFalse(onFx(() -> this.window.root().lookup(".status-notice").isVisible()), "no notice without problems");

        runOnFx(() -> {
            new Scene(window.root());
            notice.getOnMouseClicked().handle(null);
            menu(window, "menu.help").getItems().stream()
                    .filter(item -> Messages.get("menu.help.plugins").equals(item.getText()))
                    .findFirst().orElseThrow().fire();
        });
        assertEquals(List.of(PluginsViewModel.Filter.NOT_LOADED, PluginsViewModel.Filter.ALL),
                requests.stream().map(PluginsDialog.Request::filter).toList(),
                "the notice shows the plugins that were not loaded, the menu all of them");
        final var request = requests.getFirst();
        assertEquals(registry.plugins(), request.plugins());
        assertTrue(request.openFolder().isPresent(), "there is a plugin folder to open");
        request.save().accept(Set.of("broken.jar"));
        assertEquals(Set.of("broken.jar"), store.disabledPlugins(), "the switched-off plugins go into the settings");
    }

    @Test
    void anErrorThatComesToTheLogIsNoticedInTheStatusBar() throws Exception {
        final var notice = (Label) onFx(() -> this.window.root().lookup(".status-notice"));
        assertEquals("", onFx(notice::getText));
        Log.application().error("test", "expected by the test");
        eventually("noticed", () -> Messages.get("status.log").equals(notice.getText()));
        assertTrue(onFx(notice::isVisible));
    }

    @Test
    void aLanguageNoPluginBringsIsKeptForTheNextSession() throws Exception {
        final var file = Files.writeString(this.directory.resolve("data.gone"), "text").toAbsolutePath();
        final var settings = new SettingsStore(InMemoryPreferences.root());
        settings.session(new Session(Optional.empty(), List.of(file), Optional.of(file), Map.of(file, "gone")));
        final var model = onFx(() -> new MainViewModel(settings,
                new LanguageRegistry(List.of(TestLanguage.of("alpha"))), this.tasks, this.watcher));
        runOnFx(() -> model.restore());
        eventually("the file is open", () -> model.tabs().tabs().size() == 1);
        final var session = onFx(() -> model.session(model.tabs().tabs(), null));
        assertEquals(Map.of(file, "gone"), session.languages());

        // also under another name
        final var renamed = file.resolveSibling("other.gone");
        runOnFx(() -> {
            model.tabs().moved(file, renamed);
            model.moved(file, renamed);
        });
        assertEquals(Map.of(renamed, "gone"), onFx(() -> model.session(model.tabs().tabs(), null)).languages());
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

        runOnFx(() -> this.window.tabs().pane().getSelectionModel().select(0));
        eventually("the file of the first tab again", () -> inside.toAbsolutePath().equals(selected()));

        // saved under the same name in another folder: the name stays, the file changes; the tab shows it with its
        // next change
        final var other = Files.createDirectory(this.directory.resolve("other")).resolve("notes.txt");
        runOnFx(() -> {
            final var tabs = this.window.tabs();
            final var tab = tabs.selectedProperty().get();
            tab.document().savedAs(other);
            final var current = tab.document().lineSeparator();
            tabs.changeLineSeparator(tab, Arrays.stream(LineSeparator.values())
                    .filter(separator -> separator != current).findFirst().orElseThrow());
        });
        eventually("a file outside of the folder is not in the tree", () -> selected() == null);
    }

    @Test
    void quickOpenOpensAFileOfTheFolderAtALine() throws Exception {
        final var folder = Files.createDirectory(this.directory.resolve("folder"));
        final var file = Files.writeString(Files.createDirectory(folder.resolve("src")).resolve("main.alpha"),
                "a\nb\nc\nd");
        await(onFx(() -> this.window.tree().open(folder)));
        final var layer = onFx(() -> {
            new Scene(this.window.root());
            // without a skin the split pane has no children to look up
            this.window.root().applyCss();
            item("menu.file", "menu.file.quickOpen").fire();
            return this.window.root().lookup(".quick-open-layer");
        });
        assertTrue(onFx(layer::isVisible), "Go to File shows Quick Open");
        final var field = (TextField) onFx(() -> layer.lookup(".quick-open-field"));
        final var list = onFx(() -> (ListView<?>) layer.lookup(".quick-open-list"));
        runOnFx(() -> field.setText("main:3"));
        eventually("the folder is indexed", () -> !list.getItems().isEmpty()
                && list.getItems().getFirst() instanceof QuickOpenViewModel.FileRow);
        runOnFx(() -> key(field, KeyCode.ENTER));
        assertFalse(onFx(layer::isVisible), "Enter hides Quick Open");
        eventually("the file is open", () -> this.window.tabs().tabs().size() == 1);
        final var tab = onFx(() -> this.window.tabs().selectedProperty().get());
        assertEquals(file.toAbsolutePath(), tab.document().path().orElseThrow().toAbsolutePath());
        // the paragraphs count from 0
        assertEquals(2, onFx(() -> tab.editor().area().getCaretPosition().index()), "the caret is on line 3");
    }

    @Test
    void goToLineShowsQuickOpenWithTheLineOfTheCaret() throws Exception {
        final var file = Files.writeString(this.directory.resolve("main.alpha"), "a\nb\nc\nd");
        await(onFx(() -> this.window.tabs().open(List.of(file))));
        final var layer = onFx(() -> {
            new Scene(this.window.root());
            // without a skin the split pane has no children to look up
            this.window.root().applyCss();
            this.window.tabs().selectedProperty().get().editor().moveTo(2, 0);
            item("menu.file", "menu.file.quickOpen").fire();
            return this.window.root().lookup(".quick-open-layer");
        });
        final var field = (TextField) onFx(() -> layer.lookup(".quick-open-field"));
        runOnFx(() -> {
            // what was looked for before does not stay
            field.setText("main:1");
            key(field, KeyCode.ESCAPE);
            item("menu.edit", "menu.edit.goToLine").fire();
        });
        assertEquals(":3", onFx(field::getText), "a colon and the line of the caret");
        assertTrue(onFx(layer::isVisible));
        runOnFx(() -> key(field, KeyCode.ESCAPE));
        assertFalse(onFx(layer::isVisible), "Escape hides Quick Open");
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
        runOnFx(() -> this.window.tabs().selectedProperty().get().editor().area().appendText(" more"));
        assertFalse(onFx(compare::isDisable), "unsaved changes");
        onFx(() -> this.window.tabs().newFile().editor().area().appendText("new"));
        assertTrue(onFx(compare::isDisable), "no file");
    }

    @Test
    void theFoldersUsedLastAreOfferedInTheFileMenuAndOnTheWelcomePage() throws Exception {
        final var recent = recentFolders();
        assertEquals(List.of(recent.project().toString(), recent.gone().toString(), "",
                Messages.get("menu.file.recent.clear")), onFx(() -> texts(recent.folders())));
        // the welcome page checks which entries still exist as soon as it is shown
        assertEquals(List.of("project", "gone"),
                onFx(() -> links(recent.window()).stream().map(Hyperlink::getText).toList()));
        eventually("the folder that is gone is marked", () -> links(recent.window()).stream()
                .filter(link -> link.getStyleClass().contains("recent-missing")).count() == 1);
        assertTrue(onFx(() -> recent.folders().getItems().get(1).getStyleClass().contains("recent-missing")));

        // a click on an entry that is gone removes it
        runOnFx(() -> recent.folders().getItems().get(1).fire());
        assertEquals(List.of(recent.project()), recent.store().recentFolders().paths());
    }

    @Test
    void theFilesUsedLastAreOfferedInTheFileMenuUntilTheListIsCleared() throws Exception {
        final var recent = recentFolders();
        final var files = onFx(() -> submenu(recent.window(), "menu.file.recentFiles"));
        assertTrue(onFx(files::isDisable), "no file was used yet");
        final var file = Files.writeString(this.directory.resolve("notes.alpha"), "notes");
        await(onFx(() -> recent.window().tabs().open(List.of(file))));
        assertFalse(onFx(files::isDisable), "a file was opened");
        assertEquals(Messages.format("recent.file", "notes.alpha", this.directory),
                onFx(() -> files.getItems().getFirst().getText()));
        assertEquals(List.of(file), recent.store().recentFiles().paths(), "kept in the settings");
        runOnFx(() -> files.getItems().getLast().fire());
        assertTrue(onFx(files::isDisable), "the list was cleared");
        assertEquals(List.of(), recent.store().recentFiles().paths());
    }

    @Test
    void theFileMenuMarksAFolderDeletedMeanwhile() throws Exception {
        final var recent = recentFolders();
        eventually("the folder that was gone at the start is marked",
                () -> recent.folders().getItems().get(1).getStyleClass().contains("recent-missing"));
        Files.delete(recent.project());
        // the File menu checks before a submenu opens, because an open submenu keeps showing its old items
        runOnFx(() -> menu(recent.window(), "menu.file").getOnShowing().handle(new Event(Menu.ON_SHOWING)));
        eventually("the folder deleted meanwhile is marked",
                () -> recent.folders().getItems().getFirst().getStyleClass().contains("recent-missing"));
    }

    /// Opens a window whose settings know two folders used last, of which one is gone.
    private RecentFolders recentFolders() throws Exception {
        final var store = new SettingsStore(InMemoryPreferences.root());
        final var project = Files.createDirectory(this.directory.resolve("project"));
        final var gone = this.directory.resolve("gone");
        store.recentFolders().add(gone);
        store.recentFolders().add(project);
        final var window = onFx(() -> MainView.load(store, new LanguageRegistry(List.of(TestLanguage.of("alpha"))),
                this.tasks, this.watcher));
        return new RecentFolders(store, project, gone, window,
                onFx(() -> submenu(window, "menu.file.recentFolders")));
    }

    private record RecentFolders(SettingsStore store, Path project, Path gone, MainView window, Menu folders) {
    }

    @Test
    void aRecentFolderThatIsGoneIsMarkedInsteadOfOpened() throws Exception {
        final var store = new SettingsStore(InMemoryPreferences.root());
        final var project = Files.createDirectory(this.directory.resolve("project"));
        final var gone = this.directory.resolve("gone");
        store.recentFolders().add(gone);
        store.recentFolders().add(project);
        final var model = onFx(() -> new MainViewModel(store, new LanguageRegistry(List.of(TestLanguage.of("alpha"))),
                this.tasks, this.watcher));
        final var folders = model.recent().folders();
        // not checked yet: the entry is not marked, but it is gone
        final var entry = onFx(() -> folders.entries().getLast());
        assertFalse(entry.missing());
        assertFalse(await(onFx(() -> model.openRecent(folders, entry))));
        assertEquals(List.of(new RecentList.Entry(project, false), new RecentList.Entry(gone, true)),
                onFx(() -> List.copyOf(folders.entries())), "marked, and its place is kept");
        assertTrue(onFx(() -> model.tree().workspaceProperty().get() == null), "no folder was opened");

        assertTrue(await(onFx(() -> model.openRecent(folders, folders.entries().getFirst()))));
        assertEquals(project, onFx(() -> model.tree().workspaceProperty().get().root()));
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
    void theStoredSettingsAreUsedAtOnce() throws Exception {
        final var store = new SettingsStore(InMemoryPreferences.root());
        final var stored = new EditorSettings(Optional.of(LineSeparator.CR), OptionalInt.of(6), IndentChoice.TABS,
                Optional.empty(), OptionalDouble.of(18));
        store.editorSettings(stored);
        final var model = onFx(() -> new MainViewModel(store, new LanguageRegistry(List.of(TestLanguage.of("alpha"))),
                this.tasks, this.watcher));
        assertEquals(stored, onFx(() -> model.tabs().editorSettings()));
        assertEquals(stored, onFx(model::settingsValues).editor());
        final var pages = onFx(model::formatLanguages);
        assertEquals(List.of("alpha"), pages.stream().map(SettingsDialog.LanguagePage::id).toList());
        assertEquals(List.of(TestLanguage.UPPER, TestLanguage.WIDTH), pages.getFirst().options());
    }

    @Test
    void appliedSettingsAreUsedAndKept() throws Exception {
        final var store = new SettingsStore(InMemoryPreferences.root());
        store.editorSettings(new EditorSettings(Optional.of(LineSeparator.CR), OptionalInt.of(6), IndentChoice.TABS,
                Optional.empty(), OptionalDouble.of(18)));
        final var model = onFx(() -> new MainViewModel(store, new LanguageRegistry(List.of(TestLanguage.of("alpha"))),
                this.tasks, this.watcher));
        final var upper = FormatSettings.defaults().with(TestLanguage.UPPER, true);
        runOnFx(() -> {
            model.applySettings(new SettingsDialog.Values(EditorSettings.DEFAULTS, Theme.DARK, true, false,
                    Map.of("alpha", upper)));
        });
        assertEquals(EditorSettings.DEFAULTS, store.editorSettings());
        assertEquals(EditorSettings.DEFAULTS, onFx(() -> model.tabs().editorSettings()));
        assertEquals(Theme.DARK, onFx(() -> model.themes().themeProperty().get()));
        assertEquals(List.of(true, false), onFx(() -> List.of(model.viewProperty().get().wrap(),
                model.settingsValues().whitespace())), "the switches of the View menu follow the dialog");
        final var kept = store.formatSettings("alpha", List.of(TestLanguage.UPPER, TestLanguage.WIDTH));
        assertEquals(List.of(true, 80), List.of(kept.get(TestLanguage.UPPER), kept.get(TestLanguage.WIDTH)));
    }

    @Test
    // the headless platform of JavaFX cannot map a character to a key, which a shortcut such as Ctrl++ needs
    @DisabledIfSystemProperty(named = "glass.platform", matches = "Headless", disabledReason = "no key for a character")
    void theKeysOfTheLineCommandsChangeTheDocumentOnlyFromItsEditor() throws Exception {
        final var file = Files.writeString(this.directory.resolve("text.alpha"), "a\nb");
        await(onFx(() -> this.window.tabs().open(List.of(file))));
        final var texts = onFx(() -> {
            // the menu bar registers its shortcuts with its scene
            new Scene(this.window.root());
            this.window.root().applyCss();
            final var editor = this.window.tabs().selectedProperty().get().editor();
            final Consumer<Node> deleteLine = node -> Event.fireEvent(node,
                    new KeyEvent(KeyEvent.KEY_PRESSED, "", "", KeyCode.K, true, !MAC, false, MAC));
            deleteLine.accept(this.window.tree().view());
            final var fromTree = editor.text();
            deleteLine.accept(editor.area());
            return List.of(fromTree, editor.text());
        });
        assertEquals(List.of("a\nb", "b"), texts);
    }

    @Test
    // the headless platform of JavaFX cannot map a character to a key, which a shortcut such as Ctrl+/ needs
    @DisabledIfSystemProperty(named = "glass.platform", matches = "Headless", disabledReason = "no key for a character")
    void theKeyForCommentsStaysInTheEditorToo() throws Exception {
        final var file = Files.writeString(this.directory.resolve("text.alpha"), "a\nb");
        await(onFx(() -> this.window.tabs().open(List.of(file))));
        final var runs = onFx(() -> {
            final var toggle = menu("menu.edit").getItems().stream()
                    .filter(item -> Messages.get("menu.edit.toggleComment").equals(item.getText())).findFirst()
                    .orElseThrow();
            // the key of "/" depends on the keyboard, so a key that every keyboard has stands for it
            toggle.setAccelerator(new KeyCodeCombination(KeyCode.F12));
            final var count = new AtomicInteger();
            toggle.setOnAction(_ -> count.incrementAndGet());
            // the menu bar registers its shortcuts with its scene
            new Scene(this.window.root());
            this.window.root().applyCss();
            final Consumer<Node> press = node -> Event.fireEvent(node,
                    new KeyEvent(KeyEvent.KEY_PRESSED, "", "", KeyCode.F12, false, false, false, false));
            press.accept(this.window.tree().view());
            final var fromTree = count.get();
            press.accept(this.window.tabs().selectedProperty().get().editor().area());
            return List.of(fromTree, count.get());
        });
        assertEquals(List.of(0, 1), runs);
    }

    @Test
    // the headless platform of JavaFX cannot map a character to a key, which a shortcut such as Ctrl++ needs
    @DisabledIfSystemProperty(named = "glass.platform", matches = "Headless", disabledReason = "no key for a character")
    void theViewMenuFollowsItsKeys() throws Exception {
        final var size = EditorView.defaultFont().getSize();
        final var seen = onFx(() -> {
            new Scene(this.window.root());
            this.window.root().applyCss();
            final var editor = this.window.tabs().newFile().editor();
            final var area = editor.area();
            final var wrapItem = (CheckMenuItem) menu("menu.view").getItems().getFirst();
            final var result = new ArrayList<Object>();
            Event.fireEvent(area, new KeyEvent(KeyEvent.KEY_PRESSED, "", "", KeyCode.Z, false, false, true, false));
            result.add(wrapItem.isSelected());
            result.add(area.isWrapText());
            Event.fireEvent(area, new KeyEvent(KeyEvent.KEY_PRESSED, "", "", KeyCode.ADD, false, !MAC, false, MAC));
            result.add(tenths(area.getFont().getSize()));
            Event.fireEvent(area, new KeyEvent(KeyEvent.KEY_PRESSED, "", "", KeyCode.DIGIT0, false, !MAC, false,
                    MAC));
            result.add(tenths(area.getFont().getSize()));
            return result;
        });
        assertEquals(List.of(true, true, tenths(size * 1.1), tenths(size)), seen);
    }

    @Test
    void theMouseWheelAndATouchpadZoomStepByStep() throws Exception {
        final var size = EditorView.defaultFont().getSize();
        final var area = onFx(() -> {
            new Scene(this.window.root());
            this.window.root().applyCss();
            return this.window.tabs().newFile().editor().area();
        });
        final var zoomed = new ArrayList<Long>();
        // a touchpad: parts of lines are added up to a step, a step is not followed at once by the next, and
        // scrolling on after the gesture does nothing
        zoomed.add(scrolled(area, lines(-0.5, false)));
        zoomed.add(scrolled(area, lines(-0.5, false), lines(-1.5, false), lines(-1.5, true), lines(-1.5, true)));
        // the steps pause for a moment between them
        Thread.sleep(PAUSE);
        // turned the other way, what was turned before does not count
        zoomed.add(scrolled(area, lines(0.5, false)));
        // a notch of a mouse wheel, as many lines as the system says
        zoomed.add(scrolled(area, lines(-2, false)));
        Thread.sleep(PAUSE);
        // a notch where the system scrolls a page at once
        zoomed.add(scrolled(area, new ScrollEvent(ScrollEvent.SCROLL, 0, 0, 0, 0, false, !MAC, false, MAC, false,
                false, 0, -400, 0, -400, 1, 1, ScrollEvent.HorizontalTextScrollUnits.NONE, 0,
                ScrollEvent.VerticalTextScrollUnits.PAGES, -1, 0, null)));
        assertEquals(List.of(tenths(size), tenths(size * 0.9), tenths(size * 0.9), tenths(size * 0.8),
                tenths(size * 0.75)), zoomed);
    }

    /// Fires scroll events at a node and returns the size of its font afterwards, in tenths.
    private static long scrolled(final CodeArea area, final ScrollEvent... events) throws Exception {
        return onFx(() -> {
            for (final var event : events) {
                Event.fireEvent(area, event);
            }
            return tenths(area.getFont().getSize());
        });
    }

    /// Returns an event of the mouse wheel or a touchpad with the shortcut key held, ten pixels a line.
    private static ScrollEvent lines(final double lines, final boolean inertia) {
        return new ScrollEvent(ScrollEvent.SCROLL, 0, 0, 0, 0, false, !MAC, false, MAC, false, inertia, 0, lines * 10,
                0, lines * 10, 1, 10, ScrollEvent.HorizontalTextScrollUnits.NONE, 0,
                ScrollEvent.VerticalTextScrollUnits.LINES, lines, 0, null);
    }

    @Test
    void theBarOnTheLeftHidesAndShowsTheSide() throws Exception {
        final var store = new SettingsStore(InMemoryPreferences.root());
        final var registry = new LanguageRegistry(List.of(TestLanguage.of("alpha")));
        final var window = onFx(() -> MainView.load(store, registry, this.tasks, this.watcher));
        final var folderButton = onFx(() -> activity(window, 0));
        assertEquals(List.of(true, false, true, 2), onFx(() -> side(window)),
                "the folder is shown, the search needs one");

        click(folderButton);
        assertEquals(List.of(false, false, true, 1), onFx(() -> side(window)), "a click on it hides the side");
        assertTrue(store.sideHidden());
        assertEquals(List.of(false, false, true, 1), onFx(() -> side(MainView.load(store, registry, this.tasks,
                this.watcher))), "hidden on the next start");
        click(folderButton);
        assertEquals(List.of(true, false, true, 2), onFx(() -> side(window)), "another click shows it again");
    }

    @Test
    void theBarOnTheLeftShowsTheSearchInPlaceOfTheFolder() throws Exception {
        final var window = this.window;
        final var folderButton = onFx(() -> activity(window, 0));
        final var searchButton = onFx(() -> activity(window, 1));
        final var folder = Files.createDirectory(this.directory.resolve("folder"));
        await(onFx(() -> window.tree().open(folder)));
        click(searchButton);
        assertEquals(List.of(false, true, false, 2), onFx(() -> side(window)), "with a folder the search is shown");
        assertTrue(onFx(() -> window.search().shownProperty().get()));
        click(searchButton);
        assertEquals(List.of(false, false, false, 1), onFx(() -> side(window)));
        click(folderButton);
        assertEquals(List.of(true, false, false, 2), onFx(() -> side(window)), "the folder in place of the search");
        assertFalse(onFx(() -> window.search().shownProperty().get()));
    }

    @Test
    void theStructureIsShownWithoutAFolderAndGivesWayToTheSearch() throws Exception {
        final var store = new SettingsStore(InMemoryPreferences.root());
        final var registry = new LanguageRegistry(List.of(TestLanguage.of("alpha")));
        final var window = onFx(() -> MainView.load(store, registry, this.tasks, this.watcher));
        final var structureButton = onFx(() -> activity(window, 2));
        click(structureButton);
        assertEquals(List.of(false, false, true, 2), onFx(() -> side(window)), "the folder is not shown");
        assertEquals(List.of(true, true), onFx(() -> List.of(structureButton.isSelected(),
                sideNode(window, ".outline-view").isVisible())), "the structure needs no folder");
        assertFalse(onFx(() -> sideNode(window, ".tree-placeholder").isVisible()));

        final var folder = Files.createDirectory(this.directory.resolve("folder"));
        await(onFx(() -> window.tree().open(folder)));
        assertEquals(List.of(false, false, false, 2), onFx(() -> side(window)), "the structure stays");
        assertTrue(onFx(structureButton::isSelected));
        runOnFx(() -> window.search().open());
        assertEquals(List.of(false, true, false, 2), onFx(() -> side(window)), "the search takes its place");
        assertFalse(onFx(structureButton::isSelected));
        click(structureButton);
        click(structureButton);
        assertEquals(List.of(false, false, false, 1), onFx(() -> side(window)), "a second click hides the side");
    }

    @Test
    void theProblemsTakeTheSideFromTheStructureAndGiveItToTheFolder() throws Exception {
        click(onFx(() -> activity(this.window, 2)));
        runOnFx(() -> item("menu.view", "menu.view.problems").fire());
        assertEquals(List.of(false, true), onFx(() -> List.of(activity(this.window, 2).isSelected(),
                activity(this.window, 3).isSelected())));
        assertEquals(List.of(false, true), onFx(() -> List.of(sideNode(this.window, ".outline-view").isVisible(),
                sideNode(this.window, ".problems-view").isVisible())));
        click(onFx(() -> activity(this.window, 0)));
        assertEquals(List.of(true, false), onFx(() -> List.of(activity(this.window, 0).isSelected(),
                sideNode(this.window, ".problems-view").isVisible())));
        click(onFx(() -> activity(this.window, 3)));
        assertEquals(2, onFx(() -> side(this.window)).getLast());
        click(onFx(() -> activity(this.window, 3)));
        assertEquals(1, onFx(() -> side(this.window)).getLast(), "a second click hides the side");
    }

    @Test
    void theEditMenuOffersWhatTheEditorCanDoNow() throws Exception {
        assertEquals(List.of(false, false, false, false, false), editItems(), "no document");
        final var editor = onFx(() -> {
            final var created = this.window.tabs().newFile().editor();
            // without a skin the area selects and undoes nothing
            new Scene(this.window.root());
            this.window.root().applyCss();
            return created;
        });
        assertEquals(List.of(false, false, false, false, true), editItems(), "nothing to undo, nothing selected");
        onFx(() -> editor.area().insertText(TextPos.ZERO, "text", StyleAttributeMap.EMPTY));
        runOnFx(() -> editor.area().selectAll());
        assertEquals(List.of(true, false, true, true, true), editItems());
        runOnFx(() -> item("menu.edit", "menu.edit.undo").fire());
        assertEquals(List.of(false, true), editItems().subList(0, 2), "undone");
        runOnFx(() -> {
            item("menu.edit", "menu.edit.redo").fire();
            editor.area().selectAll();
            editor.area().setEditable(false);
        });
        assertEquals(List.of(false, true, false), editItems().subList(2, 5), "a text that cannot be edited");
        onFx(() -> this.window.tabs().newFile());
        assertEquals(List.of(false, false, false, false, true), editItems(), "another document");
    }

    /// Returns whether undo, redo, cut, copy and paste are enabled in the Edit menu.
    private List<Boolean> editItems() throws Exception {
        return onFx(() -> List.of("undo", "redo", "cut", "copy", "paste").stream()
                .map(name -> !item("menu.edit", "menu.edit." + name).isDisable()).toList());
    }

    @Test
    void aLanguageThatFailsLeavesTheMenusWithoutItsFeatures() throws Exception {
        final var window = onFx(() -> MainView.load(new SettingsStore(InMemoryPreferences.root()),
                new LanguageRegistry(List.of(BROKEN)), this.tasks, this.watcher));
        final var file = Files.writeString(this.directory.resolve("a.broken"), "text");
        await(onFx(() -> window.tabs().open(List.of(file))));
        assertEquals(1, onFx(() -> window.tabs().tabs().size()));
        final var items = onFx(() -> {
            final var code = menu(window, "menu.code");
            code.getOnShowing().handle(new Event(Menu.ON_SHOWING));
            return List.copyOf(code.getItems());
        });
        assertEquals(List.of(true, true, true), items.stream().map(MenuItem::isDisable).toList());
    }

    @Test
    void theViewMenuHidesAndShowsTheSide() throws Exception {
        final var sideBar = (CheckMenuItem) onFx(() -> item("menu.view", "menu.view.side"));
        final var folder = onFx(() -> item("menu.view", "menu.view.folder"));
        assertTrue(onFx(sideBar::isSelected), "shown on the first start");
        runOnFx(() -> {
            // the menu ticks the item itself before it runs it
            sideBar.setSelected(false);
            sideBar.fire();
        });
        assertEquals(List.of(false, false, true, 1), onFx(() -> side(this.window)));
        runOnFx(() -> folder.fire());
        assertEquals(List.of(true, false, true, 2), onFx(() -> side(this.window)), "the folder brings the side back");
        assertTrue(onFx(sideBar::isSelected));
    }

    @Test
    void theViewMenuShowsAndHidesTheLogBelowTheEditors() throws Exception {
        final var log = (CheckMenuItem) onFx(() -> item("menu.view", "menu.view.log"));
        final var editors = onFx(() -> (SplitPane) ((SplitPane) ((BorderPane) this.window.root()).getCenter())
                .getItems().getLast());
        assertFalse(onFx(log::isSelected), "hidden on the start");
        assertEquals(1, onFx(() -> editors.getItems().size()));
        runOnFx(() -> {
            // the menu ticks the item itself before it runs it
            log.setSelected(true);
            log.fire();
        });
        final var view = (Parent) onFx(() -> editors.getItems().getLast());
        assertTrue(view.getStyleClass().contains("log-pane"));
        runOnFx(() -> {
            // the button of the view closes it, which the menu follows
            ((Button) ((Parent) view.getChildrenUnmodifiable().getFirst()).getChildrenUnmodifiable().getLast()).fire();
        });
        assertEquals(1, onFx(() -> editors.getItems().size()));
        assertFalse(onFx(log::isSelected));
    }

    @Test
    void aClickOnTheNoticeShowsTheLog() throws Exception {
        final var notice = (Label) onFx(() -> this.window.root().lookup(".status-notice"));
        Log.application().error("test", "expected by the test");
        eventually("noticed", () -> Messages.get("status.log").equals(notice.getText()));
        runOnFx(() -> {
            notice.fireEvent(new MouseEvent(MouseEvent.MOUSE_CLICKED, 1, 1, 1, 1, MouseButton.PRIMARY, 1, false,
                    false, false, false, true, false, false, true, false, true, null));
        });
        assertTrue(onFx(() -> ((CheckMenuItem) item("menu.view", "menu.view.log")).isSelected()));
        assertEquals("", onFx(notice::getText), "seen");
    }

    @Test
    void openingAFolderShowsItsTreeAlsoOnAHiddenSide() throws Exception {
        final var folder = Files.createDirectory(this.directory.resolve("folder"));
        final var model = onFx(() -> new MainViewModel(new SettingsStore(InMemoryPreferences.root()),
                new LanguageRegistry(List.of(TestLanguage.of("alpha"))), this.tasks, this.watcher));
        final var shown = onFx(() -> {
            model.search().shownProperty().set(true);
            model.sideHiddenProperty().set(true);
            model.openFolder(folder);
            return List.of(model.sideHiddenProperty().get(), model.search().shownProperty().get());
        });
        assertEquals(List.of(false, false), shown, "the side shows the tree");
    }

    private static void click(final ToggleButton button) throws Exception {
        runOnFx(() -> button.fire());
    }

    /// Returns a button of the bar on the left; called on the JavaFX thread.
    private static ToggleButton activity(final MainView window, final int index) {
        return (ToggleButton) ((Parent) window.root().lookup(".activity-bar")).getChildrenUnmodifiable().get(index);
    }

    /// Finds a node on the side, which is not looked up from the root before the split pane has its skin; called on
    /// the JavaFX thread.
    private static Node sideNode(final MainView window, final String selector) {
        final var split = (SplitPane) ((BorderPane) window.root()).getCenter();
        return split.getItems().getFirst().lookup(selector);
    }

    /// Tells whether the buttons of the folder and the search are marked, whether the search is disabled, and how
    /// many items the split pane has: two while the side is shown; called on the JavaFX thread.
    private static List<Object> side(final MainView window) {
        final var split = (SplitPane) ((BorderPane) window.root()).getCenter();
        final var search = activity(window, 1);
        return List.of(activity(window, 0).isSelected(), search.isSelected(), search.isDisabled(),
                split.getItems().size());
    }

    @Test
    void theViewSwitchesAreUsedAndKept() throws Exception {
        final var store = new SettingsStore(InMemoryPreferences.root());
        final var registry = new LanguageRegistry(List.of(TestLanguage.of("alpha")));
        final var model = onFx(() -> new MainViewModel(store, registry, this.tasks, this.watcher));
        final var size = EditorView.defaultFont().getSize();
        final var shown = onFx(() -> {
            final var editor = model.tabs().newFile().editor();
            model.wrap(true);
            model.showWhitespace(true);
            model.zoomIn();
            final var zoomed = tenths(editor.area().getFont().getSize());
            model.zoomOut();
            model.zoomOut();
            final var smaller = tenths(editor.area().getFont().getSize());
            // a document opened later follows the switches too
            final var later = model.tabs().newFile().editor();
            return List.of(editor.area().isWrapText(), editor.whitespaceShown(), zoomed, smaller,
                    later.area().isWrapText(), tenths(later.area().getFont().getSize()));
        });
        assertEquals(List.of(true, true, tenths(size * 1.1), tenths(size * 0.9), true, tenths(size * 0.9)), shown);
        final var kept = new ViewSettings(true, true, 90);
        assertEquals(kept, store.viewSettings());
        assertEquals(kept, onFx(() -> new MainViewModel(store, registry, this.tasks, this.watcher)
                .tabs().viewSettings()), "used again on the next start");

        runOnFx(() -> model.resetZoom());
        assertEquals(ViewSettings.DEFAULT_ZOOM, store.viewSettings().zoom());
    }

    @Test
    void aDocumentDoesNotWrapWhileItIsCompared() throws Exception {
        final var file = Files.writeString(this.directory.resolve("text.alpha"), "text");
        await(onFx(() -> this.window.tabs().open(List.of(file))));
        final var tab = onFx(() -> {
            final var tabs = this.window.tabs();
            tabs.viewSettings(ViewSettings.DEFAULTS.withWrap(true));
            final var selected = tabs.selectedProperty().get();
            selected.editor().area().appendText(" more");
            return selected;
        });
        await(onFx(() -> this.window.tabs().compareWithFile(tab)));
        assertFalse(onFx(() -> tab.editor().area().isWrapText()), "next to the file");
        runOnFx(() -> tab.comparison().orElseThrow().close());
        assertTrue(onFx(() -> tab.editor().area().isWrapText()), "after the comparison");
    }

    /// Rounds the size of a font to tenths of a point; a font keeps its size as a `float`.
    private static long tenths(final double size) {
        return Math.round(size * 10);
    }

    private Menu codeMenu() {
        return menu("menu.code");
    }

    @Test
    void noTwoItemsOfAMenuHaveTheSameMnemonic() throws Exception {
        final var before = Locale.getDefault();
        try {
            for (final var locale : List.of(Locale.ENGLISH, Locale.GERMAN)) {
                Locale.setDefault(locale);
                final var view = onFx(() -> MainView.load(new SettingsStore(InMemoryPreferences.root()),
                        new LanguageRegistry(List.of()), this.tasks, this.watcher));
                final var bar = onFx(() -> (MenuBar) ((BorderPane) view.root()).getTop());
                assertEquals(List.of(), onFx(() -> sameMnemonics("bar", bar.getMenus())), locale.toString());
            }
        } finally {
            Locale.setDefault(before);
        }
    }

    @Test
    void theItemsUsedMostHaveAnIconOfTheirOwn() throws Exception {
        final var icons = onFx(() -> Stream.of("menu.file", "menu.edit", "menu.code", "menu.view", "menu.help")
                .flatMap(key -> menu(key).getItems().stream()).filter(item -> item.getGraphic() != null)
                .collect(Collectors.toMap(MenuItem::getText, item -> (Region) item.getGraphic())));
        assertEquals(Stream.of("file.new", "file.open", "file.openFolder", "file.save", "file.settings", "edit.undo",
                "edit.redo", "edit.cut", "edit.copy", "edit.paste").map(key -> Messages.get("menu." + key))
                .collect(Collectors.toSet()), icons.keySet());
        final var shapes = onFx(() -> {
            final var root = new Pane(icons.values().toArray(Region[]::new));
            this.window.themes().install(new Scene(root));
            root.applyCss();
            return icons.values().stream().map(icon -> ((SVGPath) icon.getShape()).getContent())
                    .collect(Collectors.toSet());
        });
        assertEquals(icons.size(), shapes.size(), "every icon has a shape that no other one has");
    }

    // the texts of the items of a menu and its submenus whose mnemonic another item of the same menu has, too
    private static List<String> sameMnemonics(final String menu, final List<? extends MenuItem> items) {
        final var found = new ArrayList<String>();
        final var letters = new HashSet<String>();
        for (final var item : items) {
            final var text = String.valueOf(item.getText());
            final var at = text.indexOf('_') + 1;
            if (at > 0 && !letters.add(text.substring(at, at + 1).toLowerCase(Locale.ROOT))) {
                found.add(menu + ": " + text);
            }
            if (item instanceof final Menu submenu) {
                found.addAll(sameMnemonics(text, submenu.getItems()));
            }
        }
        return found;
    }

    private Menu menu(final String key) {
        return menu(this.window, key);
    }

    private static Menu menu(final MainView window, final String key) {
        final var bar = (MenuBar) ((BorderPane) window.root()).getTop();
        return bar.getMenus().stream().filter(menu -> menu.getText().equals(Messages.get(key)))
                .findFirst().orElseThrow();
    }

    /// Returns an item of a menu; called on the JavaFX thread.
    private MenuItem item(final String menu, final String key) {
        return menu(menu).getItems().stream().filter(item -> Messages.get(key).equals(item.getText()))
                .findFirst().orElseThrow();
    }

    /// Presses a key in a node; called on the JavaFX thread.
    private static void key(final Node node, final KeyCode code) {
        Event.fireEvent(node, new KeyEvent(KeyEvent.KEY_PRESSED, "", "", code, false, false, false, false));
    }

    /// Returns a submenu of the File menu; called on the JavaFX thread.
    private static Menu submenu(final MainView window, final String key) {
        return menu(window, "menu.file").getItems().stream()
                .filter(item -> Messages.get(key).equals(item.getText()))
                .map(Menu.class::cast).findFirst().orElseThrow();
    }

    /// Returns the links of the welcome page to the files and folders used last; called on the JavaFX thread.
    private static List<Hyperlink> links(final MainView window) {
        // without a scene the split pane has no skin, which would make its items its children
        final var split = (SplitPane) ((BorderPane) window.root()).getCenter();
        final var editors = (SplitPane) split.getItems().getLast();
        return editors.getItems().getFirst().lookupAll(".welcome-recent-list").stream()
                .flatMap(list -> ((Parent) list).getChildrenUnmodifiable().stream())
                .filter(Hyperlink.class::isInstance).map(Hyperlink.class::cast).toList();
    }

    /// Returns the texts of the items of a menu, an empty one for a separator; called on the JavaFX thread.
    private static List<String> texts(final Menu menu) {
        return menu.getItems().stream().map(item -> Objects.toString(item.getText(), "")).toList();
    }

    /// Returns the file selected in the tree; called on the JavaFX thread.
    private Path selected() {
        return Optional.ofNullable(this.window.tree().view().getSelectionModel().getSelectedItem())
                .map(TreeItem::getValue)
                .orElse(null);
    }
}
