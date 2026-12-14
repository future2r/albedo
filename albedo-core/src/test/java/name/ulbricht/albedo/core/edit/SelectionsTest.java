package name.ulbricht.albedo.core.edit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import name.ulbricht.albedo.core.edit.Selections.Range;
import name.ulbricht.albedo.spi.EditingRules.BracketPair;
import name.ulbricht.albedo.spi.Token;
import name.ulbricht.albedo.spi.TokenType;

import org.junit.jupiter.api.Test;

final class SelectionsTest {

    private static final List<BracketPair> PAIRS = List.of(new BracketPair('(', ')'), new BracketPair('[', ']'));
    private static final List<String> LINES = List.of("call(first, \"a b\", [x_1])", "next");

    @Test
    void growsFromTheWordToTheBracketsToTheLineToAll() {
        assertEquals(List.of(new Range(0, 5, 0, 10), new Range(0, 5, 0, 24), new Range(0, 4, 0, 25),
                new Range(0, 0, 0, 25), new Range(0, 0, 1, 4)), steps(LINES, new Range(0, 7, 0, 7)));
    }

    @Test
    void aTokenComesBetweenTheWordAndTheBrackets() {
        assertEquals(List.of(new Range(0, 13, 0, 14), new Range(0, 12, 0, 17), new Range(0, 5, 0, 24)),
                steps(LINES, new Range(0, 14, 0, 14)).subList(0, 3));
    }

    @Test
    void bracketsAroundOnlyTheWordAreTakenWithTheirContent() {
        assertEquals(List.of(new Range(0, 20, 0, 23), new Range(0, 19, 0, 24), new Range(0, 5, 0, 24)),
                steps(LINES, new Range(0, 21, 0, 21)).subList(0, 3));
    }

    @Test
    void aLineInsideBracketsComesBeforeTheirContent() {
        final var lines = List.of("[", "  a", "]");
        assertEquals(List.of(new Range(1, 0, 1, 3), new Range(0, 1, 2, 0), new Range(0, 0, 2, 1)),
                steps(lines, new Range(1, 2, 1, 3)));
    }

    @Test
    void aRangeEndsNotBeforeItsStart() {
        assertTrue(new Range(0, 1, 2, 0).encloses(new Range(1, 0, 1, 5)));
        assertFalse(new Range(0, 1, 2, 0).encloses(new Range(0, 0, 1, 0)));
        assertThrows(IllegalArgumentException.class, () -> new Range(1, 0, 0, 5));
        assertThrows(IllegalArgumentException.class, () -> new Range(0, 3, 0, 2));
    }

    /// Expands a selection again and again until it holds all of the text.
    private static List<Range> steps(final List<String> lines, final Range start) {
        final var steps = new ArrayList<Range>();
        var selection = Optional.of(start);
        while (true) {
            selection = Selections.expand(lines::get, lines.size(), selection.get(),
                    line -> line == 0 ? List.of(new Token(12, 5, TokenType.STRING)) : List.of(), PAIRS,
                    Brackets.Position.ALL);
            if (selection.isEmpty()) {
                return steps;
            }
            steps.add(selection.get());
        }
    }

    @Test
    void aCaretTakesTheTokenAfterIt() {
        final var line = List.of("[\"a\", \"b\"]");
        final var steps = new ArrayList<Range>();
        var selection = new Range(0, 4, 0, 4);
        for (var step = 0; step < 2; step++) {
            selection = Selections.expand(line::get, 1, selection,
                    _ -> List.of(new Token(1, 3, TokenType.STRING), new Token(4, 1, TokenType.PUNCTUATION),
                            new Token(6, 3, TokenType.STRING)), PAIRS, Brackets.Position.ALL).orElseThrow();
            steps.add(selection);
        }
        assertEquals(List.of(new Range(0, 4, 0, 5), new Range(0, 1, 0, 9)), steps,
                "the comma after the caret, not the string before it");
    }
}
