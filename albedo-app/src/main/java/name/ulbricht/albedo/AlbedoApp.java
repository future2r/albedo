package name.ulbricht.albedo;

import java.io.IOException;

import javafx.application.Application;
import javafx.application.Platform;
import javafx.stage.Stage;

import name.ulbricht.albedo.core.language.LanguageRegistry;
import name.ulbricht.albedo.core.settings.SettingsStore;
import name.ulbricht.albedo.core.task.Blocking;
import name.ulbricht.albedo.core.task.TaskService;
import name.ulbricht.albedo.core.workspace.DiskWatcher;
import name.ulbricht.albedo.ui.MainWindow;

/// The JavaFX application: one main window with the user's settings and the language modules found on
/// the module path.
public final class AlbedoApp extends Application {

    private final TaskService tasks = new TaskService();
    private DiskWatcher watcher;
    private MainWindow window;

    /// Created by the JavaFX launcher.
    public AlbedoApp() {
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
        this.window = new MainWindow(SettingsStore.user(), LanguageRegistry.load(), this.tasks, this.watcher);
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
