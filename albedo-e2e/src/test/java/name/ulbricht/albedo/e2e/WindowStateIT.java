package name.ulbricht.albedo.e2e;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Optional;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import name.ulbricht.albedo.core.settings.SettingsStore;
import name.ulbricht.albedo.core.settings.WindowBounds;

/// The window is maximized without having been moved or resized before.
final class WindowStateIT {

    @TempDir
    private Path folder;

    @Test
    void aMaximizedWindowIsRememberedWithItsNormalBounds() throws Exception {
        final var file = Files.writeString(this.folder.resolve("notes.txt"), "one\n");
        SettingsStore.user().windowBounds(new WindowBounds(50, 60, 700, 500, false));
        final var albedo = RunningAlbedo.start(this.folder, file);
        albedo.awaitDocument("notes.txt");

        albedo.maximize();
        albedo.exit();

        assertEquals(Optional.of(new WindowBounds(50, 60, 700, 500, true)), SettingsStore.user().windowBounds());
    }
}
