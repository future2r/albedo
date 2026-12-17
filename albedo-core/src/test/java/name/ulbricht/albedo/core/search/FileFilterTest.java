package name.ulbricht.albedo.core.search;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;

import org.junit.jupiter.api.Test;

final class FileFilterTest {

    @Test
    void globsAreSplitAtCommasOutsideBracesAndBrackets() {
        assertEquals(List.of("*.json", "docs/**", "*.{xml,xsd}", "[a,b].txt"),
                FileFilter.split(" *.json,docs/** , *.{xml,xsd},[a,b].txt,, "));
        assertEquals(List.of(), FileFilter.split("  "));
        assertEquals(List.of("a\\,b"), FileFilter.split("a\\,b"), "an escaped comma separates nothing");
    }

    @Test
    void withoutGlobsEveryFileIsTaken() {
        assertTrue(FileFilter.ALL.acceptsFile("a/b/c.txt"));
        assertTrue(FileFilter.ALL.acceptsFolder("a/b"));
    }

    @Test
    void aGlobWithoutSlashMatchesANameInAnyFolder() {
        final var filter = FileFilter.of("*.json", "target");
        assertTrue(filter.acceptsFile("settings.json"));
        assertTrue(filter.acceptsFile("deep/down/settings.json"));
        assertFalse(filter.acceptsFile("notes.txt"));
        assertFalse(filter.acceptsFolder("target"));
        assertFalse(filter.acceptsFolder("module/target"), "excluded in every folder");
        assertTrue(filter.acceptsFolder("targets"));
    }

    @Test
    void aGlobWithSlashMatchesFromTheFolderOn() {
        final var filter = FileFilter.of("", "docs/**, src/*.tmp");
        assertFalse(filter.acceptsFolder("docs"), "the folder itself is left out");
        assertFalse(filter.acceptsFile("docs/a/b.md"));
        assertTrue(filter.acceptsFolder("module/docs"));
        assertFalse(filter.acceptsFile("src/x.tmp"));
        assertTrue(filter.acceptsFile("src/deeper/x.tmp"));
    }

    @Test
    void twoStarsBeforeANameMatchAlsoInTheFolderItself() {
        final var filter = FileFilter.of("src/**/*.java", "**/build/**");
        assertTrue(filter.acceptsFile("src/Main.java"));
        assertTrue(filter.acceptsFile("src/deep/down/Main.java"));
        assertFalse(filter.acceptsFolder("build"));
        assertFalse(filter.acceptsFolder("module/build"));
    }

    @Test
    void filtersWithTheSameGlobsAreEqual() {
        assertEquals(FileFilter.of("", "target, node_modules"), FileFilter.of(" ", "target,node_modules"));
        assertEquals(FileFilter.of("", "a").hashCode(), FileFilter.of("", " a ").hashCode());
        assertFalse(FileFilter.of("", "a").equals(FileFilter.of("a", "")));
        assertFalse(FileFilter.of("", "a, b").equals(FileFilter.of("", "b, a")));
    }

    @Test
    void excludingWinsOverIncluding() {
        final var filter = FileFilter.of("*.txt", "secret.txt");
        assertTrue(filter.acceptsFile("notes.txt"));
        assertFalse(filter.acceptsFile("a/secret.txt"));
    }
}
