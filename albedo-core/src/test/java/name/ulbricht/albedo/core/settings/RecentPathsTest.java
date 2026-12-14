package name.ulbricht.albedo.core.settings;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.nio.file.Path;
import java.util.List;
import java.util.prefs.Preferences;
import java.util.stream.IntStream;

import name.ulbricht.albedo.core.testing.InMemoryPreferences;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

final class RecentPathsTest {

    private final InMemoryPreferences node = InMemoryPreferences.root();
    private final RecentPaths files = new SettingsStore(this.node).recentFiles();

    @TempDir
    private Path directory;

    @Test
    void theMostRecentComesFirst() {
        final var a = this.directory.resolve("a.txt");
        final var b = this.directory.resolve("b.txt");
        this.files.add(a);
        this.files.add(b);
        assertEquals(List.of(b, a), this.files.paths());
        assertEquals(List.of(b, a), new SettingsStore(this.node).recentFiles().paths());
    }

    @Test
    void aPathTooLongForThePreferencesIsLeftOut() {
        final var a = this.directory.resolve("a.txt");
        final var tooLong = this.directory.resolve("x".repeat(Preferences.MAX_VALUE_LENGTH));
        this.files.add(a);
        this.files.add(tooLong);
        assertEquals(List.of(a), this.files.paths());
    }

    @Test
    void aPathUsedAgainMovesToTheTop() {
        final var a = this.directory.resolve("a.txt");
        final var b = this.directory.resolve("b.txt");
        this.files.add(a);
        this.files.add(b);
        this.files.add(this.directory.resolve("sub").resolve("..").resolve("a.txt"));
        assertEquals(List.of(a, b), this.files.paths());
    }

    @Test
    void theListKeepsTheLimit() {
        final var paths = IntStream.range(0, RecentPaths.LIMIT + 3)
                .mapToObj(i -> this.directory.resolve(i + ".txt")).toList();
        paths.forEach(this.files::add);
        assertEquals(paths.reversed().subList(0, RecentPaths.LIMIT), this.files.paths());
        assertNull(this.node.node("recent").node("files").get(String.valueOf(RecentPaths.LIMIT), null));
    }

    @Test
    void filesAndFoldersAreKeptApart() {
        final var store = new SettingsStore(this.node);
        store.recentFolders().add(this.directory);
        assertEquals(List.of(), store.recentFiles().paths());
        assertEquals(List.of(this.directory), store.recentFolders().paths());
    }

    @Test
    void aRenamedFileIsFollowed() {
        final var a = this.directory.resolve("a.txt");
        final var b = this.directory.resolve("b.txt");
        this.files.add(a);
        this.files.add(b);
        this.files.moved(a, this.directory.resolve("c.txt"));
        assertEquals(List.of(b, this.directory.resolve("c.txt")), this.files.paths());
    }

    @Test
    void theFilesOfARenamedFolderAreFollowed() {
        final var folder = this.directory.resolve("old");
        final var other = this.directory.resolve("older.txt");
        this.files.add(other);
        this.files.add(folder.resolve("deep").resolve("a.txt"));
        this.files.moved(folder, this.directory.resolve("new"));
        assertEquals(List.of(this.directory.resolve("new").resolve("deep").resolve("a.txt"), other),
                this.files.paths());
    }

    @Test
    void aRenameOntoAPathInTheListKeepsItOnce() {
        final var a = this.directory.resolve("a.txt");
        final var b = this.directory.resolve("b.txt");
        this.files.add(a);
        this.files.add(b);
        this.files.moved(b, a);
        assertEquals(List.of(a), this.files.paths());
    }

    @Test
    void aDeletedFolderTakesItsFilesAlong() {
        final var folder = this.directory.resolve("gone");
        final var kept = this.directory.resolve("kept.txt");
        this.files.add(folder.resolve("a.txt"));
        this.files.add(kept);
        this.files.add(folder);
        this.files.removed(folder);
        assertEquals(List.of(kept), this.files.paths());
    }

    @Test
    void removeTakesOnlyThePathItself() {
        final var folder = this.directory.resolve("folder");
        final var inside = folder.resolve("a.txt");
        this.files.add(inside);
        this.files.add(folder);
        this.files.remove(folder);
        assertEquals(List.of(inside), this.files.paths());
    }

    @Test
    void clearRemovesEverything() {
        this.files.add(this.directory.resolve("a.txt"));
        this.files.clear();
        assertEquals(List.of(), this.files.paths());
    }

    @Test
    void storedValuesAreReadOnceAndUpToAGap() {
        final var a = this.directory.resolve("a.txt");
        final var stored = this.node.node("recent").node("files");
        stored.put("0", a.toString());
        stored.put("1", a.toString());
        // the list ends at the first missing key
        stored.put("3", this.directory.resolve("b.txt").toString());
        assertEquals(List.of(a), this.files.paths());
    }
}
