package name.ulbricht.albedo.core.settings;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Optional;

import name.ulbricht.albedo.core.settings.LastDirectories.Kind;
import name.ulbricht.albedo.core.testing.InMemoryPreferences;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

final class LastDirectoriesTest {

    private final InMemoryPreferences node = InMemoryPreferences.root();
    private final LastDirectories directories = new SettingsStore(this.node).lastDirectories();

    @TempDir
    private Path directory;

    @Test
    void eachKindKeepsItsDirectory() {
        assertEquals(Optional.empty(), this.directories.get(Kind.FILE));
        this.directories.remember(Kind.FILE, this.directory);
        assertEquals(Optional.of(this.directory), new SettingsStore(this.node).lastDirectories().get(Kind.FILE));
        assertEquals(Optional.empty(), this.directories.get(Kind.FOLDER));
        assertEquals(this.directory.toString(), this.node.node("files").get("file", null));
    }

    @Test
    void aDirectoryThatIsGoneIsForgotten() throws IOException {
        final var gone = Files.createDirectory(this.directory.resolve("gone"));
        this.directories.remember(Kind.FOLDER, gone);
        Files.delete(gone);
        assertEquals(Optional.empty(), this.directories.get(Kind.FOLDER));
    }
}
