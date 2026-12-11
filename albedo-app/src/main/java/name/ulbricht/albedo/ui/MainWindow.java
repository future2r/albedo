package name.ulbricht.albedo.ui;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.Executor;
import java.util.function.Consumer;

import javafx.application.Platform;
import javafx.beans.binding.Bindings;
import javafx.beans.property.SimpleObjectProperty;
import javafx.geometry.Rectangle2D;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.Menu;
import javafx.scene.control.MenuBar;
import javafx.scene.control.MenuItem;
import javafx.scene.control.RadioMenuItem;
import javafx.scene.control.SeparatorMenuItem;
import javafx.scene.control.SplitPane;
import javafx.scene.control.ToggleGroup;
import javafx.scene.image.ImageView;
import javafx.scene.input.KeyCharacterCombination;
import javafx.scene.input.KeyCombination;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.stage.Screen;
import javafx.stage.Stage;

import name.ulbricht.albedo.Messages;
import name.ulbricht.albedo.core.io.DocumentReader;
import name.ulbricht.albedo.core.language.LanguageChoice;
import name.ulbricht.albedo.core.language.LanguageRegistry;
import name.ulbricht.albedo.core.language.LanguageResolver;
import name.ulbricht.albedo.core.settings.Session;
import name.ulbricht.albedo.core.settings.SettingsStore;
import name.ulbricht.albedo.core.settings.WindowBounds;
import name.ulbricht.albedo.core.task.TaskService;
import name.ulbricht.albedo.core.workspace.DiskWatcher;
import name.ulbricht.albedo.core.workspace.Workspace;
import name.ulbricht.albedo.dialog.ErrorDialog;
import name.ulbricht.albedo.dialog.FileDialogs;
import name.ulbricht.albedo.dialog.FormatOptionsDialog;
import name.ulbricht.albedo.spi.Language;
import name.ulbricht.albedo.status.StatusBar;
import name.ulbricht.albedo.tabs.EditorTab;
import name.ulbricht.albedo.tabs.EditorTabs;
import name.ulbricht.albedo.theme.Theme;
import name.ulbricht.albedo.theme.ThemeManager;
import name.ulbricht.albedo.tree.FileManager;
import name.ulbricht.albedo.tree.TreeActions;
import name.ulbricht.albedo.tree.WorkspaceTree;

import jfx.incubator.scene.control.richtext.CodeArea;

/// The main window: menu bar, the folder on the left, the editors in the middle and the status bar.
///
/// Without a folder the left side offers to open one; the middle shows the most important shortcuts while no
/// document is open. The tree follows the selected document. The folder and the open files are restored on the
/// next start.
public final class MainWindow {

    private static final String THEME = "theme";
    private static final double DEFAULT_WIDTH = 1200;
    private static final double DEFAULT_HEIGHT = 800;
    private static final double SIDE_WIDTH = 0.22;
    private static final double WELCOME_ICON = 96;
    private static final Executor FX = Platform::runLater;

    private final SettingsStore settings;
    private final LanguageRegistry languages;
    // languages the user chose for files in the last session that no plugin brings now; kept for the next session
    private final Map<Path, String> unknownLanguages = new HashMap<>();
    private final TaskService tasks;
    private final FileDialogs dialogs;
    private final ThemeManager themes;
    private final EditorTabs tabs;
    private final WorkspaceTree tree;
    private final BorderPane root = new BorderPane();

    /// Creates the content of the main window.
    ///
    /// @param settings the settings to read and write
    /// @param languages the languages Albedo knows
    /// @param tasks runs slow work in the background
    /// @param watcher watches the folders of the tree and of the open files; pass its changes to
    ///     [#changedOnDisk(Set)]
    public MainWindow(final SettingsStore settings, final LanguageRegistry languages, final TaskService tasks,
            final DiskWatcher watcher) {
        this.settings = settings;
        this.languages = languages;
        this.tasks = tasks;
        this.dialogs = new FileDialogs(settings.lastDirectories());
        this.themes = new ThemeManager(settings.get(THEME, Theme.SYSTEM));
        this.themes.themeProperty().subscribe((_, theme) -> settings.put(THEME, theme));
        this.tabs = new EditorTabs(tasks, DocumentReader.system(), new LanguageResolver(languages), this.dialogs,
                this.themes, watcher);
        this.tree = new WorkspaceTree(tasks, watcher, file -> this.tabs.open(List.of(file)));
        TreeActions.install(this.tree, this.tabs, tasks, this.themes, FileManager.system());
        // the tree shows the selected document, also after it was saved under another name; two tabs may have the
        // same name, so a new selection counts on its own
        this.tabs.selectedProperty().subscribe(_ -> revealSelected());
        this.tabs.selectedProperty().flatMap(EditorTab::pathProperty).subscribe((_, _) -> revealSelected());

        this.root.getStyleClass().add("main-window");
        this.root.setTop(menuBar());
        this.root.setCenter(workArea());
        final var status = new StatusBar(this.tabs, tasks);
        if (!languages.problems().isEmpty()) {
            // a plugin that was not loaded should not go unnoticed; the about dialog says why
            status.notice(Messages.format("status.plugins", languages.problems().size()), this::about);
        }
        this.root.setBottom(status);
    }

    /// Returns the root of the window's scene.
    ///
    /// @return the root node
    public Parent root() {
        return this.root;
    }

    /// Returns the theme manager of the window.
    ///
    /// @return the theme manager
    public ThemeManager themes() {
        return this.themes;
    }

    /// Returns the tree of the opened folder.
    ///
    /// @return the tree
    public WorkspaceTree tree() {
        return this.tree;
    }

    /// Passes changes on the disk to the tree and to the open documents; to be called on the JavaFX thread.
    ///
    /// @param directories the folders whose content changed
    public void changedOnDisk(final Set<Path> directories) {
        this.tree.changedOnDisk(directories);
        this.tabs.changedOnDisk(directories);
    }

    /// Returns the open documents.
    ///
    /// @return the tabs of the documents
    public EditorTabs tabs() {
        return this.tabs;
    }

    /// Shows the window on a stage at the position and size of the last run, and keeps them when the
    /// window is closed.
    ///
    /// @param stage the stage
    public void show(final Stage stage) {
        final var scene = new Scene(this.root, DEFAULT_WIDTH, DEFAULT_HEIGHT);
        this.themes.install(scene);
        stage.setScene(scene);
        // the name of the selected document changes when it is saved under another name
        this.tabs.selectedProperty()
                .flatMap(EditorTab::nameProperty)
                .map(name -> Messages.format("app.title.document", name))
                .orElse(Messages.get("app.title"))
                .subscribe(stage::setTitle);
        stage.setOnCloseRequest(event -> {
            event.consume();
            exit();
        });
        AppIcons.apply(stage);
        this.settings.windowBounds().filter(MainWindow::isOnScreen).ifPresent(bounds -> {
            stage.setX(bounds.x());
            stage.setY(bounds.y());
            stage.setWidth(bounds.width());
            stage.setHeight(bounds.height());
            stage.setMaximized(bounds.maximized());
        });

        // The bounds to restore are the last ones the window had while it was not maximized
        final var normal = new SimpleObjectProperty<WindowBounds>();
        final Runnable remember = () -> {
            if (!stage.isMaximized() && !stage.isIconified() && stage.getWidth() > 0 && stage.getHeight() > 0) {
                normal.set(new WindowBounds(stage.getX(), stage.getY(), stage.getWidth(), stage.getHeight(),
                        false));
            }
        };
        stage.xProperty().subscribe(remember);
        stage.yProperty().subscribe(remember);
        stage.widthProperty().subscribe(remember);
        stage.heightProperty().subscribe(remember);
        stage.setOnHidden(_ -> {
            final var last = normal.get();
            if (last != null) {
                this.settings.windowBounds(new WindowBounds(last.x(), last.y(), last.width(), last.height(),
                        stage.isMaximized()));
            }
        });
        stage.show();
        restore();
    }

    /// Opens the folder and the files of the last session; what no longer exists is left out. A language the user
    /// chose that no plugin brings now is kept for the next session, so it comes back with its plugin.
    void restore() {
        final var session = this.settings.session();
        session.languages().forEach((file, id) -> {
            if (!id.isEmpty() && this.languages.byId(id).isEmpty()) {
                this.unknownLanguages.put(file, id);
            }
        });
        session.folder().ifPresent(folder -> this.tasks.submit(() -> Files.isDirectory(folder))
                .thenAcceptAsync(exists -> {
                    if (exists && this.tree.workspaceProperty().get() == null) {
                        openFolder(folder);
                    }
                }, FX));
        this.tabs.restore(session.files(), session.selected(), session.languages());
    }

    /// Returns what is open, to restore it on the next start: the files of the documents as they are now, so a new
    /// document that was saved while closing counts with its file.
    Session session(final List<EditorTab> open, final EditorTab selectedTab) {
        final var files = open.stream().flatMap(tab -> tab.document().path().stream()).toList();
        final var selected = Optional.ofNullable(selectedTab).flatMap(tab -> tab.document().path());
        final var folder = Optional.ofNullable(this.tree.workspaceProperty().get()).map(Workspace::root);
        // only the languages the user chose; the others are found again from the files
        final var languages = new HashMap<Path, String>();
        for (final var tab : open) {
            if (tab.document().language() instanceof LanguageChoice.ByUser(final var chosen)) {
                tab.document().path().ifPresent(file -> languages.put(file, chosen.map(Language::id).orElse("")));
            } else {
                tab.document().path().filter(this.unknownLanguages::containsKey)
                        .ifPresent(file -> languages.put(file, this.unknownLanguages.get(file)));
            }
        }
        return new Session(folder, files, selected, languages);
    }

    /// Asks for a folder and opens it in the tree.
    private void openFolder() {
        this.dialogs.openFolder(this.root.getScene().getWindow()).ifPresent(this::openFolder);
    }

    private void openFolder(final Path folder) {
        this.tree.open(folder).thenRun(this::revealSelected);
    }

    /// Selects the file of the current document in the tree, or nothing if it has none in the tree.
    private void revealSelected() {
        Optional.ofNullable(this.tabs.selectedProperty().get())
                .flatMap(tab -> tab.document().path())
                .ifPresentOrElse(this.tree::reveal, this.tree::unselect);
    }

    /// Closes the window once every document is closed; the user may keep a document with unsaved changes.
    private void exit() {
        // the documents that are open before they are closed
        final var open = this.tabs.tabs();
        final var selected = this.tabs.selectedProperty().get();
        this.tabs.closeAll().thenAccept(closed -> {
            if (closed) {
                this.settings.session(session(open, selected));
                this.root.getScene().getWindow().hide();
            }
        });
    }

    private static boolean isOnScreen(final WindowBounds bounds) {
        return !Screen.getScreensForRectangle(
                new Rectangle2D(bounds.x(), bounds.y(), bounds.width(), bounds.height())).isEmpty();
    }

    private MenuBar menuBar() {
        final var none = this.tabs.selectedProperty().isNull();
        final var newFile = item("menu.file.new", "Shortcut+N", this.tabs::newFile);
        final var open = item("menu.file.open", "Shortcut+O", this.tabs::open);
        final var openFolder = item("menu.file.openFolder", "Shortcut+Shift+O", this::openFolder);
        final var closeFolder = item("menu.file.closeFolder", null, this.tree::close);
        closeFolder.disableProperty().bind(this.tree.workspaceProperty().isNull());
        final var save = item("menu.file.save", "Shortcut+S", this.tabs::saveSelected);
        save.disableProperty().bind(none);
        final var saveAs = item("menu.file.saveAs", "Shortcut+Shift+S", this.tabs::saveSelectedAs);
        saveAs.disableProperty().bind(none);
        final var close = item("menu.file.close", "Shortcut+W", this.tabs::closeSelected);
        close.disableProperty().bind(none);
        final var exit = item("menu.file.exit", null, this::exit);
        final var file = new Menu(Messages.get("menu.file"), null, newFile, open, openFolder, closeFolder,
                new SeparatorMenuItem(), save,
                saveAs, new SeparatorMenuItem(), close, new SeparatorMenuItem(), exit);

        final var edit = new Menu(Messages.get("menu.edit"), null,
                editItem("menu.edit.undo", area -> area.undo()), editItem("menu.edit.redo", area -> area.redo()),
                new SeparatorMenuItem(),
                editItem("menu.edit.cut", area -> area.cut()), editItem("menu.edit.copy", area -> area.copy()),
                editItem("menu.edit.paste", area -> area.paste()), new SeparatorMenuItem(),
                editItem("menu.edit.selectAll", area -> area.selectAll()), new SeparatorMenuItem(),
                tabItem("menu.edit.find", "Shortcut+F", tab -> this.tabs.find(tab, false)),
                tabItem("menu.edit.replace", "Shortcut+H", tab -> this.tabs.find(tab, true)),
                tabItem("menu.edit.findNext", "F3", tab -> this.tabs.findNext(tab, true)),
                tabItem("menu.edit.findPrevious", "Shift+F3", tab -> this.tabs.findNext(tab, false)),
                tabItem("menu.edit.goToLine", "Shortcut+G", this.tabs::goToLine), new SeparatorMenuItem(),
                commentItem());

        final var themeMenu = new Menu(Messages.get("menu.view.theme"));
        final var group = new ToggleGroup();
        for (final var theme : Theme.values()) {
            final var item = new RadioMenuItem(theme.displayName());
            item.setUserData(theme);
            item.setToggleGroup(group);
            themeMenu.getItems().add(item);
        }
        this.themes.themeProperty().subscribe(theme -> group.getToggles().stream()
                .filter(toggle -> toggle.getUserData() == theme)
                .findFirst()
                .ifPresent(group::selectToggle));
        group.selectedToggleProperty().subscribe(toggle -> {
            if (toggle != null) {
                this.themes.themeProperty().set((Theme) toggle.getUserData());
            }
        });
        final var view = new Menu(Messages.get("menu.view"), null, themeMenu);

        final var code = codeMenu();

        final var plugins = new MenuItem(Messages.get("menu.help.plugins"));
        plugins.setDisable(this.languages.pluginFolder().isEmpty());
        plugins.setOnAction(_ -> this.languages.pluginFolder().ifPresent(this::showPlugins));
        final var about = new MenuItem(Messages.get("menu.help.about"));
        about.setOnAction(_ -> about());
        final var help = new Menu(Messages.get("menu.help"), null, plugins, new SeparatorMenuItem(), about);

        return new MenuBar(file, edit, code, view, help);
    }

    private void about() {
        AboutDialog.show(this.root.getScene().getWindow(), this.themes, this.languages);
    }

    /// Shows the plugin folder in the file manager, created first if it does not exist yet.
    private void showPlugins(final Path folder) {
        this.tasks.submit(() -> {
            Files.createDirectories(folder);
            FileManager.system().open(folder);
            return null;
        }).exceptionallyAsync(error -> {
            final var cause = error.getCause() == null ? error : error.getCause();
            ErrorDialog.show(this.root.getScene().getWindow(), this.themes,
                    Messages.format("error.show", folder.getFileName()), String.valueOf(cause.getLocalizedMessage()));
            return null;
        }, FX);
    }

    /// The Code menu: formatting and the commands of the language of the selected document, which are found anew
    /// whenever the menu opens.
    private Menu codeMenu() {
        final var format = item("menu.code.format", "Shortcut+Shift+F", this::formatSelected);
        final var options = item("menu.code.formatOptions", null, this::formatOptions);
        // bound to the language of the selected document, so the shortcut works whether the menu was opened or not
        final var formatter = this.tabs.selectedProperty().flatMap(EditorTab::languageProperty)
                .map(choice -> choice.language().flatMap(Language::formatter));
        format.disableProperty().bind(formatter.map(Optional::isEmpty).orElse(true));
        options.disableProperty().bind(formatter
                .map(known -> known.map(found -> found.options().isEmpty()).orElse(true)).orElse(true));
        final var code = new Menu(Messages.get("menu.code"), null, format, options);
        code.setOnShowing(_ -> {
            final var language = selectedLanguage();
            code.getItems().setAll(format, options);
            final var commands = language.map(Language::commands).orElse(List.of());
            if (!commands.isEmpty()) {
                code.getItems().add(new SeparatorMenuItem());
            }
            for (final var command : commands) {
                final var item = new MenuItem(command.displayName());
                item.setMnemonicParsing(false);
                item.setOnAction(_ -> Optional.ofNullable(this.tabs.selectedProperty().get())
                        .ifPresent(tab -> this.tabs.run(tab, command)));
                code.getItems().add(item);
            }
        });
        return code;
    }

    private Optional<Language> selectedLanguage() {
        return Optional.ofNullable(this.tabs.selectedProperty().get())
                .flatMap(tab -> tab.document().language().language());
    }

    /// Formats the selected document with the options the user chose for its language.
    private void formatSelected() {
        final var tab = this.tabs.selectedProperty().get();
        final var language = selectedLanguage();
        final var formatter = language.flatMap(Language::formatter);
        if (tab != null && formatter.isPresent()) {
            this.tabs.format(tab, this.settings.formatSettings(language.get().id(), formatter.get().options()));
        }
    }

    /// Asks for the options of the formatter of the language of the selected document and stores them.
    private void formatOptions() {
        final var language = selectedLanguage();
        final var formatter = language.flatMap(Language::formatter);
        if (formatter.isEmpty()) {
            return;
        }
        final var id = language.get().id();
        final var options = formatter.get().options();
        FormatOptionsDialog.choose(this.root.getScene().getWindow(), this.themes, language.get().displayName(),
                options, this.settings.formatSettings(id, options))
                .ifPresent(chosen -> this.settings.formatSettings(id, options, chosen));
    }

    private static MenuItem item(final String key, final String shortcut, final Runnable action) {
        final var item = new MenuItem(Messages.get(key));
        if (shortcut != null) {
            item.setAccelerator(KeyCombination.keyCombination(shortcut));
        }
        item.setOnAction(_ -> action.run());
        return item;
    }

    /// An item that acts on the selected document, disabled while there is none.
    private MenuItem tabItem(final String key, final String shortcut, final Consumer<EditorTab> action) {
        final var item = item(key, shortcut, () -> Optional.ofNullable(this.tabs.selectedProperty().get())
                .ifPresent(action));
        item.disableProperty().bind(this.tabs.selectedProperty().isNull());
        return item;
    }

    /// Toggle Comment; its shortcut is the character `/`, which needs Shift on many keyboards.
    private MenuItem commentItem() {
        final var item = tabItem("menu.edit.toggleComment", null, tab -> tab.editor().toggleComment());
        item.setAccelerator(new KeyCharacterCombination("/", KeyCombination.SHORTCUT_DOWN, KeyCombination.SHIFT_ANY));
        return item;
    }

    /// An item of the Edit menu; its shortcut is handled by the editor itself, so the item has none.
    private MenuItem editItem(final String key, final Consumer<CodeArea> action) {
        final var item = new MenuItem(Messages.get(key));
        item.disableProperty().bind(this.tabs.selectedProperty().isNull());
        item.setOnAction(_ -> Optional.ofNullable(this.tabs.selectedProperty().get())
                .ifPresent(tab -> action.accept(tab.editor().area())));
        return item;
    }

    private SplitPane workArea() {
        final var empty = new Label(Messages.get("tree.empty"));
        empty.getStyleClass().add("placeholder");
        final var openFolder = new Button(Messages.get("tree.openFolder"));
        openFolder.setOnAction(_ -> openFolder());
        final var placeholder = new VBox(empty, openFolder);
        placeholder.getStyleClass().add("tree-placeholder");
        final var noFolder = this.tree.workspaceProperty().isNull();
        placeholder.visibleProperty().bind(noFolder);
        final var view = this.tree.view();
        view.visibleProperty().bind(noFolder.not());
        final var side = new StackPane(placeholder, view);
        side.getStyleClass().add("side-panel");

        final var icon = new ImageView(AppIcons.image(128));
        icon.setFitWidth(WELCOME_ICON);
        icon.setFitHeight(WELCOME_ICON);
        icon.setSmooth(true);
        final var title = new Label(Messages.get("app.title"));
        title.getStyleClass().add("welcome-title");
        final var text = new Label(Messages.get("welcome.text"));
        text.getStyleClass().add("welcome-text");
        final var welcome = new VBox(icon, title, text);
        welcome.getStyleClass().add("welcome");
        final var shortcuts = new GridPane();
        shortcuts.getStyleClass().add("welcome-shortcuts");
        shortcuts.addRow(0, new Label(Messages.get("welcome.new")), shortcut("Shortcut+N"));
        shortcuts.addRow(1, new Label(Messages.get("welcome.open")), shortcut("Shortcut+O"));
        shortcuts.addRow(2, new Label(Messages.get("welcome.openFolder")), shortcut("Shortcut+Shift+O"));
        welcome.getChildren().add(shortcuts);
        final var editors = this.tabs.pane();
        final var noTabs = Bindings.isEmpty(editors.getTabs());
        welcome.visibleProperty().bind(noTabs);
        editors.visibleProperty().bind(noTabs.not());
        final var center = new StackPane(welcome, editors);
        center.getStyleClass().add("editor-area");

        final var split = new SplitPane(side, center);
        SplitPane.setResizableWithParent(side, false);
        split.setDividerPositions(SIDE_WIDTH);
        return split;
    }

    private static Label shortcut(final String shortcut) {
        final var label = new Label(KeyCombination.keyCombination(shortcut).getDisplayText());
        label.getStyleClass().add("welcome-shortcut");
        return label;
    }
}
