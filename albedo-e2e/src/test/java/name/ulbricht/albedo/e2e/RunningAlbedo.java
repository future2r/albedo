package name.ulbricht.albedo.e2e;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;

import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.Callable;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.TimeUnit;
import java.util.prefs.Preferences;
import java.util.stream.Stream;

import javax.imageio.ImageIO;

import javafx.application.Platform;
import javafx.event.Event;
import javafx.geometry.Point2D;
import javafx.scene.Node;
import javafx.scene.Parent;
import javafx.scene.control.ContextMenu;
import javafx.scene.control.Labeled;
import javafx.scene.control.Menu;
import javafx.scene.control.MenuBar;
import javafx.scene.control.MenuItem;
import javafx.scene.image.PixelFormat;
import javafx.scene.input.KeyCharacterCombination;
import javafx.scene.input.KeyCombination;
import javafx.scene.input.KeyCode;
import javafx.scene.input.MouseButton;
import javafx.scene.input.MouseEvent;
import javafx.scene.robot.Robot;
import javafx.scene.text.Text;
import javafx.stage.Stage;
import javafx.stage.Window;

import jfx.incubator.scene.control.richtext.CodeArea;
import name.ulbricht.albedo.Main;
import name.ulbricht.albedo.core.settings.Session;
import name.ulbricht.albedo.core.settings.SettingsStore;
import name.ulbricht.albedo.core.testing.InMemoryPreferences;

/// Albedo, started by its entry point in this JVM and operated like a user does: with the mouse and the keyboard, by
/// what is on the screen.
///
/// A text is looked for in a part of the screen, named by a style class, since the same name may be in the tree and on
/// a tab. JavaFX starts an application only once per JVM, so there is one instance per test class.
final class RunningAlbedo {

    /// The menu bar of the main window.
    static final String MENU_BAR = "menu-bar";

    /// An open menu.
    static final String MENU = "context-menu";

    /// The tree of the opened folder.
    static final String TREE = "tree-view";

    /// The tabs of the documents.
    static final String TABS = "tab-header-area";

    /// The status bar.
    static final String STATUS_BAR = "status-bar";

    /// A dialog.
    static final String DIALOG = "dialog-pane";

    private static final long TIMEOUT = 30;
    private static final long POLL_MILLIS = 20;
    private static final long STILL_MILLIS = 300;

    private final CompletableFuture<Void> ended = new CompletableFuture<>();
    private final List<Throwable> errors = new CopyOnWriteArrayList<>();
    private final ByteArrayOutputStream errorStream = new ByteArrayOutputStream();

    private RunningAlbedo() {
    }

    /// Starts Albedo with a folder and files of the last session and waits for its window.
    ///
    /// @param folder the folder
    /// @param files the files open in it; the first one is selected
    /// @return the running application
    /// @throws Exception if the window does not open
    static RunningAlbedo start(final Path folder, final Path... files) throws Exception {
        // never with the settings of the user
        assertInstanceOf(InMemoryPreferences.class, Preferences.userRoot());
        assertEquals("Headless", System.getProperty("glass.platform"));
        SettingsStore.user().session(new Session(Optional.of(folder), List.of(files), Stream.of(files).findFirst(),
                Map.of()));
        final var albedo = new RunningAlbedo();
        // Albedo ignores a language that fails and only reports it there
        System.setErr(new PrintStream(albedo.errorStream, true, StandardCharsets.UTF_8));
        Thread.setDefaultUncaughtExceptionHandler((_, error) -> albedo.errors.add(error));
        Thread.ofPlatform().name("launcher").daemon().start(() -> {
            try {
                Main.main(new String[0]);
                albedo.ended.complete(null);
            } catch (final Throwable e) {
                albedo.ended.completeExceptionally(e);
            }
        });
        albedo.awaitWindow();
        onFx(() -> {
            dropCharacterShortcuts();
            correctClicks();
            return null;
        });
        return albedo;
    }

    /// Leaves Albedo by its menu, waits for its end and checks that nothing went wrong unnoticed.
    ///
    /// @throws Exception if Albedo does not end
    void exit() throws Exception {
        menu("File", "Exit");
        awaitEnd();
    }

    /// Waits until Albedo has ended by itself and checks that nothing went wrong unnoticed.
    ///
    /// @throws Exception if it failed or still runs after the timeout
    void awaitEnd() throws Exception {
        this.ended.get(TIMEOUT, TimeUnit.SECONDS);
        assertEquals(List.of(), this.errors, "exceptions nobody caught");
        assertEquals(List.of(), this.errorStream.toString(StandardCharsets.UTF_8).lines()
                .filter(line -> line.startsWith("Albedo: ")).toList(), "failures that were ignored");
    }

    /// Returns the title of the main window.
    ///
    /// @return the title
    /// @throws Exception if JavaFX does not answer
    String title() throws Exception {
        return onFx(() -> mainWindow().orElseThrow().getTitle());
    }

    /// Maximizes the main window, like the button in its title bar.
    ///
    /// @throws Exception if it is not maximized
    void maximize() throws Exception {
        act(() -> mainWindow().orElseThrow().setMaximized(true));
        eventually("a maximized window", () -> onFx(() -> mainWindow().orElseThrow().isMaximized()));
    }

    /// Waits until a file is the selected document.
    ///
    /// @param name the name of the file
    /// @throws Exception if it is not selected
    void awaitDocument(final String name) throws Exception {
        eventually("the document " + name, () -> (name + " – Albedo").equals(title()));
    }

    /// Returns the text of the editor on the screen.
    ///
    /// @return the text, with line feeds, or empty if no editor is shown
    /// @throws Exception if JavaFX does not answer
    Optional<String> editorText() throws Exception {
        return onFx(() -> editor().map(CodeArea::getText));
    }

    /// Waits until the editor on the screen has a text.
    ///
    /// @param text the text
    /// @throws Exception if it does not get the text
    void awaitEditorText(final String text) throws Exception {
        eventually("the text of the editor: " + text, () -> editorText().equals(Optional.of(text)));
    }

    /// Waits until the editor on the screen has the focus, without giving it.
    ///
    /// @throws Exception if it does not get the focus
    void awaitEditorFocus() throws Exception {
        eventually("the focus in the editor", () -> onFx(() -> editor().filter(Node::isFocusWithin).isPresent()));
    }

    /// Tells whether a text is in a part of the screen.
    ///
    /// @param part the style class of the part
    /// @param text the whole text of a label, a button, a menu or a cell
    /// @return `true` if it is shown
    /// @throws Exception if JavaFX does not answer
    boolean shows(final String part, final String text) throws Exception {
        return onFx(() -> labelled(part, text).isPresent());
    }

    /// Waits until a text is in a part of the screen.
    ///
    /// @param part the style class of the part
    /// @param text the whole text of a label, a button, a menu or a cell
    /// @throws Exception if it does not appear
    void awaitShown(final String part, final String text) throws Exception {
        eventually("shown in " + part + ": " + text, () -> shows(part, text));
    }

    /// Waits for a label on the screen and returns its text.
    ///
    /// @param part the style class of the label
    /// @return the text
    /// @throws Exception if no such label appears
    String textOf(final String part) throws Exception {
        eventually("shown: " + part, () -> onFx(() -> label(part).isPresent()));
        return onFx(() -> label(part).orElseThrow().getText());
    }

    /// Returns the texts of the items of the open menu.
    ///
    /// @return the texts, without separators
    /// @throws Exception if no menu opens
    List<String> menuTexts() throws Exception {
        eventually("a menu", () -> onFx(() -> openMenu().isPresent()));
        return onFx(() -> openMenu().orElseThrow().getItems().stream().map(MenuItem::getText)
                .filter(Objects::nonNull).toList());
    }

    /// Clicks the middle of what has a text, once it is on the screen.
    ///
    /// @param part the style class of the part of the screen
    /// @param text the whole text of a label, a button, a menu or a cell
    /// @throws Exception if the text does not appear
    void click(final String part, final String text) throws Exception {
        click(part, text, 1);
    }

    /// Double-clicks the middle of what has a text, once it is on the screen.
    ///
    /// @param part the style class of the part of the screen
    /// @param text the whole text of a label, a button, a menu or a cell
    /// @throws Exception if the text does not appear
    void doubleClick(final String part, final String text) throws Exception {
        click(part, text, 2);
    }

    /// Runs an item of the menu bar.
    ///
    /// @param menu the text of the menu
    /// @param item the text of the item
    /// @throws Exception if one of them does not appear
    void menu(final String menu, final String item) throws Exception {
        click(MENU_BAR, menu);
        click(MENU, item);
    }

    /// Clicks into the editor, which gives it the focus.
    ///
    /// @throws Exception if no editor appears or it does not get the focus
    void clickEditor() throws Exception {
        eventually("an editor", () -> editorText().isPresent());
        act(() -> click(editor().orElseThrow(), 1));
        awaitEditorFocus();
    }

    /// Presses keys together and releases them in the opposite order.
    ///
    /// @param keys the keys, modifiers first
    /// @throws Exception if JavaFX does not answer
    void press(final KeyCode... keys) throws Exception {
        act(() -> {
            final var robot = new Robot();
            for (final var key : keys) {
                robot.keyPress(key);
            }
            for (final var key : List.of(keys).reversed()) {
                robot.keyRelease(key);
            }
        });
    }

    /// Types lower case letters, key by key.
    ///
    /// @param letters the letters
    /// @throws Exception if JavaFX does not answer
    void type(final String letters) throws Exception {
        for (final var letter : letters.toUpperCase(Locale.ROOT).split("")) {
            press(KeyCode.valueOf(letter));
        }
    }

    /// Writes a picture of the main window, without its title bar, once nothing moves in it, such as a tab that opens.
    ///
    /// @param file the PNG file
    /// @throws Exception if it cannot be written
    void screenshot(final Path file) throws Exception {
        eventually("a window in which nothing moves", () -> {
            final var before = onFx(RunningAlbedo::pixels);
            Thread.sleep(STILL_MILLIS);
            return Arrays.equals(before, onFx(RunningAlbedo::pixels));
        });
        final var picture = onFx(() -> {
            final var scene = mainWindow().orElseThrow().getScene();
            final var width = (int) scene.getWidth();
            final var height = (int) scene.getHeight();
            final var result = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
            result.setRGB(0, 0, width, height, pixels(), 0, width);
            return result;
        });
        Files.createDirectories(file.getParent());
        ImageIO.write(picture, "png", file.toFile());
    }

    /// Waits until a condition holds.
    ///
    /// @param message what is awaited, for the failure
    /// @param condition the condition
    /// @throws Exception what the condition threw, or an [AssertionError] after the timeout
    void eventually(final String message, final Callable<Boolean> condition) throws Exception {
        final var end = System.nanoTime() + TimeUnit.SECONDS.toNanos(TIMEOUT);
        while (!condition.call()) {
            if (System.nanoTime() > end) {
                final var failure = new AssertionError("not reached: " + message + "\n"
                        + this.errorStream.toString(StandardCharsets.UTF_8));
                this.errors.forEach(failure::addSuppressed);
                throw failure;
            }
            Thread.sleep(POLL_MILLIS);
        }
    }

    /// Returns the colours of the main window, row by row.
    private static int[] pixels() {
        final var image = mainWindow().orElseThrow().getScene().snapshot(null);
        final var width = (int) image.getWidth();
        final var height = (int) image.getHeight();
        final var pixels = new int[width * height];
        image.getPixelReader().getPixels(0, 0, width, height, PixelFormat.getIntArgbInstance(), pixels, 0, width);
        return pixels;
    }

    private void click(final String part, final String text, final int times) throws Exception {
        awaitShown(part, text);
        act(() -> click(labelled(part, text).orElseThrow(), times));
    }

    /// Operates the mouse or the keyboard. The action is not awaited, only that JavaFX goes on: if it opens a dialog,
    /// it returns only once the dialog is closed.
    private void act(final Runnable action) throws Exception {
        Platform.runLater(() -> {
            try {
                action.run();
            } catch (final RuntimeException e) {
                this.errors.add(e);
            }
        });
        onFx(() -> null);
    }

    private void awaitWindow() throws Exception {
        eventually("the main window", () -> {
            if (this.ended.isDone()) {
                // fails with the reason if there is one
                this.ended.get();
                throw new AssertionError("Albedo ended without a window");
            }
            try {
                return onFx(() -> mainWindow().isPresent());
            } catch (IllegalStateException _) {
                // JavaFX has not started yet
                return false;
            }
        });
    }

    /// Removes the shortcuts that are characters, such as Ctrl++ for zooming in: the headless platform of JavaFX 27
    /// cannot map a character to a key and throws on every key press while there is such a shortcut.
    private static void dropCharacterShortcuts() {
        final var menus = nodes(mainWindow().orElseThrow()).filter(MenuBar.class::isInstance)
                .map(MenuBar.class::cast).flatMap(bar -> bar.getMenus().stream());
        menus.flatMap(RunningAlbedo::items)
                .filter(item -> item.getAccelerator() instanceof KeyCharacterCombination)
                .forEach(item -> item.setAccelerator(KeyCombination.NO_MATCH));
    }

    /// Corrects the clicks into the main window: the robot of the headless platform of JavaFX 27 reports every press of
    /// a button as one that opens a context menu, and an editor neither moves its caret nor takes the focus for those.
    private static void correctClicks() {
        mainWindow().orElseThrow().getScene().addEventFilter(MouseEvent.MOUSE_PRESSED, event -> {
            if (event.getButton() == MouseButton.PRIMARY && event.isPopupTrigger()) {
                event.consume();
                Event.fireEvent(event.getTarget(), new MouseEvent(event.getEventType(), event.getSceneX(),
                        event.getSceneY(), event.getScreenX(), event.getScreenY(), event.getButton(),
                        event.getClickCount(), event.isShiftDown(), event.isControlDown(), event.isAltDown(),
                        event.isMetaDown(), event.isPrimaryButtonDown(), event.isMiddleButtonDown(),
                        event.isSecondaryButtonDown(), event.isSynthesized(), false, event.isStillSincePress(),
                        event.getPickResult()));
            }
        });
    }

    private static Stream<MenuItem> items(final MenuItem item) {
        return item instanceof final Menu menu
                ? Stream.concat(Stream.of(item), menu.getItems().stream().flatMap(RunningAlbedo::items))
                : Stream.of(item);
    }

    private static void click(final Node node, final int times) {
        final var bounds = node.localToScreen(node.getLayoutBounds());
        final var robot = new Robot();
        // away from the last click first: clicks at most 20 pixels apart, such as on two rows of a tree, count as one
        // series, and the second double click would be a third and a fourth click
        final var window = node.getScene().getWindow();
        robot.mouseMove(new Point2D(window.getX() + 1, window.getY() + 1));
        robot.mouseMove(new Point2D(bounds.getCenterX(), bounds.getCenterY()));
        for (var i = 0; i < times; i++) {
            robot.mouseClick(MouseButton.PRIMARY);
        }
    }

    private static Optional<Stage> mainWindow() {
        return Window.getWindows().stream().filter(Stage.class::isInstance).map(Stage.class::cast)
                .filter(stage -> stage.isShowing() && stage.getOwner() == null).findFirst();
    }

    private static Optional<ContextMenu> openMenu() {
        return windows().filter(ContextMenu.class::isInstance)
                .map(ContextMenu.class::cast).findFirst();
    }

    private static Optional<CodeArea> editor() {
        return nodes().filter(CodeArea.class::isInstance).map(CodeArea.class::cast).findFirst();
    }

    /// Finds what shows a text: in the newest window first, since a menu is a window over the main window, and the
    /// topmost there, since the cells of a tree are in no order.
    private static Optional<Node> labelled(final String part, final String text) {
        return windows().flatMap(window -> nodes(window).filter(node -> switch (node) {
            case final Labeled labeled -> text.equals(labeled.getText());
            case final Text shape -> text.equals(shape.getText());
            default -> false;
        }).filter(node -> node.getLayoutBounds().getWidth() > 0 && isIn(node, part))
                .sorted(Comparator.comparingDouble(node -> node.localToScreen(node.getLayoutBounds()).getMinY())))
                .findFirst();
    }

    private static Stream<Window> windows() {
        return List.copyOf(Window.getWindows()).reversed().stream();
    }

    private static Optional<Labeled> label(final String part) {
        return nodes().filter(Labeled.class::isInstance).map(Labeled.class::cast)
                .filter(label -> label.getStyleClass().contains(part)).findFirst();
    }

    private static boolean isIn(final Node node, final String part) {
        return Stream.iterate(node, Objects::nonNull, Node::getParent)
                .anyMatch(ancestor -> ancestor.getStyleClass().contains(part));
    }

    private static Stream<Node> nodes() {
        return windows().flatMap(RunningAlbedo::nodes);
    }

    private static Stream<Node> nodes(final Window window) {
        return Stream.ofNullable(window.getScene()).map(scene -> scene.getRoot()).filter(Objects::nonNull)
                .flatMap(RunningAlbedo::visible);
    }

    private static Stream<Node> visible(final Node node) {
        if (!node.isVisible()) {
            return Stream.empty();
        }
        return node instanceof final Parent parent
                ? Stream.concat(Stream.of(node),
                        parent.getChildrenUnmodifiable().stream().flatMap(RunningAlbedo::visible))
                : Stream.of(node);
    }

    private static <T> T onFx(final Callable<T> code) throws Exception {
        final var result = new CompletableFuture<T>();
        Platform.runLater(() -> {
            try {
                result.complete(code.call());
            } catch (final Throwable e) {
                result.completeExceptionally(e);
            }
        });
        return result.get(TIMEOUT, TimeUnit.SECONDS);
    }
}
