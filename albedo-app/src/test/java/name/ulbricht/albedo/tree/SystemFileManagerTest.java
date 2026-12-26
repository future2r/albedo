package name.ulbricht.albedo.tree;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

final class SystemFileManagerTest {

    @TempDir
    private Path directory;

    @Test
    void aDriveHasARecycleBinOnlyWithItsFolder() throws IOException {
        assertFalse(SystemFileManager.hasRecycleBin(this.directory));
        Files.createDirectory(this.directory.resolve("$Recycle.Bin"));
        assertTrue(SystemFileManager.hasRecycleBin(this.directory));
    }

    @Test
    void aNetworkShareHasNoRecycleBin() {
        Assumptions.assumeTrue(System.getProperty("os.name").startsWith("Windows"), "only Windows has such paths");
        final var share = Path.of("\\\\localhost\\" + this.directory.toAbsolutePath().getRoot().toString()
                .replace(":", "$"));
        Assumptions.assumeTrue(Files.isDirectory(share.resolve("$Recycle.Bin")), "the drive is not shared");
        assertTrue(WindowsDrives.isRemote(share));
        assertFalse(WindowsDrives.isRemote(this.directory.toAbsolutePath().getRoot()));
        assertFalse(SystemFileManager.hasRecycleBin(share));
    }

    @Test
    void aSymbolicLinkIsALinkAndItsTargetIsNot() throws IOException {
        final var file = Files.writeString(this.directory.resolve("file.txt"), "text");
        assertFalse(SystemFileManager.isLink(file));
        assertFalse(SystemFileManager.isLink(this.directory));
        final var link = this.directory.resolve("link.txt");
        try {
            Files.createSymbolicLink(link, file);
        } catch (final IOException | UnsupportedOperationException e) {
            Assumptions.abort("symbolic links cannot be created here: " + e);
        }
        assertTrue(SystemFileManager.isLink(link));
        assertFalse(new SystemFileManager().hasTrash(link));
    }

    @Test
    void aJunctionIsALinkAlsoWithoutItsTarget() throws Exception {
        Assumptions.assumeTrue(System.getProperty("os.name").startsWith("Windows"), "only Windows has junctions");
        final var target = Files.createDirectory(this.directory.resolve("target"));
        final var junction = this.directory.resolve("junction");
        assertEquals(0, new ProcessBuilder("cmd", "/c", "mklink", "/J", junction.toString(), target.toString())
                .redirectErrorStream(true).redirectOutput(ProcessBuilder.Redirect.DISCARD).start().waitFor());
        assertTrue(SystemFileManager.isLink(junction));
        Files.delete(target);
        assertFalse(new SystemFileManager().hasTrash(junction));
    }

    @Test
    void whatDoesNotExistHasNoTrash() {
        assertFalse(new SystemFileManager().hasTrash(this.directory.resolve("missing")));
    }

    @Test
    void explorerGetsThePathInQuotes() {
        // a comma ends an argument of Explorer
        final var path = Path.of("a,b", "c.txt");
        assertEquals(List.of("explorer.exe", "/select,", "\"" + path + "\""), SystemFileManager.explorer(path, true));
        assertEquals(List.of("explorer.exe", "\"" + path + "\""), SystemFileManager.explorer(path, false));
    }
}
