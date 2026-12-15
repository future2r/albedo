package name.ulbricht.albedo.core.search;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

final class FileIndexTest {

    private static final FileFilter FILTER = FileFilter.of("", FileFilter.DEFAULT_EXCLUDE);

    private final FileIndex index = new FileIndex();

    @TempDir
    private Path directory;
    private Path root;

    @BeforeEach
    void files() throws IOException {
        this.root = this.directory.toAbsolutePath().normalize();
        write("a.txt");
        write("src/Main.java");
        write("src/deep/Util.java");
        write(".hidden.txt");
        write(".git/config");
        write("target/Main.class");
    }

    @Test
    void theIndexHoldsTheFilesThatAreNeitherHiddenNorLeftOut() throws IOException {
        assertEquals(FileIndex.Snapshot.EMPTY, this.index.snapshot());
        this.index.rebuild(this.root, FILTER, _ -> { });
        assertEquals(List.of("a.txt", "src/Main.java", "src/deep/Util.java"), relatives());
        final var snapshot = this.index.snapshot();
        assertEquals(Optional.of(this.root), snapshot.root());
        assertTrue(snapshot.complete());
        assertFalse(snapshot.truncated());
        final var main = snapshot.entries().stream().filter(entry -> entry.relative().equals("src/Main.java"))
                .findFirst().orElseThrow();
        assertEquals(this.root.resolve("src/Main.java"), main.path());
        assertEquals(4, main.nameStart());
    }

    @Test
    void theIndexHoldsAtMostItsLimit() throws IOException {
        final var small = new FileIndex(2);
        small.rebuild(this.root, FILTER, _ -> { });
        assertEquals(2, small.snapshot().entries().size());
        assertTrue(small.snapshot().truncated());
    }

    @Test
    void anotherFilterBuildsAnew() throws IOException {
        this.index.rebuild(this.root, FILTER, _ -> { });
        this.index.rebuild(this.root, FileFilter.of("*.java", ""), _ -> { });
        assertEquals(List.of("src/Main.java", "src/deep/Util.java"), relatives(),
                "the class file is no java file");
    }

    @Test
    void changedFoldersAreListedAgain() throws IOException {
        this.index.rebuild(this.root, FILTER, _ -> { });
        Files.delete(this.root.resolve("src/Main.java"));
        write("src/Other.java");
        write("src/fresh/New.java");
        write("src/target/Built.class");
        write("b.txt");
        this.index.refresh(Set.of(this.root.resolve("src"), this.root.resolve("target"), this.root.resolve(".git"),
                this.root.getParent()));
        assertEquals(List.of("a.txt", "src/Other.java", "src/deep/Util.java", "src/fresh/New.java"), relatives(),
                "only the listed folders; excluded, hidden and outer folders are ignored");
        this.index.refresh(Set.of(this.root));
        assertTrue(relatives().contains("b.txt"));
        assertEquals(1, relatives().stream().filter("src/deep/Util.java"::equals).count(),
                "the files of folders it knew stay once");
    }

    @Test
    void aFolderThatIsGoneTakesItsFilesAlong() throws IOException {
        this.index.rebuild(this.root, FILTER, _ -> { });
        Files.delete(this.root.resolve("src/deep/Util.java"));
        Files.delete(this.root.resolve("src/deep"));
        this.index.refresh(Set.of(this.root.resolve("src/deep")));
        assertEquals(List.of("a.txt", "src/Main.java"), relatives());
    }

    @Test
    void renamedAndDeletedFilesFollowAtOnce() throws IOException {
        this.index.rebuild(this.root, FILTER, _ -> { });
        this.index.moved(this.root.resolve("src"), this.root.resolve("lib"));
        assertEquals(List.of("a.txt", "lib/Main.java", "lib/deep/Util.java"), relatives());
        this.index.moved(this.root.resolve("lib/deep"), this.root.resolve("target"));
        assertEquals(List.of("a.txt", "lib/Main.java"), relatives(), "now left out by the filter");
        this.index.moved(this.root.resolve("a.txt"), this.root.resolve(".a.txt"));
        assertEquals(List.of("lib/Main.java"), relatives(), "now hidden");
        this.index.deleted(this.root.resolve("lib"));
        assertEquals(List.of(), relatives());
    }

    @Test
    void aBuildTakesOverTheChangesMadeWhileItRuns() throws IOException {
        this.index.rebuild(this.root, FILTER, _ -> { });
        this.index.rebuild(this.root, FILTER, _ -> this.index.deleted(this.root.resolve("a.txt")));
        assertEquals(List.of("src/Main.java", "src/deep/Util.java"), relatives());
    }

    @Test
    void aBuildThatIsNoLongerTheLatestChangesNothing() throws IOException {
        this.index.rebuild(this.root, FILTER, _ -> this.index.clear());
        assertEquals(FileIndex.Snapshot.EMPTY, this.index.snapshot());
    }

    @Test
    void aBuildThatFailsLeavesTheIndexComplete() throws IOException {
        final var gone = this.root.resolve("gone");
        assertThrows(IOException.class, () -> this.index.rebuild(gone, FILTER, _ -> { }));
        assertEquals(new FileIndex.Snapshot(Optional.of(gone), List.of(), false, true), this.index.snapshot(),
                "no longer indexing");

        this.index.rebuild(this.root, FILTER, _ -> { });
        assertThrows(IllegalStateException.class, () -> this.index.rebuild(this.root, FILTER, _ -> {
            throw new IllegalStateException("stopped");
        }));
        assertTrue(this.index.snapshot().complete());
        assertEquals(List.of("a.txt", "src/Main.java", "src/deep/Util.java"), relatives(),
                "the files of the build before stay");
    }

    @Test
    void newFoldersFillTheIndexOnlyUpToItsLimit() throws IOException {
        final var small = new FileIndex(4);
        small.rebuild(this.root, FILTER, _ -> { });
        write("src/fresh/One.java");
        write("src/fresh/Two.java");
        small.refresh(Set.of(this.root.resolve("src")));
        assertEquals(4, small.snapshot().entries().size(), "one more file fits");

        final var full = new FileIndex(2);
        full.rebuild(this.root, FILTER, _ -> { });
        write("more/Three.java");
        full.refresh(Set.of(this.root));
        assertTrue(full.snapshot().entries().stream().noneMatch(entry -> entry.relative().startsWith("more/")),
                "a truncated index does not grow");
    }

    @Test
    void newFilesOfAFolderFillTheIndexOnlyUpToItsLimit() throws IOException {
        final var small = new FileIndex(4);
        small.rebuild(this.root, FILTER, _ -> { });
        assertFalse(small.snapshot().truncated());
        write("b.txt");
        write("c.txt");
        small.refresh(Set.of(this.root));
        assertEquals(4, small.snapshot().entries().size(), "one more file fits");
        assertTrue(small.snapshot().truncated(), "the index says that files are missing");
        assertTrue(small.snapshot().entries().stream().anyMatch(entry -> entry.relative().equals("a.txt")),
                "a file the index knows stays");

        final var folders = new FileIndex(5);
        folders.rebuild(this.root, FILTER, _ -> { });
        write("more/One.java");
        folders.refresh(Set.of(this.root));
        assertEquals(5, folders.snapshot().entries().size());
        assertTrue(folders.snapshot().truncated(), "a new folder has a file that does not fit");
    }

    @Test
    void aChangeDuringABuildKeepsTheLimit() throws IOException {
        final var small = new FileIndex(3);
        small.rebuild(this.root, FILTER, _ -> {
            try {
                write("b.txt");
                small.refresh(Set.of(this.root));
            } catch (final IOException e) {
                throw new UncheckedIOException(e);
            }
        });
        assertEquals(3, small.snapshot().entries().size());
        assertTrue(small.snapshot().truncated());
    }

    @Test
    void aLinkIsNoFileOfTheIndexWhenItIsBuiltAndWhenItsFolderIsListedAgain() throws IOException {
        final var outside = Files.createDirectories(this.directory.resolve("target/outside"));
        Files.writeString(outside.resolve("far.txt"), "far");
        try {
            Files.createSymbolicLink(this.root.resolve("link.txt"), this.root.resolve("a.txt"));
            Files.createSymbolicLink(this.root.resolve("linked"), outside);
        } catch (final IOException | UnsupportedOperationException e) {
            Assumptions.abort("symbolic links cannot be created here: " + e);
        }
        this.index.rebuild(this.root, FILTER, _ -> { });
        final var built = relatives();
        assertEquals(List.of("a.txt", "src/Main.java", "src/deep/Util.java"), built);
        this.index.refresh(Set.of(this.root, this.root.resolve("linked")));
        assertEquals(built, relatives());
    }

    @Test
    void withoutAFolderChangesAreIgnored() {
        this.index.refresh(Set.of(this.root));
        this.index.moved(this.root.resolve("a.txt"), this.root.resolve("b.txt"));
        this.index.deleted(this.root.resolve("a.txt"));
        assertEquals(FileIndex.Snapshot.EMPTY, this.index.snapshot());
    }

    private List<String> relatives() {
        return this.index.snapshot().entries().stream().map(FileIndex.Entry::relative).sorted().toList();
    }

    private void write(final String name) throws IOException {
        final var file = this.root.resolve(name);
        Files.createDirectories(file.getParent());
        Files.writeString(file, name);
    }
}
