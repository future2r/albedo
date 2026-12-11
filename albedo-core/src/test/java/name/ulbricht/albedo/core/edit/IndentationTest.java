package name.ulbricht.albedo.core.edit;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;
import java.util.Optional;

import name.ulbricht.albedo.core.edit.Indentation.Insertion;
import name.ulbricht.albedo.spi.EditingRules;
import name.ulbricht.albedo.spi.EditingRules.BracketPair;
import name.ulbricht.albedo.spi.IndentRule;

import org.junit.jupiter.api.Test;

final class IndentationTest {

    private static final EditingRules RULES = EditingRules.NONE.withBrackets("  ", new BracketPair('{', '}'));

    @Test
    void aNewLineKeepsTheIndentationAndGoesDeeperAfterAnOpening() {
        assertEquals(new Insertion("\n    ", 5), Indentation.newLine("    a", "", RULES));
        assertEquals(new Insertion("\n    ", 5), Indentation.newLine("  x {", "", RULES));
        assertEquals(new Insertion("\n    \n  ", 5), Indentation.newLine("  x {", "}", RULES),
                "the closing bracket goes below");
        assertEquals(new Insertion("\n", 1), Indentation.newLine("x {", "", EditingRules.NONE));
    }

    @Test
    void linesMoveByOneLevel() {
        final var lines = List.of("a", "", "\tb", " c");
        assertEquals(List.of("  a", "", "  \tb", "   c"), Indentation.shift(lines, "  ", false));
        assertEquals(List.of("a", "", "b", "c"), Indentation.shift(lines, "  ", true));
    }

    @Test
    void aClosingBracketOnAnEmptyLineMovesItBack() {
        assertEquals(Optional.of("  "), Indentation.closing("    ", '}', RULES));
        assertEquals(Optional.empty(), Indentation.closing("  x", '}', RULES));
        assertEquals(Optional.empty(), Indentation.closing("    ", ')', RULES));
        assertEquals(Optional.empty(), Indentation.closing("", '}', RULES));
    }

    @Test
    void aRuleThatOpensOnABlankLineIndentsWithoutBrackets() {
        final var always = EditingRules.NONE.withIndent(new IndentRule("  ", _ -> true));
        assertEquals(new Insertion("\n  ", 3), Indentation.newLine("", "}", always));
    }
}
