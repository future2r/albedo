package name.ulbricht.albedo.search;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;

import name.ulbricht.albedo.core.edit.Search.Match;
import name.ulbricht.albedo.search.Excerpt.Piece;

import org.junit.jupiter.api.Test;

final class ExcerptTest {

    @Test
    void theMatchesArePiecesOfTheirOwn() {
        assertEquals(List.of(new Piece("a ", false), new Piece("tree", true), new Piece(" and ", false),
                new Piece("tree", true)),
                Excerpt.of("    a tree and tree", List.of(new Match(0, 6, 10), new Match(0, 15, 19))),
                "white space at the start is left out");
    }

    @Test
    void aMatchInTheWhiteSpaceAtTheStartKeepsIt() {
        assertEquals(List.of(new Piece("  ", true), new Piece("  a", false)),
                Excerpt.of("    a", List.of(new Match(0, 0, 2))));
        assertEquals(List.of(new Piece("  ", true), new Piece("a", false)),
                Excerpt.of("   a", List.of(new Match(0, 1, 3))));
    }

    @Test
    void aLongLineIsCutAroundItsFirstMatch() {
        final var line = "x".repeat(100) + "tree" + "y".repeat(300);
        final var pieces = Excerpt.of(line, List.of(new Match(0, 100, 104)));
        assertEquals(new Piece("…", false), pieces.getFirst());
        assertEquals(new Piece("x".repeat(Excerpt.BEFORE), false), pieces.get(1));
        assertEquals(new Piece("tree", true), pieces.get(2));
        assertEquals(new Piece("…", false), pieces.getLast());
        assertEquals(Excerpt.LENGTH, pieces.stream().skip(1).limit(pieces.size() - 2)
                .mapToInt(piece -> piece.text().length()).sum());
    }

    @Test
    void aMatchBeyondTheCutIsLeftOut() {
        final var line = "tree" + "z".repeat(300) + "tree";
        final var pieces = Excerpt.of(line, List.of(new Match(0, 0, 4), new Match(0, 304, 308)));
        assertEquals(1, pieces.stream().filter(Piece::match).count());
    }
}
