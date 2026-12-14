package name.ulbricht.albedo.compare;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;
import java.util.Map;

import name.ulbricht.albedo.compare.Comparison.Kind;
import name.ulbricht.albedo.core.diff.Hunk;
import name.ulbricht.albedo.editor.Difference;

import org.junit.jupiter.api.Test;

final class ComparisonTest {

    private static final List<String> DISK = List.of("same", "old value", "gone", "end");
    private static final List<String> DOCUMENT = List.of("same", "new value", "end", "added");

    @Test
    void linesGetTheKindOfTheirBlock() {
        final var comparison = Comparison.of(DISK, DOCUMENT);
        assertEquals(List.of(new Hunk(1, 3, 1, 2), new Hunk(4, 4, 3, 4)), comparison.hunks());
        assertEquals(Map.of(1, Kind.CHANGED, 2, Kind.CHANGED), comparison.diskLines());
        assertEquals(Map.of(1, Kind.CHANGED, 3, Kind.ADDED), comparison.documentLines());
        assertEquals(4, comparison.diskSize());
        assertEquals(4, comparison.documentSize());
        assertEquals(Map.of(1, Kind.REMOVED), Comparison.of(List.of("a", "b"), List.of("a")).diskLines());
    }

    @Test
    void charactersAreComparedInPairsOfLines() {
        final var comparison = Comparison.of(DISK, DOCUMENT);
        // "old value" against "new value" in the first pair; "gone" has no partner and is a removed line as a whole
        assertEquals(List.of(new Difference(1, 0, 3)), comparison.diskCharacters());
        assertEquals(List.of(new Difference(1, 0, 3)), comparison.documentCharacters());
    }

    @Test
    void linesCorrespondAcrossTheBlocks() {
        final var comparison = Comparison.of(DISK, DOCUMENT);
        assertEquals(0, comparison.toDocument(0));
        assertEquals(1, comparison.toDocument(1));
        assertEquals(1, comparison.toDocument(2), "the block has one line in the document");
        assertEquals(2, comparison.toDocument(3));
        assertEquals(3, comparison.toDisk(2));
        assertEquals(4, comparison.toDisk(3), "an added line corresponds to where it would be");
        assertEquals(0, Comparison.NONE.toDisk(0));
    }
}
