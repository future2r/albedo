package name.ulbricht.albedo.core.edit;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import name.ulbricht.albedo.core.edit.Indentation.Insertion;
import name.ulbricht.albedo.spi.Continuer.Continuation;
import name.ulbricht.albedo.spi.EditingRules;
import name.ulbricht.albedo.spi.EditingRules.BracketPair;
import name.ulbricht.albedo.spi.IndentRule;

import org.junit.jupiter.api.Test;

final class IndentationTest {

    private static final EditingRules RULES = EditingRules.NONE.withBrackets("  ", new BracketPair('{', '}'));

    @Test
    void aNewLineKeepsTheIndentationAndGoesDeeperAfterAnOpening() {
        assertEquals(new Insertion("\n    ", 5), newLine("    a", "", RULES));
        assertEquals(new Insertion("\n    ", 5), newLine("  x {", "", RULES));
        assertEquals(new Insertion("\n    \n  ", 5), newLine("  x {", "}", RULES),
                "the closing bracket goes below");
        assertEquals(new Insertion("\n", 1), newLine("x {", "", EditingRules.NONE));
    }

    @Test
    void linesMoveByOneLevel() {
        final var lines = List.of("a", "", "\tb", " c");
        assertEquals(List.of("  a", "", "  \tb", "   c"), Indentation.shift(lines, "  ", 4, false));
        assertEquals(List.of("a", "", "b", "c"), Indentation.shift(lines, "  ", 4, true));
    }

    @Test
    void withTabsALevelOfSpacesIsAsWideAsATab() {
        final var lines = List.of("\t\ta", "\t  b", "        c", "  d", "  \te", "f");
        assertEquals(List.of("\ta", "  b", "    c", "d", "\te", "f"), Indentation.shift(lines, "\t", 4, true));
        assertEquals("     c", Indentation.shift(lines, "\t", 3, true).get(2));
        final var tabs = RULES.withIndent(IndentRule.keep("\t"));
        assertEquals(Optional.of("    "), Indentation.closing("        ", '}', tabs, 4));
        assertEquals(Optional.of("\t"), Indentation.closing("\t\t", '}', tabs, 4));
    }

    @Test
    void aClosingBracketOnAnEmptyLineMovesItBack() {
        assertEquals(Optional.of("  "), Indentation.closing("    ", '}', RULES, 4));
        assertEquals(Optional.empty(), Indentation.closing("  x", '}', RULES, 4));
        assertEquals(Optional.empty(), Indentation.closing("    ", ')', RULES, 4));
        assertEquals(Optional.empty(), Indentation.closing("", '}', RULES, 4));
    }

    @Test
    void aContinuerComesFirstAndMayReplaceTheLine() {
        final var items = RULES.withContinuer((before, _) -> before.startsWith("* ")
                ? Optional.of(before.length() == 2 ? Continuation.replace("") : Continuation.next("* "))
                : Optional.empty());
        assertEquals(new Insertion("\n* ", 3), newLine("* a", "", items));
        assertEquals(new Insertion("", 0, 2), newLine("* ", "", items), "an empty item ends the list");
        assertEquals(new Insertion("\n    ", 5), newLine("  x {", "", items), "otherwise as before");
        assertEquals(new Insertion("\n  \n", 3), newLine("* {", "}", items), "a pair comes first");
        assertEquals(new Insertion("\n", 1), Indentation.newLine("* a", "", () -> "* a", items, true),
                "not in literal code");
        final var broken = RULES.withContinuer((_, _) -> {
            throw new IllegalStateException("broken continuer (expected by the test)");
        });
        assertEquals(new Insertion("\n  ", 3), newLine("  a", "", broken), "a failure continues nothing");
    }

    @Test
    void aRuleThatOpensOnABlankLineIndentsWithoutBrackets() {
        final var always = EditingRules.NONE.withIndent(new IndentRule("  ", _ -> true));
        assertEquals(new Insertion("\n  ", 3), newLine("", "}", always));
    }

    @Test
    void aLanguageMayFindTheIndentationOfANewLineItself() {
        final var seen = new ArrayList<String>();
        final var own = EditingRules.NONE.withBrackets("  ", new BracketPair('{', '}'))
                .withIndent(new IndentRule("  ", _ -> true).withNext((head, unit) -> {
                    seen.add(head + "|" + unit);
                    return head.endsWith("deep") ? "      " : head.endsWith("bad") ? "x" : "";
                }));
        assertEquals(new Insertion("\n      ", 7),
                Indentation.newLine("  deep", "", () -> "a\n  deep", own, false));
        assertEquals(List.of("a\n  deep|  "), seen, "the text up to the caret and the unit");
        assertEquals(new Insertion("\n", 1), newLine("  x", "", own), "also back");
        assertEquals(new Insertion("\n    ", 5), Indentation.newLine("  bad", "", () -> "bad", own, false),
                "not only white space: opens decides");
        assertEquals(new Insertion("\n      \n  ", 7),
                Indentation.newLine("  {", "}", () -> "deep", own, false),
                "the closing bracket goes below");
        assertEquals(new Insertion("\n    ", 5), newLine("  x", "", RULES.withIndent(
                new IndentRule("  ", _ -> true).withNext((_, _) -> {
                    throw new IllegalStateException();
                }))), "a failing language leaves it to opens");
    }

    private static Insertion newLine(final String before, final String after, final EditingRules rules) {
        return Indentation.newLine(before, after, () -> before, rules, false);
    }
}
