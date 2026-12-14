package name.ulbricht.albedo.core.edit;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;
import java.util.Optional;

import name.ulbricht.albedo.core.edit.Brackets.Pair;
import name.ulbricht.albedo.core.edit.Brackets.Position;
import name.ulbricht.albedo.spi.EditingRules.BracketPair;

import org.junit.jupiter.api.Test;

final class BracketsTest {

    private static final List<BracketPair> PAIRS = List.of(new BracketPair('{', '}'), new BracketPair('[', ']'));
    private static final List<String> LINES = List.of("{ \"a\": [1, {", "  }], \"b\": \"}\"", "}");

    // the closing bracket in the string of line 1 does not count
    private static final Position CODE = (line, column) -> !(line == 1 && column == 12);

    @Test
    void findsThePartnerAcrossLinesAndNesting() {
        assertEquals(Optional.of(new Pair(0, 0, 2, 0)), match(0, 0, CODE), "the bracket at the caret");
        assertEquals(Optional.of(new Pair(0, 0, 2, 0)), match(0, 1, CODE), "the bracket before the caret");
        assertEquals(Optional.of(new Pair(1, 3, 0, 7)), match(1, 4, CODE));
        assertEquals(Optional.of(new Pair(0, 11, 1, 2)), match(0, 11, CODE));
        assertEquals(Optional.empty(), match(1, 0, CODE), "no bracket at the caret");
    }

    @Test
    void bracketsThatDoNotCountAreSkipped() {
        assertEquals(Optional.of(new Pair(2, 0, 0, 0)), match(2, 1, CODE));
        assertEquals(Optional.empty(), match(2, 1, Position.ALL), "the bracket in the string closes a pair");
    }

    private static Optional<Pair> match(final int line, final int column, final Position counts) {
        return Brackets.match(LINES::get, LINES.size(), PAIRS, line, column, counts);
    }

    @Test
    void findsTheInnermostPairAroundAPlace() {
        assertEquals(Optional.of(new Pair(0, 7, 1, 3)), enclosing(0, 9, CODE));
        assertEquals(Optional.of(new Pair(0, 11, 1, 2)), enclosing(0, 12, CODE), "right after the opening bracket");
        assertEquals(Optional.of(new Pair(0, 0, 2, 0)), enclosing(1, 5, CODE), "pairs closed before do not count");
        assertEquals(Optional.of(new Pair(0, 0, 2, 0)), enclosing(1, 14, CODE), "nor brackets in a string");
        assertEquals(Optional.empty(), enclosing(0, 0, CODE), "before the first bracket");
        assertEquals(Optional.empty(), Brackets.enclosing(LINES::get, LINES.size(), List.of(), 0, 9, CODE));
        final var typing = List.of("{", "  [1, 2", "}");
        assertEquals(Optional.of(new Pair(0, 0, 2, 0)), Brackets.enclosing(typing::get, typing.size(), PAIRS, 1, 7,
                Position.ALL), "a bracket without partner encloses nothing");
    }

    private static Optional<Pair> enclosing(final int line, final int column, final Position counts) {
        return Brackets.enclosing(LINES::get, LINES.size(), PAIRS, line, column, counts);
    }
}
