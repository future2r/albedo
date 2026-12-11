package name.ulbricht.albedo.ui;

import javafx.beans.property.SimpleObjectProperty;
import javafx.geometry.Rectangle2D;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.scene.control.Label;
import javafx.scene.control.Menu;
import javafx.scene.control.MenuBar;
import javafx.scene.control.MenuItem;
import javafx.scene.control.RadioMenuItem;
import javafx.scene.control.SplitPane;
import javafx.scene.control.ToggleGroup;
import javafx.scene.image.ImageView;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.stage.Screen;
import javafx.stage.Stage;

import name.ulbricht.albedo.Messages;
import name.ulbricht.albedo.core.language.LanguageRegistry;
import name.ulbricht.albedo.core.settings.SettingsStore;
import name.ulbricht.albedo.core.settings.WindowBounds;
import name.ulbricht.albedo.theme.Theme;
import name.ulbricht.albedo.theme.ThemeManager;

/// The main window: menu bar, the folder on the left, the editors in the middle and the status bar.
///
/// For now the folder side and the middle show placeholders.
public final class MainWindow {

    private static final String THEME = "theme";
    private static final double DEFAULT_WIDTH = 1200;
    private static final double DEFAULT_HEIGHT = 800;
    private static final double SIDE_WIDTH = 0.22;
    private static final double WELCOME_ICON = 96;

    private final SettingsStore settings;
    private final LanguageRegistry languages;
    private final ThemeManager themes;
    private final BorderPane root = new BorderPane();

    /// Creates the content of the main window.
    ///
    /// @param settings the settings to read and write
    /// @param languages the languages Albedo knows
    public MainWindow(final SettingsStore settings, final LanguageRegistry languages) {
        this.settings = settings;
        this.languages = languages;
        this.themes = new ThemeManager(settings.get(THEME, Theme.SYSTEM));
        this.themes.themeProperty().subscribe((_, theme) -> settings.put(THEME, theme));

        this.root.getStyleClass().add("main-window");
        this.root.setTop(menuBar());
        this.root.setCenter(workArea());
        this.root.setBottom(statusBar());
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

    /// Shows the window on a stage at the position and size of the last run, and keeps them when the
    /// window is closed.
    ///
    /// @param stage the stage
    public void show(final Stage stage) {
        final var scene = new Scene(this.root, DEFAULT_WIDTH, DEFAULT_HEIGHT);
        this.themes.install(scene);
        stage.setScene(scene);
        stage.setTitle(Messages.get("app.title"));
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

    private static boolean isOnScreen(final WindowBounds bounds) {
        return !Screen.getScreensForRectangle(
                new Rectangle2D(bounds.x(), bounds.y(), bounds.width(), bounds.height())).isEmpty();
    }

    private MenuBar menuBar() {
        final var exit = new MenuItem(Messages.get("menu.file.exit"));
        exit.setOnAction(_ -> this.root.getScene().getWindow().hide());
        final var file = new Menu(Messages.get("menu.file"), null, exit);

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

        return new MenuBar(file, view, help);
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
        final var center = new StackPane(welcome);
        center.getStyleClass().add("editor-area");

        final var split = new SplitPane(side, center);
        SplitPane.setResizableWithParent(side, false);
        split.setDividerPositions(SIDE_WIDTH);
        return split;
    }

    private static HBox statusBar() {
        final var bar = new HBox();
        bar.getStyleClass().add("status-bar");
        return bar;
    }
}
