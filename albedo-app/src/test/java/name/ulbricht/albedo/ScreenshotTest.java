package name.ulbricht.albedo;

import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.OutputStream;
import java.io.PrintStream;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.OptionalDouble;
import java.util.OptionalInt;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;

import javax.imageio.ImageIO;

import javafx.animation.AnimationTimer;
import javafx.application.Platform;
import javafx.css.Styleable;

import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.scene.control.Alert;
import javafx.scene.control.ButtonBar.ButtonData;
import javafx.scene.control.ButtonType;
import javafx.scene.control.ContextMenu;
import javafx.scene.control.ListView;
import javafx.scene.control.Menu;
import javafx.scene.control.MenuBar;
import javafx.scene.control.MenuItem;
import javafx.scene.control.SeparatorMenuItem;
import javafx.scene.control.TextField;
import javafx.scene.control.skin.ContextMenuSkin;
import javafx.scene.image.PixelFormat;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.Pane;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;

import name.ulbricht.albedo.core.language.LanguageRegistry;
import name.ulbricht.albedo.core.language.Plugin;
import name.ulbricht.albedo.core.language.PluginProblem;
import name.ulbricht.albedo.core.log.Log;
import name.ulbricht.albedo.core.settings.EditorSettings;
import name.ulbricht.albedo.core.settings.IndentChoice;
import name.ulbricht.albedo.core.settings.SettingsStore;
import name.ulbricht.albedo.core.task.TaskService;
import name.ulbricht.albedo.core.testing.InMemoryPreferences;
import name.ulbricht.albedo.core.testing.TestLanguage;
import name.ulbricht.albedo.core.workspace.DiskWatcher;
import name.ulbricht.albedo.dialog.DialogTesting;
import name.ulbricht.albedo.dialog.SettingsDialog;
import name.ulbricht.albedo.log.LogTesting;
import name.ulbricht.albedo.spi.FormatSettings;
import name.ulbricht.albedo.theme.Theme;
import name.ulbricht.albedo.theme.ThemeManager;
import name.ulbricht.albedo.ui.MainView;
import name.ulbricht.albedo.ui.UiTesting;

import org.junit.jupiter.api.Test;

import jfx.incubator.scene.control.richtext.TextPos;

/// Writes PNGs of the user interface without opening a window, in English:
/// `mvnw test -pl albedo-app -am -Dtest=ScreenshotTest -Dsurefire.failIfNoSpecifiedTests=false
/// -Dshots=<directory>` writes the main window in its states, such as with an opened folder, with the search, with a
/// document compared with its file or with Quick Open, and the dialogs, each in the light and the dark theme.
/// Without the property the test is skipped.
final class ScreenshotTest {

    private static final double WIDTH = 1040;
    private static final double HEIGHT = 640;
    private static final double SETTINGS_WIDTH = 580;
    private static final double SETTINGS_HEIGHT = 415;
    private static final double PLUGINS_WIDTH = 1050;
    private static final double PLUGINS_HEIGHT = 540;
    private static final double LOG_WIDTH = 920;
    private static final double LOG_HEIGHT = 520;
    private static final TaskService TASKS = new TaskService();
    private static final DiskWatcher WATCHER = watcher();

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
            render(() -> whitespace(theme), WIDTH, HEIGHT, directory.resolve("whitespace-" + suffix + ".png"));
            render(() -> folder(theme), WIDTH, HEIGHT, directory.resolve("folder-" + suffix + ".png"));
            render(() -> search(theme), WIDTH, HEIGHT, directory.resolve("search-" + suffix + ".png"));
            render(() -> compare(theme), WIDTH, HEIGHT, directory.resolve("compare-" + suffix + ".png"));
            render(() -> recent(theme), WIDTH, HEIGHT, directory.resolve("recent-" + suffix + ".png"));
            render(() -> quickOpen(theme, "nots"), WIDTH, HEIGHT,
                    directory.resolve("quick-open-" + suffix + ".png"));
            render(() -> quickOpen(theme, ":3"), WIDTH, HEIGHT,
                    directory.resolve("quick-open-line-" + suffix + ".png"));
            render(() -> structure(theme, false), WIDTH, HEIGHT, directory.resolve("structure-" + suffix + ".png"));
            render(() -> structure(theme, true), WIDTH, HEIGHT,
                    directory.resolve("quick-open-symbol-" + suffix + ".png"));
            render(() -> problems(theme), WIDTH, HEIGHT, directory.resolve("problems-" + suffix + ".png"));
            render(() -> plugins(theme), PLUGINS_WIDTH, PLUGINS_HEIGHT,
                    directory.resolve("plugins-" + suffix + ".png"));
            render(() -> log(theme), LOG_WIDTH, LOG_HEIGHT, directory.resolve("log-" + suffix + ".png"));
            render(() -> menu(theme, 0), WIDTH, HEIGHT, directory.resolve("menu-" + suffix + ".png"));
            render(() -> menu(theme, 1), WIDTH, HEIGHT, directory.resolve("menu-edit-" + suffix + ".png"));
            render(() -> alert(theme), 0, 0, directory.resolve("alert-" + suffix + ".png"));
            render(() -> about(theme), 0, 0,
                    directory.resolve("about-" + suffix + ".png"));
            // the size the dialog takes once styled; a scene without one measures the tabs before they are styled
            render(() -> settings(theme, Optional.empty()), SETTINGS_WIDTH, SETTINGS_HEIGHT,
                    directory.resolve("settings-" + suffix + ".png"));
            render(() -> settings(theme, Optional.of("second")), SETTINGS_WIDTH, SETTINGS_HEIGHT,
                    directory.resolve("settings-languages-" + suffix + ".png"));
        }
    }

    private static Shot window(final Theme theme) {
        final var window = mainWindow(theme);
        return new Shot(window.root(), window.themes());
    }

    private static MainView mainWindow(final Theme theme) {
        final var window = MainView.load(new SettingsStore(InMemoryPreferences.root()), languages(), TASKS, WATCHER);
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

    /// The main window with a document whose spaces and tabs are drawn.
    private static Shot whitespace(final Theme theme) {
        final var window = mainWindow(theme);
        final var editor = window.tabs().newFile().editor();
        editor.load("{\n  \"name\": \"Albedo\",\n\t\"tab\": true,   \n    \"long\": \"a b c\"\n}\n");
        editor.showWhitespace(true);
        return new Shot(window.root(), window.themes());
    }

    /// The main window with a folder of sample files, two of them open, the selected one highlighted; the folder
    /// lies below `target`, one for each theme (the window of the other theme still watches its own), and is created
    /// anew on every run.
    private static Shot folder(final Theme theme) {
        final var folder = Path.of("target", "sample-" + theme.name().toLowerCase(Locale.ROOT), "notes")
                .toAbsolutePath();
        final Path file;
        final Path highlighted;
        try {
            delete(folder.getParent());
            Files.createDirectories(folder);
            Files.createDirectories(folder.resolve("docs"));
            Files.createDirectories(folder.resolve("src").resolve("notes"));
            Files.writeString(folder.resolve("docs").resolve("guide.txt"), "A guide\n");
            file = Files.writeString(folder.resolve("src").resolve("notes").resolve("ideas.txt"),
                    "Ideas\n\n- a tree of the opened folder\n- tabs that follow changes on the disk\n");
            Files.writeString(folder.resolve("src").resolve("notes").resolve("todo.txt"), "");
            Files.writeString(folder.resolve("README.txt"), "Albedo\n");
            highlighted = Files.writeString(folder.resolve("src").resolve("plan.one"),
                    "/* Plugins at run time */\nLANGUAGE first\nTOKENS 11 types\nSTATE carried /* over\n"
                    + "two lines */ DONE\nMARKS a bad word and an odd one\n");
        } catch (final IOException e) {
            throw new UncheckedIOException(e);
        }
        final var window = mainWindow(theme);
        final var ready = window.tree().open(folder)
                .thenCompose(_ -> window.tabs().open(List.of(file, highlighted)))
                .thenCompose(_ -> window.tree().reveal(highlighted));
        return new Shot(window.root(), window.themes(), ready);
    }

    /// The main window with the search in a folder of sample files, one of them open with an unsaved change; no match
    /// is opened, as a snapshot cannot draw a selection in the editor. The folder lies below `target` like the folder
    /// of [#folder(Theme)].
    private static Shot search(final Theme theme) {
        final var folder = Path.of("target", "search-" + theme.name().toLowerCase(Locale.ROOT), "notes")
                .toAbsolutePath();
        final Path open;
        try {
            delete(folder.getParent());
            Files.createDirectories(folder.resolve("docs"));
            Files.createDirectories(folder.resolve("src").resolve("notes"));
            Files.writeString(folder.resolve("docs").resolve("guide.txt"),
                    "A guide\n\nThe tree shows the opened folder.\nEvery tab follows its file on the disk.\n");
            open = Files.writeString(folder.resolve("src").resolve("notes").resolve("ideas.txt"),
                    "Ideas\n\n- a tree of the opened folder\n- tabs that follow changes on the disk\n");
            Files.writeString(folder.resolve("README.txt"), "Albedo\n\nOpen a folder to see its tree.\n");
            Files.write(folder.resolve("icon.bin"), new byte[] {'t', 'r', 'e', 'e', 0, 1});
        } catch (final IOException e) {
            throw new UncheckedIOException(e);
        }
        final var window = mainWindow(theme);
        final var search = window.search();
        final var ready = window.tree().open(folder)
                .thenCompose(_ -> window.tabs().open(List.of(open)))
                .thenCompose(_ -> {
                    window.tabs().selectedProperty().get().editor().area().appendText("- a search in the tree\n");
                    search.shownProperty().set(true);
                    search.textProperty().set("tree");
                    search.search();
                    return until(() -> !search.runningProperty().get() && search.foundProperty().get());
                });
        return new Shot(window.root(), window.themes(), ready);
    }

    /// The main window with a document next to its file on the disk, which lies below `target` like the folder of
    /// [#folder(Theme)].
    private static Shot compare(final Theme theme) {
        final Path file;
        try {
            final var folder = Path.of("target", "compare-" + theme.name().toLowerCase(Locale.ROOT)).toAbsolutePath();
            delete(folder);
            Files.createDirectories(folder);
            file = Files.writeString(folder.resolve("plan.one"), "/* Comparison */\nLANGUAGE first\nTOKENS 11 types\n"
                    + "STATE carried over\nMARKS a bad word\nDONE\n");
        } catch (final IOException e) {
            throw new UncheckedIOException(e);
        }
        final var window = mainWindow(theme);
        final var tabs = window.tabs();
        final var ready = tabs.open(List.of(file)).thenCompose(_ -> {
            final var tab = tabs.selectedProperty().get();
            final var area = tab.editor().area();
            area.replaceText(TextPos.ofLeading(2, 0), TextPos.ofLeading(2, 15), "TOKENS 12 types");
            area.replaceText(TextPos.ofLeading(4, 0), TextPos.ofLeading(5, 0), "");
            area.appendText("NEXT a comparison\n");
            return tabs.compareWithFile(tab)
                    .thenCompose(_ -> until(() -> tab.comparison().map(view -> view.count() > 0).orElse(false)));
        });
        return new Shot(window.root(), window.themes(), ready);
    }

    /// The main window with Quick Open over a folder of sample files, one of them open; the folder lies below
    /// `target` like the folder of [#folder(Theme)].
    private static Shot quickOpen(final Theme theme, final String query) {
        final var folder = Path.of("target", "quick-open-" + theme.name().toLowerCase(Locale.ROOT), "notes")
                .toAbsolutePath();
        final Path open;
        try {
            delete(folder.getParent());
            Files.createDirectories(folder.resolve("docs"));
            Files.createDirectories(folder.resolve("src").resolve("notes"));
            Files.writeString(folder.resolve("docs").resolve("guide.txt"), "A guide\n");
            Files.writeString(folder.resolve("docs").resolve("notes-on-tabs.txt"), "Tabs\n");
            open = Files.writeString(folder.resolve("src").resolve("notes").resolve("ideas.txt"),
                    "Ideas\n\n- a tree of the opened folder\n- tabs that follow changes on the disk\n");
            Files.writeString(folder.resolve("src").resolve("notes").resolve("todo.txt"), "");
            Files.writeString(folder.resolve("src").resolve("notes").resolve("next-steps.txt"), "");
            Files.writeString(folder.resolve("README.txt"), "Albedo\n");
        } catch (final IOException e) {
            throw new UncheckedIOException(e);
        }
        final var window = mainWindow(theme);
        final var ready = window.tree().open(folder)
                .thenCompose(_ -> window.tabs().open(List.of(open)))
                .thenCompose(_ -> {
                    final var root = window.root();
                    root.applyCss();
                    final var bar = (MenuBar) ((BorderPane) root).getTop();
                    final var item = (query.startsWith(":") ? bar.getMenus().get(1) : bar.getMenus().getFirst())
                            .getItems().stream().filter(candidate -> Messages.get(
                                    query.startsWith(":") ? "menu.edit.goToLine" : "menu.file.quickOpen")
                                    .equals(candidate.getText()))
                            .findFirst().orElseThrow();
                    item.fire();
                    ((TextField) root.lookup(".quick-open-field")).setText(query);
                    final var list = (ListView<?>) root.lookup(".quick-open-list");
                    // the files of the folder are indexed in the background
                    return until(() -> query.startsWith(":") || list.getItems().size() > 2);
                });
        return new Shot(window.root(), window.themes(), ready);
    }

    /// The main window with the structure of a document on the side, the part at the caret selected, or with Quick
    /// Open finding a part of it by its name; the file lies below `target` like the folder of [#folder(Theme)].
    private static Shot structure(final Theme theme, final boolean symbols) {
        final Path file;
        try {
            final var folder = Path.of("target", "structure-" + theme.name().toLowerCase(Locale.ROOT)).toAbsolutePath();
            delete(folder);
            Files.createDirectories(folder);
            file = Files.writeString(folder.resolve("settings.one"), "[window]\nwidth=1200\nheight=800\n"
                    + "maximized=false\n\n[editor]\nfont=Cascadia Mono\nsize=13\nwrap=true\n\n[[broken\n"
                    + "[recent]\nfirst=notes/ideas.txt\nsecond=docs/guide.txt\n");
        } catch (final IOException e) {
            throw new UncheckedIOException(e);
        }
        final var window = mainWindow(theme);
        final var ready = window.tabs().open(List.of(file)).thenCompose(_ -> {
            final var tab = window.tabs().selectedProperty().get();
            tab.editor().moveTo(7, 3);
            final var root = window.root();
            root.applyCss();
            final var bar = (MenuBar) ((BorderPane) root).getTop();
            final var menu = symbols ? bar.getMenus().get(1) : bar.getMenus().get(3);
            final var key = symbols ? "menu.edit.goToSymbol" : "menu.view.structure";
            menu.getItems().stream().filter(candidate -> Messages.get(key).equals(candidate.getText())).findFirst()
                    .orElseThrow().fire();
            if (symbols) {
                ((TextField) root.lookup(".quick-open-field")).setText("@wi");
            }
            return until(() -> tab.outlineProperty().get().nodes().size() > 3);
        });
        return new Shot(window.root(), window.themes(), ready);
    }

    /// The main window with the problems of two documents on the side; the files lie below `target` like the folder of
    /// [#folder(Theme)].
    private static Shot problems(final Theme theme) {
        final Path plan;
        final Path notes;
        try {
            final var folder = Path.of("target", "problems-" + theme.name().toLowerCase(Locale.ROOT)).toAbsolutePath();
            delete(folder);
            Files.createDirectories(folder);
            plan = Files.writeString(folder.resolve("plan.one"), "LANGUAGE first\nMARKS a bad word\nand an odd one\n");
            notes = Files.writeString(folder.resolve("notes.one"), "NOTES\n\nnothing odd here\n");
        } catch (final IOException e) {
            throw new UncheckedIOException(e);
        }
        final var window = mainWindow(theme);
        final var ready = window.tabs().open(List.of(plan, notes)).thenCompose(_ -> {
            final var root = window.root();
            root.applyCss();
            ((MenuBar) ((BorderPane) root).getTop()).getMenus().get(3).getItems().stream()
                    .filter(item -> Messages.get("menu.view.problems").equals(item.getText())).findFirst()
                    .orElseThrow().fire();
            return until(() -> window.tabs().tabs().stream()
                    .noneMatch(tab -> tab.editor().marksProperty().get().isEmpty()));
        });
        return new Shot(window.root(), window.themes(), ready);
    }

    /// The welcome page with the files and folders used last, one of them gone; the files lie below `target` like
    /// the folder of [#folder(Theme)].
    private static Shot recent(final Theme theme) {
        final var store = new SettingsStore(InMemoryPreferences.root());
        try {
            final var folder = Path.of("target", "recent-" + theme.name().toLowerCase(Locale.ROOT)).toAbsolutePath();
            delete(folder);
            final var notes = Files.createDirectories(folder.resolve("notes"));
            final var docs = Files.createDirectories(folder.resolve("docs"));
            store.recentFolders().add(folder.resolve("old project"));
            store.recentFolders().add(docs);
            store.recentFolders().add(notes);
            store.recentFiles().add(Files.writeString(docs.resolve("guide.txt"), "A guide\n"));
            store.recentFiles().add(folder.resolve("removed.txt"));
            store.recentFiles().add(Files.writeString(notes.resolve("ideas.txt"), "Ideas\n"));
            store.recentFiles().add(Files.writeString(notes.resolve("plan.one"), "LANGUAGE first\n"));
        } catch (final IOException e) {
            throw new UncheckedIOException(e);
        }
        final var window = MainView.load(store, languages(), TASKS, WATCHER);
        window.themes().themeProperty().set(theme);
        // the entries that are gone are marked once the check in the background is done; the split pane shows its
        // items as children only once it is styled
        final var ready = until(() -> {
            window.root().applyCss();
            return window.root().lookupAll(".recent-missing").size() == 2;
        });
        return new Shot(window.root(), window.themes(), ready);
    }

    /// Completes on the JavaFX thread once a condition holds, checked on every pulse.
    private static CompletableFuture<Void> until(final BooleanSupplier condition) {
        final var done = new CompletableFuture<Void>();
        final var timer = new AnimationTimer() {
            @Override
            public void handle(final long now) {
                if (condition.getAsBoolean()) {
                    stop();
                    done.complete(null);
                }
            }
        };
        timer.start();
        return done;
    }

    /// The main window with one of its menus open. A snapshot of the scene leaves out the windows of popups, so the
    /// content of the menu is drawn over the window below the menu bar, where the menu opens; it takes its colours
    /// from the menu bar, as a menu that is shown takes them from the node it belongs to.
    private static Shot menu(final Theme theme, final int index) {
        final var window = mainWindow(theme);
        final var bar = (MenuBar) window.root().lookup(".menu-bar");
        final var items = bar.getMenus().get(index).getItems().stream().map(ScreenshotTest::copy)
                .toArray(MenuItem[]::new);
        final var popup = new ContextMenu(items) {

            @Override
            public Styleable getStyleableParent() {
                return bar;
            }
        };
        final var content = (Region) new ContextMenuSkin(popup).getNode();
        // without a window the menu does not know the height of the screen, which limits its own
        content.setMaxHeight(Region.USE_PREF_SIZE);
        content.setLayoutX(4);
        content.layoutYProperty().bind(bar.heightProperty());
        final var layer = new Pane(content);
        layer.setPickOnBounds(false);
        return new Shot(new StackPane(window.root(), layer), window.themes());
    }

    /// Copies an item of a menu with its text, its icon, its shortcut and whether it is disabled: an item can be in
    /// one menu only.
    private static MenuItem copy(final MenuItem item) {
        if (item instanceof SeparatorMenuItem) {
            return new SeparatorMenuItem();
        }
        final var copy = item instanceof Menu ? new Menu(item.getText()) : new MenuItem(item.getText());
        if (item.getGraphic() != null) {
            final var icon = new Region();
            icon.getStyleClass().setAll(item.getGraphic().getStyleClass());
            copy.setGraphic(icon);
        }
        copy.setAccelerator(item.getAccelerator());
        copy.setDisable(item.isDisable());
        return copy;
    }

    /// A message that asks, like the question for the unsaved changes of a document. The pane of the alert is the root
    /// of the scene of the alert, which is never shown, until it gets another one.
    private static Shot alert(final Theme theme) {
        final var themes = new ThemeManager(theme);
        final var alert = new Alert(Alert.AlertType.WARNING, Messages.get("unsaved.text"),
                new ButtonType(Messages.get("unsaved.save"), ButtonData.YES),
                new ButtonType(Messages.get("unsaved.discard"), ButtonData.NO), ButtonType.CANCEL);
        alert.setHeaderText(Messages.format("unsaved.header", "notes.txt"));
        final var pane = alert.getDialogPane();
        themes.install(pane);
        pane.getScene().setRoot(new Pane());
        return new Shot(pane, themes);
    }

    private static Shot about(final Theme theme) {
        return new Shot(UiTesting.about(plugins()), new ThemeManager(theme));
    }

    /// The log with an entry of each level.
    private static Shot log(final Theme theme) {
        final var log = new Log(() -> new PrintStream(OutputStream.nullOutputStream()));
        log.info("name.ulbricht.albedo.core.language.LanguageRegistry", "Languages loaded: 2");
        log.warning("name.ulbricht.albedo.dialog.Fonts", "The fonts could not be listed",
                new IllegalStateException("no fonts"));
        log.error("example.BrokenLanguage.validate", "Failed and is ignored",
                new IndexOutOfBoundsException("Index 3 out of bounds for length 3"));
        return new Shot(LogTesting.pane(log), new ThemeManager(theme));
    }

    /// The plugins dialog with a plugin that was not loaded and one that is switched off.
    private static Shot plugins(final Theme theme) {
        return new Shot(UiTesting.plugins(plugins(), Set.of("old-plugin.jar")), new ThemeManager(theme));
    }

    private static LanguageRegistry plugins() {
        final var folder = Path.of("plugins");
        final var problem = new PluginProblem(folder.resolve("broken.jar"), PluginProblem.Kind.UNRESOLVED,
                "module missing.module not found");
        return new LanguageRegistry(List.of(
                new Plugin(Optional.of(folder.resolve("albedo-lang-first-1.0.0-SNAPSHOT.jar")),
                        List.of(new Plugin.ModuleVersion("albedo.lang.first", Optional.of("1.0.0-SNAPSHOT"))),
                        List.of(languages().languages().getFirst()), new Plugin.Loaded()),
                new Plugin(Optional.of(folder.resolve("albedo-lang-properties-1.0.0-SNAPSHOT.jar")),
                        List.of(new Plugin.ModuleVersion("albedo.lang.second", Optional.of("1.0.0-SNAPSHOT"))),
                        List.of(languages().languages().getLast()), new Plugin.Loaded()),
                new Plugin(Optional.of(folder.resolve("broken.jar")), List.of(), List.of(),
                        new Plugin.Failed(problem)),
                new Plugin(Optional.of(folder.resolve("old-plugin.jar")),
                        List.of(new Plugin.ModuleVersion("old.plugin", Optional.of("0.9"))), List.of(),
                        new Plugin.Disabled())), Optional.of(folder));
    }

    /// The settings dialog with spaces chosen for the indentation, on the page of the editor or of a language.
    private static Shot settings(final Theme theme, final Optional<String> page) {
        final var pages = languages().languages().stream()
                .map(language -> new SettingsDialog.LanguagePage(language.id(), language.displayName(),
                        language.formatter().orElseThrow().options(), FormatSettings.defaults(), false))
                .toList();
        final var formats = new HashMap<String, FormatSettings>();
        pages.forEach(language -> formats.put(language.id(), language.current()));
        final var editor = new EditorSettings(Optional.empty(), OptionalInt.empty(), IndentChoice.spaces(4),
                Optional.empty(), OptionalDouble.empty());
        return new Shot(DialogTesting.settings(new SettingsDialog.Values(editor, theme, true, false, formats), pages,
                page), new ThemeManager(theme));
    }

    private static void delete(final Path folder) throws IOException {
        if (!Files.exists(folder)) {
            return;
        }
        try (var paths = Files.walk(folder)) {
            for (final var path : paths.sorted(Comparator.reverseOrder()).toList()) {
                Files.delete(path);
            }
        }
    }

    private static DiskWatcher watcher() {
        try {
            return new DiskWatcher(_ -> { });
        } catch (final IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static LanguageRegistry languages() {
        return new LanguageRegistry(List.of(new TestLanguage("first", "First Language", Set.of("one", "uno")),
                new TestLanguage("second", "Second Language", Set.of("two"))));
    }

    /// Builds a node on the JavaFX thread in a scene of the given size (0: its preferred size) and
    /// writes a snapshot of it.
    private static void render(final ShotFactory factory, final double width, final double height, final Path file)
            throws Exception {
        FxTesting.start();
        final var locale = Locale.getDefault();
        Locale.setDefault(Locale.ROOT);
        final var done = new CompletableFuture<Void>();
        Platform.runLater(() -> {
            try {
                final var shot = factory.create();
                final var root = shot.root();
                final var scene = width > 0 ? new Scene(root, width, height) : new Scene(root);
                shot.themes().install(scene);
                // the snapshot waits for work in the background, such as listing a folder
                shot.ready().whenComplete((_, error) -> Platform.runLater(() -> {
                    try {
                        if (error != null) {
                            throw new IllegalStateException(error);
                        }
                        root.applyCss();
                        root.layout();
                        write(scene, file);
                        done.complete(null);
                    } catch (final IOException | RuntimeException e) {
                        done.completeExceptionally(e);
                    }
                }));
            } catch (final RuntimeException e) {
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

    /// A node to render with the theme manager that styles its scene, once it is ready.
    ///
    /// @param root the root of the scene
    /// @param themes the theme manager
    /// @param ready completes when the node shows everything
    private record Shot(Parent root, ThemeManager themes, CompletableFuture<?> ready) {

        Shot(final Parent root, final ThemeManager themes) {
            this(root, themes, CompletableFuture.completedFuture(null));
        }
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
