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
}
