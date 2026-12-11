package name.ulbricht.albedo.core.workspace;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import name.ulbricht.albedo.core.workspace.Workspace.Entry;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

final class WorkspaceTest {

    @TempDir
    private Path directory;

    @Test
    void foldersComeFirstAndNamesIgnoreCase() throws Exception {
        Files.writeString(this.directory.resolve("b.txt"), "");
        Files.writeString(this.directory.resolve("A.txt"), "");
        Files.createDirectory(this.directory.resolve("zeta"));
        Files.createDirectory(this.directory.resolve("Alpha"));
        assertEquals(List.of(
                new Entry(this.directory.resolve("Alpha"), true),
                new Entry(this.directory.resolve("zeta"), true),
                new Entry(this.directory.resolve("A.txt"), false),
                new Entry(this.directory.resolve("b.txt"), false)), Workspace.list(this.directory));
    }

    @Test
    void aWorkspaceContainsWhatLiesBelowItsFolder() {
        final var workspace = new Workspace(this.directory.resolve("root").resolve("..").resolve("root"));
        assertEquals(this.directory.resolve("root").toAbsolutePath(), workspace.root());
        assertTrue(workspace.contains(this.directory.resolve("root").resolve("sub").resolve("a.txt")));
        assertFalse(workspace.contains(this.directory.resolve("rooted.txt")));
    }
}
