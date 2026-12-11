package name.ulbricht.albedo;

import javafx.application.Application;
import javafx.stage.Stage;

import name.ulbricht.albedo.core.language.LanguageRegistry;
import name.ulbricht.albedo.core.settings.SettingsStore;
import name.ulbricht.albedo.ui.MainWindow;

/// The JavaFX application: one main window with the user's settings and the language modules found on
/// the module path.
public final class AlbedoApp extends Application {

    /// Created by the JavaFX launcher.
    public AlbedoApp() {
    }

    @Override
    public void start(final Stage stage) {
        new MainWindow(SettingsStore.user(), LanguageRegistry.load()).show(stage);
    }
}
