package name.ulbricht.albedo.ui;

import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import java.util.function.BiConsumer;

import javafx.beans.property.SimpleObjectProperty;
import javafx.geometry.Rectangle2D;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.stage.Screen;
import javafx.stage.Stage;
import javafx.stage.Window;

import name.ulbricht.albedo.Views;
import name.ulbricht.albedo.core.language.LanguageRegistry;
import name.ulbricht.albedo.core.settings.Session;
import name.ulbricht.albedo.core.settings.SettingsStore;
import name.ulbricht.albedo.core.settings.WindowBounds;
import name.ulbricht.albedo.core.task.TaskService;
import name.ulbricht.albedo.core.workspace.DiskWatcher;
import name.ulbricht.albedo.search.SearchViewModel;
import name.ulbricht.albedo.status.StatusBarView;
import name.ulbricht.albedo.tabs.EditorTab;
import name.ulbricht.albedo.tabs.EditorTabs;
import name.ulbricht.albedo.theme.ThemeManager;
import name.ulbricht.albedo.tree.WorkspaceTree;

/// The main window: menu bar, the folder on the left, the editors in the middle and the status bar.
///
/// The layout is `MainView.fxml`, its [MainController] runs the menus, and the [MainViewModel] holds the documents,
/// the folder and the settings. The folder and the open files are restored on the next start.
public final class MainView {

    private static final double DEFAULT_WIDTH = 1200;
    private static final double DEFAULT_HEIGHT = 800;

    private final MainViewModel model;
    private final MainController controller;

    private MainView(final MainViewModel model, final BiConsumer<Window, PluginsDialog.Request> pluginsDialog) {
        this.model = model;
        this.controller = new MainController(model, StatusBarView.load(model.tabs(), model.tasks()), pluginsDialog);
        Views.load(MainView.class, this.controller);
    }

    /// Loads the content of the main window.
    ///
    /// @param settings the settings to read and write
    /// @param languages the languages Albedo knows
    /// @param tasks runs slow work in the background
    /// @param watcher watches the folders of the tree and of the open files; pass its changes to
    ///     [#changedOnDisk(Set)]
    /// @return the view
    public static MainView load(final SettingsStore settings, final LanguageRegistry languages,
            final TaskService tasks, final DiskWatcher watcher) {
        final var model = new MainViewModel(settings, languages, tasks, watcher);
        return new MainView(model, (owner, request) -> PluginsDialog.show(owner, model.themes(), request));
    }

    /// Loads the content of the main window with another dialog "Plugins", for tests.
    ///
    /// @param settings the settings to read and write
    /// @param languages the languages Albedo knows
    /// @param tasks runs slow work in the background
    /// @param watcher watches the folders of the tree and of the open files
    /// @param pluginsDialog shows the dialog "Plugins" over a window
    /// @return the view
    static MainView load(final SettingsStore settings, final LanguageRegistry languages, final TaskService tasks,
            final DiskWatcher watcher, final BiConsumer<Window, PluginsDialog.Request> pluginsDialog) {
        return new MainView(new MainViewModel(settings, languages, tasks, watcher), pluginsDialog);
    }

    /// Returns the root of the window's scene.
    ///
    /// @return the root node
    public Parent root() {
        return this.controller.root();
    }

    /// Returns the theme manager of the window.
    ///
    /// @return the theme manager
    public ThemeManager themes() {
        return this.model.themes();
    }

    /// Returns the tree of the opened folder.
    ///
    /// @return the tree
    public WorkspaceTree tree() {
        return this.model.tree();
    }

    /// Returns the open documents.
    ///
    /// @return the tabs of the documents
    public EditorTabs tabs() {
        return this.model.tabs();
    }

    /// Returns the search in the files of the opened folder.
    ///
    /// @return the view model of the search
    public SearchViewModel search() {
        return this.model.search();
    }

    /// Passes changes on the disk to the tree and to the open documents; to be called on the JavaFX thread.
    ///
    /// @param directories the folders whose content changed
    public void changedOnDisk(final Set<Path> directories) {
        this.model.changedOnDisk(directories);
    }

    /// Shows the window on a stage at the position and size of the last run, and keeps them when the
    /// window is closed.
    ///
    /// @param stage the stage
    public void show(final Stage stage) {
        final var scene = new Scene(root(), DEFAULT_WIDTH, DEFAULT_HEIGHT);
        this.model.themes().install(scene);
        stage.setScene(scene);
        this.model.titleProperty().subscribe(stage::setTitle);
        stage.setOnCloseRequest(event -> {
            event.consume();
            this.controller.exit();
        });
        AppIcons.apply(stage);
        this.model.windowBounds().filter(MainView::isOnScreen).ifPresent(bounds -> {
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
                this.model.windowBounds(new WindowBounds(last.x(), last.y(), last.width(), last.height(),
                        stage.isMaximized()));
            }
        });
        stage.show();
        remember.run();
        restore();
    }

    /// Opens the folder and the files of the last session.
    void restore() {
        this.model.restore();
    }

    /// Returns what is open, to restore it on the next start.
    Session session(final List<EditorTab> open, final EditorTab selected) {
        return this.model.session(open, selected);
    }

    private static boolean isOnScreen(final WindowBounds bounds) {
        return !Screen.getScreensForRectangle(
                new Rectangle2D(bounds.x(), bounds.y(), bounds.width(), bounds.height())).isEmpty();
    }
}
