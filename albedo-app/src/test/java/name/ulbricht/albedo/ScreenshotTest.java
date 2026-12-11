package name.ulbricht.albedo;

import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

import javax.imageio.ImageIO;

import javafx.application.Platform;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.scene.image.PixelFormat;

import name.ulbricht.albedo.core.language.LanguageRegistry;
import name.ulbricht.albedo.core.settings.SettingsStore;
import name.ulbricht.albedo.core.task.TaskService;
import name.ulbricht.albedo.core.testing.InMemoryPreferences;
import name.ulbricht.albedo.core.testing.TestLanguage;
import name.ulbricht.albedo.theme.Theme;
import name.ulbricht.albedo.theme.ThemeManager;
import name.ulbricht.albedo.ui.MainWindow;
import name.ulbricht.albedo.ui.UiTesting;

import org.junit.jupiter.api.Test;

/// Writes PNGs of the user interface without opening a window, in English:
/// `mvnw test -pl albedo-app -am -Dtest=ScreenshotTest -Dsurefire.failIfNoSpecifiedTests=false
/// -Dscreenshot=<file>` writes the main window in the light theme;
/// `-Dshots=<directory>` writes the main window, the main window with two documents and the about dialog in
/// the light and the dark theme.
/// Without the properties the tests are skipped.
final class ScreenshotTest {

    private static final double WIDTH = 1040;
    private static final double HEIGHT = 640;
    private static final TaskService TASKS = new TaskService();

    @Test
    void readmeScreenshot() throws Exception {
        final var file = System.getProperty("screenshot");
        assumeTrue(file != null && !file.isBlank(), "no -Dscreenshot=<file>");
        render(() -> window(Theme.LIGHT), WIDTH, HEIGHT, Path.of(file));
    }

    @Test
    void shots() throws Exception {
        final var folder = System.getProperty("shots");
        assumeTrue(folder != null && !folder.isBlank(), "no -Dshots=<directory>");
        final var directory = Path.of(folder);
        Files.createDirectories(directory);
        for (final var theme : List.of(Theme.LIGHT, Theme.DARK)) {
            final var suffix = theme.name().toLowerCase(Locale.ROOT);
            render(() -> window(theme), WIDTH, HEIGHT, directory.resolve("window-" + suffix + ".png"));
            render(() -> editor(theme), WIDTH, HEIGHT, directory.resolve("editor-" + suffix + ".png"));
            render(() -> about(theme), 0, 0,
                    directory.resolve("about-" + suffix + ".png"));
        }
    }

    private static Shot window(final Theme theme) {
        final var window = mainWindow(theme);
        return new Shot(window.root(), window.themes());
    }

    private static MainWindow mainWindow(final Theme theme) {
        final var window = new MainWindow(new SettingsStore(InMemoryPreferences.root()), languages(), TASKS);
        window.themes().themeProperty().set(theme);
        return window;
    }

    private static Shot editor(final Theme theme) {
        final var window = mainWindow(theme);
        final var tabs = window.tabs();
        tabs.newFile().editor().load("Albedo\n\nA small IDE for text files.\n");
        final var tab = tabs.newFile();
        tab.editor().load("first line\nsecond line\n    indented third line\n");
        tab.editor().area().appendText("added line\n");
        return new Shot(window.root(), window.themes());
    }

    private static Shot about(final Theme theme) {
        return new Shot(UiTesting.about(languages()), new ThemeManager(theme));
    }

    private static LanguageRegistry languages() {
        return new LanguageRegistry(List.of(new TestLanguage("first", "First Language", Set.of("one", "uno")),
                new TestLanguage("second", "Second Language", Set.of("two"))));
    }

    /// Builds a node on the JavaFX thread in a scene of the given size (0: its preferred size) and
    /// writes a snapshot of it.
    private static void render(final ShotFactory factory, final double width, final double height, final Path file)
            throws Exception {
        startPlatform();
        final var locale = Locale.getDefault();
        Locale.setDefault(Locale.ROOT);
        final var done = new CompletableFuture<Void>();
        Platform.runLater(() -> {
            try {
                final var shot = factory.create();
                final var root = shot.root();
                final var scene = width > 0 ? new Scene(root, width, height) : new Scene(root);
                shot.themes().install(scene);
                root.applyCss();
                root.layout();
                write(scene, file);
                done.complete(null);
            } catch (final IOException | RuntimeException e) {
                done.completeExceptionally(e);
            }
        });
        try {
            done.get(30, TimeUnit.SECONDS);
        } finally {
            Locale.setDefault(locale);
        }
    }

    private static void write(final Scene scene, final Path file) throws IOException {
        final var image = scene.snapshot(null);
        final var width = (int) image.getWidth();
        final var height = (int) image.getHeight();
        final var pixels = new int[width * height];
        image.getPixelReader().getPixels(0, 0, width, height, PixelFormat.getIntArgbInstance(), pixels, 0, width);
        final var png = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
        png.setRGB(0, 0, width, height, pixels, 0, width);
        final var parent = file.toAbsolutePath().getParent();
        if (parent != null) {
            Files.createDirectories(parent);
        }
        ImageIO.write(png, "png", file.toFile());
    }

    private static void startPlatform() {
        try {
            Platform.startup(() -> { });
        } catch (final IllegalStateException e) {
            // already running
        }
    }

    /// A node to render with the theme manager that styles its scene.
    ///
    /// @param root the root of the scene
    /// @param themes the theme manager
    private record Shot(Parent root, ThemeManager themes) {
    }

    /// Creates the node to render, on the JavaFX thread.
    @FunctionalInterface
    private interface ShotFactory {

        /// Creates the node.
        ///
        /// @return the node and its theme manager
        Shot create();
    }
}
