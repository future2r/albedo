package name.ulbricht.albedo.tabs;

import static name.ulbricht.albedo.FxTesting.await;
import static name.ulbricht.albedo.FxTesting.onFx;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CompletableFuture;

import javafx.application.Platform;

import name.ulbricht.albedo.core.io.DocumentReader;
import name.ulbricht.albedo.core.settings.SettingsStore;
import name.ulbricht.albedo.core.task.TaskService;
import name.ulbricht.albedo.core.testing.InMemoryPreferences;
import name.ulbricht.albedo.core.text.LineSeparator;
import name.ulbricht.albedo.dialog.FileDialogs;
import name.ulbricht.albedo.theme.Theme;
import name.ulbricht.albedo.theme.ThemeManager;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

final class EditorTabsTest {

    private final TaskService tasks = new TaskService();
    private Locale locale;
    private EditorTabs tabs;

    @TempDir
    private Path directory;

    @BeforeEach
    void createTabs() throws Exception {
        this.locale = Locale.getDefault();
        Locale.setDefault(Locale.ROOT);
        this.tabs = onFx(() -> new EditorTabs(this.tasks, new DocumentReader(StandardCharsets.ISO_8859_1,
                LineSeparator.LF), new FileDialogs(new SettingsStore(InMemoryPreferences.root()).lastDirectories()),
                new ThemeManager(Theme.LIGHT)));
    }

    @AfterEach
    void stop() {
        this.tasks.close();
        Locale.setDefault(this.locale);
    }

    @Test
    void newFilesAreNumbered() throws Exception {
        final var names = onFx(() -> {
            this.tabs.newFile();
            final var second = this.tabs.newFile();
            this.tabs.newFile();
            await(this.tabs.close(second));
            this.tabs.newFile();
            return this.tabs.tabs().stream().map(tab -> tab.tab().getText()).toList();
        });
        assertEquals(List.of("Untitled-1", "Untitled-3", "Untitled-2"), names);
    }

    @Test
    void editsMarkTheTabUntilItIsSaved() throws Exception {
        final var file = Files.writeString(this.directory.resolve("notes.txt"), "one\r\ntwo\r\n");
        final var tab = open(file);
        assertEquals("one\ntwo\n", onFx(() -> tab.editor().text()));
        assertEquals("notes.txt", onFx(() -> tab.tab().getText()));
        assertEquals(file.toString(), onFx(() -> tab.tab().getTooltip().getText()));

        onFx(() -> tab.editor().area().appendText("three"));
        assertEquals("notes.txt ●", onFx(() -> tab.tab().getText()));
        assertTrue(save(tab));
        assertEquals("notes.txt", onFx(() -> tab.tab().getText()));
        assertEquals("one\r\ntwo\r\nthree", Files.readString(file), "the line separator of the file is kept");
    }

    @Test
    void anOpenFileIsSelectedInsteadOfOpenedAgain() throws Exception {
        final var file = Files.writeString(this.directory.resolve("a.txt"), "a");
        open(file);
        onFx(this.tabs::newFile);
        open(file);
        assertEquals(2, onFx(() -> this.tabs.tabs().size()));
        assertEquals("a.txt", onFx(() -> this.tabs.selectedProperty().get().name()));
    }

    @Test
    void closingAnUnmodifiedDocumentAsksNothing() throws Exception {
        final var tab = open(Files.writeString(this.directory.resolve("a.txt"), "a"));
        assertTrue(onFx(() -> await(this.tabs.closeAll())));
        assertFalse(onFx(() -> this.tabs.tabs().contains(tab)));
    }

    private EditorTab open(final Path file) throws Exception {
        onFx(() -> {
            this.tabs.open(List.of(file));
            return null;
        });
        // the file is read in the background; wait until its tab is selected
        for (var i = 0; i < 100; i++) {
            final var tab = onFx(() -> this.tabs.selectedProperty().get());
            if (tab != null && tab.document().isFile(file)) {
                return tab;
            }
            Thread.sleep(50);
        }
        throw new AssertionError("not opened: " + file);
    }

    private boolean save(final EditorTab tab) throws Exception {
        final var saved = new CompletableFuture<Boolean>();
        Platform.runLater(() -> this.tabs.save(tab).whenComplete((result, error) -> {
            if (error != null) {
                saved.completeExceptionally(error);
            } else {
                saved.complete(result);
            }
        }));
        return await(saved);
    }
}
