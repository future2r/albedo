package name.ulbricht.albedo.ui;

import static name.ulbricht.albedo.FxTesting.await;
import static name.ulbricht.albedo.FxTesting.eventually;
import static name.ulbricht.albedo.FxTesting.onFx;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;

import javafx.scene.control.Menu;
import javafx.scene.control.MenuBar;
import javafx.scene.control.TreeItem;
import javafx.scene.layout.BorderPane;

import name.ulbricht.albedo.Messages;

import name.ulbricht.albedo.core.language.LanguageRegistry;
import name.ulbricht.albedo.core.settings.SettingsStore;
import name.ulbricht.albedo.core.task.TaskService;
import name.ulbricht.albedo.core.testing.InMemoryPreferences;
import name.ulbricht.albedo.core.testing.TestLanguage;
import name.ulbricht.albedo.core.text.LineSeparator;
import name.ulbricht.albedo.core.workspace.DiskWatcher;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

final class MainWindowTest {

    private final TaskService tasks = new TaskService();
    private DiskWatcher watcher;
    private MainWindow window;

    @TempDir
    private Path directory;

    @BeforeEach
    void createWindow() throws Exception {
        this.watcher = new DiskWatcher(_ -> { });
        this.window = onFx(() -> new MainWindow(new SettingsStore(InMemoryPreferences.root()),
                new LanguageRegistry(List.of(TestLanguage.of("alpha"))), this.tasks, this.watcher));
    }

    @AfterEach
    void stop() throws Exception {
        this.watcher.close();
        this.tasks.close();
    }

    @Test
    void theTreeSelectsTheFileOfTheCurrentDocumentOrNothing() throws Exception {
        final var folder = Files.createDirectory(this.directory.resolve("folder"));
        final var inside = Files.writeString(folder.resolve("notes.txt"), "text");
        await(onFx(() -> this.window.tree().open(folder)));
        await(onFx(() -> this.window.tabs().open(List.of(inside))));
        eventually("the opened file is selected", () -> inside.toAbsolutePath().equals(selected()));

        onFx(() -> this.window.tabs().newFile());
        eventually("a new file is not in the tree", () -> selected() == null);

        onFx(() -> {
            this.window.tabs().pane().getSelectionModel().select(0);
            return null;
        });
        eventually("the file of the first tab again", () -> inside.toAbsolutePath().equals(selected()));

        // saved under the same name in another folder: the name stays, the file changes; the tab shows it with its
        // next change
        final var other = Files.createDirectory(this.directory.resolve("other")).resolve("notes.txt");
        onFx(() -> {
            final var tabs = this.window.tabs();
            final var tab = tabs.selectedProperty().get();
            tab.document().savedAs(other);
            final var current = tab.document().lineSeparator();
            tabs.changeLineSeparator(tab, Arrays.stream(LineSeparator.values())
                    .filter(separator -> separator != current).findFirst().orElseThrow());
            return null;
        });
        eventually("a file outside of the folder is not in the tree", () -> selected() == null);
    }

    @Test
    void formattingIsEnabledByTheLanguageOfTheSelectedDocumentWithoutOpeningTheMenu() throws Exception {
        final var format = onFx(() -> codeMenu().getItems().getFirst());
        assertTrue(onFx(format::isDisable), "no document");
        final var file = Files.writeString(this.directory.resolve("text.alpha"), "text");
        await(onFx(() -> this.window.tabs().open(List.of(file))));
        assertFalse(onFx(format::isDisable), "its language has a formatter");
        onFx(() -> this.window.tabs().newFile());
        assertTrue(onFx(format::isDisable), "plain text has none");
    }

    private Menu codeMenu() {
        final var bar = (MenuBar) ((BorderPane) this.window.root()).getTop();
        return bar.getMenus().stream().filter(menu -> menu.getText().equals(Messages.get("menu.code")))
                .findFirst().orElseThrow();
    }

    /// Returns the file selected in the tree; called on the JavaFX thread.
    private Path selected() {
        return Optional.ofNullable(this.window.tree().view().getSelectionModel().getSelectedItem())
                .map(TreeItem::getValue)
                .orElse(null);
    }
}
