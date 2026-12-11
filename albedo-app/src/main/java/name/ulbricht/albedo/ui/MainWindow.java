package name.ulbricht.albedo.ui;

import java.util.Optional;
import java.util.function.Consumer;

import javafx.beans.binding.Bindings;
import javafx.beans.property.SimpleObjectProperty;
import javafx.geometry.Rectangle2D;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.scene.control.Label;
import javafx.scene.control.Menu;
import javafx.scene.control.MenuBar;
import javafx.scene.control.MenuItem;
import javafx.scene.control.RadioMenuItem;
import javafx.scene.control.SeparatorMenuItem;
import javafx.scene.control.SplitPane;
import javafx.scene.control.ToggleGroup;
import javafx.scene.image.ImageView;
import javafx.scene.input.KeyCombination;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.stage.Screen;
import javafx.stage.Stage;

import name.ulbricht.albedo.Messages;
import name.ulbricht.albedo.core.io.DocumentReader;
import name.ulbricht.albedo.core.language.LanguageRegistry;
import name.ulbricht.albedo.core.settings.SettingsStore;
import name.ulbricht.albedo.core.settings.WindowBounds;
import name.ulbricht.albedo.core.task.TaskService;
import name.ulbricht.albedo.dialog.FileDialogs;
import name.ulbricht.albedo.status.StatusBar;
import name.ulbricht.albedo.tabs.EditorTab;
import name.ulbricht.albedo.tabs.EditorTabs;
import name.ulbricht.albedo.theme.Theme;
import name.ulbricht.albedo.theme.ThemeManager;

import jfx.incubator.scene.control.richtext.CodeArea;

/// The main window: menu bar, the folder on the left, the editors in the middle and the status bar.
///
/// For now the folder side shows a placeholder; the middle shows the most important shortcuts while no
/// document is open.
public final class MainWindow {

    private static final String THEME = "theme";
    private static final double DEFAULT_WIDTH = 1200;
    private static final double DEFAULT_HEIGHT = 800;
    private static final double SIDE_WIDTH = 0.22;
    private static final double WELCOME_ICON = 96;

    private final SettingsStore settings;
    private final LanguageRegistry languages;
    private final ThemeManager themes;
    private final EditorTabs tabs;
    private final BorderPane root = new BorderPane();

    /// Creates the content of the main window.
    ///
    /// @param settings the settings to read and write
    /// @param languages the languages Albedo knows
    /// @param tasks runs slow work in the background
    public MainWindow(final SettingsStore settings, final LanguageRegistry languages, final TaskService tasks) {
        this.settings = settings;
        this.languages = languages;
        this.themes = new ThemeManager(settings.get(THEME, Theme.SYSTEM));
        this.themes.themeProperty().subscribe((_, theme) -> settings.put(THEME, theme));
        this.tabs = new EditorTabs(tasks, DocumentReader.system(), new FileDialogs(settings.lastDirectories()),
                this.themes);

        this.root.getStyleClass().add("main-window");
        this.root.setTop(menuBar());
        this.root.setCenter(workArea());
        this.root.setBottom(new StatusBar(this.tabs));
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
    }

    /// Closes the window once every document is closed; the user may keep a document with unsaved changes.
    private void exit() {
        this.tabs.closeAll().thenAccept(closed -> {
            if (closed) {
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
        final var save = item("menu.file.save", "Shortcut+S", this.tabs::saveSelected);
        save.disableProperty().bind(none);
        final var saveAs = item("menu.file.saveAs", "Shortcut+Shift+S", this.tabs::saveSelectedAs);
        saveAs.disableProperty().bind(none);
        final var close = item("menu.file.close", "Shortcut+W", this.tabs::closeSelected);
        close.disableProperty().bind(none);
        final var exit = item("menu.file.exit", null, this::exit);
        final var file = new Menu(Messages.get("menu.file"), null, newFile, open, new SeparatorMenuItem(), save,
                saveAs, new SeparatorMenuItem(), close, new SeparatorMenuItem(), exit);

        final var edit = new Menu(Messages.get("menu.edit"), null,
                editItem("menu.edit.undo", area -> area.undo()), editItem("menu.edit.redo", area -> area.redo()),
                new SeparatorMenuItem(),
                editItem("menu.edit.cut", area -> area.cut()), editItem("menu.edit.copy", area -> area.copy()),
                editItem("menu.edit.paste", area -> area.paste()), new SeparatorMenuItem(),
                editItem("menu.edit.selectAll", area -> area.selectAll()));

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

        final var about = new MenuItem(Messages.get("menu.help.about"));
        about.setOnAction(_ -> AboutDialog.show(this.root.getScene().getWindow(), this.themes, this.languages));
        final var help = new Menu(Messages.get("menu.help"), null, about);

        return new MenuBar(file, edit, view, help);
    }

    private static MenuItem item(final String key, final String shortcut, final Runnable action) {
        final var item = new MenuItem(Messages.get(key));
        if (shortcut != null) {
            item.setAccelerator(KeyCombination.keyCombination(shortcut));
        }
        item.setOnAction(_ -> action.run());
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
        final var placeholder = new Label(Messages.get("tree.empty"));
        placeholder.getStyleClass().add("placeholder");
        final var side = new StackPane(placeholder);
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
        welcome.getChildren().add(shortcuts);
        final var editors = this.tabs.pane();
        final var empty = Bindings.isEmpty(editors.getTabs());
        welcome.visibleProperty().bind(empty);
        editors.visibleProperty().bind(empty.not());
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
