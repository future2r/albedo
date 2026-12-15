package name.ulbricht.albedo.dialog;

import static name.ulbricht.albedo.FxTesting.await;
import static name.ulbricht.albedo.FxTesting.onFx;
import static org.junit.jupiter.api.Assertions.assertEquals;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Optional;

import name.ulbricht.albedo.core.settings.LastDirectories.Kind;
import name.ulbricht.albedo.core.settings.SettingsStore;
import name.ulbricht.albedo.core.task.TaskService;
import name.ulbricht.albedo.core.testing.InMemoryPreferences;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

final class FileDialogsTest {

    private final TaskService tasks = new TaskService();

    @TempDir
    private Path directory;

    @AfterEach
    void stop() {
        this.tasks.close();
    }

    @Test
    void theDirectoryIsLookedUpWithoutBlockingTheUserInterface() throws Exception {
        final var last = new SettingsStore(InMemoryPreferences.root()).lastDirectories();
        final var dialogs = new FileDialogs(last, this.tasks);
        final var gone = Optional.of(this.directory.resolve("gone"));
        // on the JavaFX thread the disk must not be read, which the test setup checks
        assertEquals(Optional.empty(), await(onFx(() -> dialogs.directory(Kind.FILE, gone))));
        last.remember(Kind.FILE, this.directory);
        assertEquals(Optional.of(this.directory), await(onFx(() -> dialogs.directory(Kind.FILE, gone))));
        final var current = Optional.of(Files.createDirectory(this.directory.resolve("current")));
        assertEquals(current, await(onFx(() -> dialogs.directory(Kind.FILE, current))), "the directory of the file");
    }
}
