package name.ulbricht.albedo.core.workspace;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Set;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

final class FoldersTest {

    @TempDir
    private Path directory;

    @Test
    void listsFilesAndFoldersButNotWhatIsInThem() throws IOException {
        final var file = Files.writeString(this.directory.resolve("a.txt"), "a");
        final var folder = Files.createDirectory(this.directory.resolve("folder"));
        Files.writeString(folder.resolve("b.txt"), "b");
        assertEquals(Set.of(file, folder), Set.copyOf(Folders.children(this.directory)));
    }

    @Test
    void aFolderThatIsGoneCannotBeListed() {
        assertThrows(IOException.class, () -> Folders.children(this.directory.resolve("gone")));
    }
}
