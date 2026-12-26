package name.ulbricht.albedo;

import java.io.IOException;
import java.nio.file.Path;
import java.util.Optional;

import javafx.application.Application;
import javafx.application.Platform;
import javafx.stage.Stage;

import name.ulbricht.albedo.core.language.LanguageRegistry;
import name.ulbricht.albedo.core.log.Log;
import name.ulbricht.albedo.core.settings.SettingsStore;
import name.ulbricht.albedo.core.task.Blocking;
import name.ulbricht.albedo.core.task.TaskService;
import name.ulbricht.albedo.core.workspace.DiskWatcher;
import name.ulbricht.albedo.ui.MainView;

/// The JavaFX application: one main window with the user's settings and the languages of the plugin folder.
public final class AlbedoApp extends Application {

    private final TaskService tasks = new TaskService();
    private DiskWatcher watcher;
    private MainView window;
    private LanguageRegistry languages;

    /// Created by the JavaFX launcher.
    public AlbedoApp() {
    }

    /// Writes exceptions nobody caught to the log and loads the language plugins, on the thread of the launcher,
    /// before the window opens; the plugins the user switched off are left out.
    @Override
    public void init() {
        logUncaught();
        final var disabled = SettingsStore.user().disabledPlugins();
        this.languages = pluginFolder().map(folder -> LanguageRegistry.load(folder, disabled))
                .orElseGet(LanguageRegistry::load);
        Log.application().info(LanguageRegistry.class.getName(), "Languages loaded: "
                + this.languages.languages().size());
    }

    /// Writes the exceptions nobody catches to the log; the handler there is, or the standard error stream, gets them
    /// as before.
    static void logUncaught() {
        final var before = Thread.getDefaultUncaughtExceptionHandler();
        Thread.setDefaultUncaughtExceptionHandler((thread, error) -> {
            Log.application().error(thread.getName(), "Uncaught exception", error);
            if (before != null) {
                before.uncaughtException(thread, error);
            } else {
                error.printStackTrace();
            }
        });
    }

    /// Returns the folder Albedo loads its language plugins from: the system property `albedo.plugins` if it is set,
    /// otherwise the folder `plugins` next to the launcher of the packaged application.
    ///
    /// @return the folder, or empty if Albedo runs neither packaged nor with the property
    static Optional<Path> pluginFolder() {
        return Optional.ofNullable(System.getProperty("albedo.plugins")).map(Path::of)
                .or(() -> Optional.ofNullable(System.getProperty("jpackage.app-path"))
                        .map(launcher -> Path.of(launcher).toAbsolutePath().getParent().resolve("plugins")));
    }

    @Override
    public void start(final Stage stage) throws IOException {
        // file access on this thread fails, so it never blocks the user interface
        Blocking.forbid(Thread.currentThread());
        // changes on the disk arrive on the thread of the watcher
        this.watcher = new DiskWatcher(directories -> Platform.runLater(() -> {
            if (this.window != null) {
                this.window.changedOnDisk(directories);
            }
        }));
        this.window = MainView.load(SettingsStore.user(), this.languages, this.tasks, this.watcher);
        this.window.show(stage);
    }

    /// Stops watching the disk and waits for the work still running in the background, such as a file being
    /// saved.
    ///
    /// @throws IOException if the watcher cannot be stopped
    @Override
    public void stop() throws IOException {
        try {
            if (this.watcher != null) {
                this.watcher.close();
            }
        } finally {
            this.tasks.close();
        }
    }
}
