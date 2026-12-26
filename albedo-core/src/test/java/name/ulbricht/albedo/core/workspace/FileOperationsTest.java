package name.ulbricht.albedo.core.workspace;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

final class FileOperationsTest {

    @TempDir
    private Path directory;

    @Test
    void validNames() {
        for (final var name : List.of("notes.txt", ".gitignore", "a b", "Umlaut-\u00e4.json", "CONSOLE.txt")) {
            assertTrue(FileOperations.isValidName(name), name);
        }
        for (final var name : List.of("", " ", ".", "..", "a/b", "a\\b", " lead", "trail ", "dot.", "NUL", "con.txt")) {
            assertFalse(FileOperations.isValidName(name), name);
        }
    }

    @Test
    void createsFilesAndFoldersButReplacesNothing() throws IOException {
        final var file = FileOperations.createFile(this.directory, "new.txt");
        assertTrue(Files.isRegularFile(file));
        assertEquals(0, Files.size(file));
        final var folder = FileOperations.createDirectory(this.directory, "folder");
        assertTrue(Files.isDirectory(folder));
        Files.writeString(file, "kept");
        assertThrows(FileAlreadyExistsException.class, () -> FileOperations.createFile(this.directory, "new.txt"));
        assertEquals("kept", Files.readString(file));
        assertThrows(IllegalArgumentException.class, () -> FileOperations.createFile(this.directory, "../out.txt"));
    }

    @Test
    void renamesInItsFolder() throws IOException {
        final var file = Files.writeString(this.directory.resolve("old.txt"), "text");
        final var renamed = FileOperations.rename(file, "new.txt");
        assertEquals(this.directory.toAbsolutePath().normalize().resolve("new.txt"), renamed);
        assertEquals("text", Files.readString(renamed));
        assertFalse(Files.exists(file));

        Files.writeString(this.directory.resolve("other.txt"), "other");
        assertThrows(FileAlreadyExistsException.class, () -> FileOperations.rename(renamed, "other.txt"));
        assertEquals("text", Files.readString(renamed));

        final var cased = FileOperations.rename(renamed, "NEW.txt");
        assertEquals(List.of("NEW.txt", "other.txt"), names());
        assertEquals("text", Files.readString(cased));
    }

    @Test
    void theCaseOfALongNameCanBeChanged() throws IOException {
        final var file = Files.writeString(this.directory.resolve("x".repeat(250) + ".txt"), "text");
        final var renamed = FileOperations.rename(file, "X".repeat(250) + ".txt");
        assertEquals(List.of("X".repeat(250) + ".txt"), names());
        assertEquals("text", Files.readString(renamed));
    }

    @Test
    void aHardLinkIsAnotherFileForRenaming() throws IOException {
        final var file = Files.writeString(this.directory.resolve("file.txt"), "text");
        try {
            Files.createLink(this.directory.resolve("link.txt"), file);
        } catch (final IOException | UnsupportedOperationException e) {
            Assumptions.abort("hard links cannot be created here: " + e);
        }
        assertThrows(FileAlreadyExistsException.class, () -> FileOperations.rename(file, "link.txt"));
        assertEquals(List.of("file.txt", "link.txt"), names(), "no file is left under a name in between");
    }

    @Test
    void deletesAFolderWithEverythingInIt() throws IOException {
        final var folder = Files.createDirectories(this.directory.resolve("folder").resolve("inner"));
        Files.writeString(folder.resolve("file.txt"), "text");
        Files.writeString(this.directory.resolve("kept.txt"), "kept");
        FileOperations.delete(this.directory.resolve("folder"));
        assertEquals(List.of("kept.txt"), names());
    }

    @Test
    void deletesWhatIsReadOnly() throws IOException {
        Assumptions.assumeTrue(System.getProperty("os.name").startsWith("Windows"), "only Windows keeps such files");
        final var folder = Files.createDirectory(this.directory.resolve("folder"));
        final var inner = Files.writeString(folder.resolve("inner.txt"), "text");
        final var file = Files.writeString(this.directory.resolve("file.txt"), "text");
        for (final var path : List.of(inner, folder, file)) {
            Files.setAttribute(path, "dos:readonly", true);
        }
        FileOperations.delete(file);
        FileOperations.delete(folder);
        assertEquals(List.of(), names());
    }

    @Test
    void aJunctionIsDeletedAndItsTargetStays() throws Exception {
        Assumptions.assumeTrue(System.getProperty("os.name").startsWith("Windows"), "only Windows has junctions");
        final var kept = Files.writeString(Files.createDirectory(this.directory.resolve("target"))
                .resolve("kept.txt"), "kept");
        final var folder = Files.createDirectory(this.directory.resolve("folder"));
        for (final var junction : List.of(folder.resolve("inner"), this.directory.resolve("junction"))) {
            assertEquals(0, new ProcessBuilder("cmd", "/c", "mklink", "/J", junction.toString(),
                    kept.getParent().toString()).redirectErrorStream(true)
                    .redirectOutput(ProcessBuilder.Redirect.DISCARD).start().waitFor());
        }
        FileOperations.delete(folder);
        FileOperations.delete(this.directory.resolve("junction"));
        assertEquals(List.of("target"), names());
        assertEquals("kept", Files.readString(kept));
    }

    private List<String> names() throws IOException {
        try (var files = Files.list(this.directory)) {
            return files.map(path -> path.getFileName().toString()).sorted().toList();
        }
    }
}
