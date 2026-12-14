package name.ulbricht.albedo.spi;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.Test;

import name.ulbricht.albedo.spi.EditingRules.BracketPair;

final class EditingRulesTest {

    private static final Completer NOTHING = (_, _, _) -> Optional.empty();

    @Test
    void rulesMadeAsBeforeCloseNoQuotesAndCompleteNothing() {
        final var rules = new EditingRules(Optional.of("#"), Optional.empty(), List.of(), IndentRule.keep("\t"));
        assertEquals("", rules.quotes().characters());
        assertEquals(List.of(), rules.completions());
        assertEquals("", EditingRules.NONE.quotes().characters());
    }

    @Test
    void quotesAndCompletionsAreKeptByTheOtherChanges() {
        final var rules = EditingRules.NONE.withQuotes("\"'").withCompletion("</", NOTHING)
                .withBrackets("  ", new BracketPair('{', '}')).withLineComment("//").withBlockComment("/*", "*/")
                .withIndent(IndentRule.keep(" "));
        assertEquals("\"'", rules.quotes().characters());
        assertEquals(List.of("</"), rules.completions().stream().map(EditingRules.Completion::trigger).toList());
        assertEquals(2, rules.withCompletion("<!", NOTHING).completions().size());
    }

    @Test
    void aQuoteIsNoBracketNoSpaceAndNamedOnce() {
        final var brackets = EditingRules.NONE.withBrackets("  ", new BracketPair('(', ')'));
        assertThrows(IllegalArgumentException.class, () -> brackets.withQuotes(")"));
        assertThrows(IllegalArgumentException.class, () -> EditingRules.NONE.withQuotes(" "));
        assertThrows(IllegalArgumentException.class, () -> EditingRules.NONE.withQuotes("\"\""));
        assertThrows(IllegalArgumentException.class, () -> EditingRules.NONE.withCompletion("", NOTHING));
    }

    @Test
    void quotesCloseWhereTheLanguageSays() {
        assertTrue(EditingRules.NONE.withQuotes("\"").quotes().where().test("anything"));
        final var rules = EditingRules.NONE.withQuotes("'", before -> before.endsWith("="));
        assertTrue(rules.quotes().contains('\''));
        assertFalse(rules.quotes().contains('"'));
        assertTrue(rules.quotes().where().test("x="));
        assertFalse(rules.quotes().where().test("x"));
    }

    @Test
    void aContinuerIsKeptByTheOtherChangesAndHoldsNoLineBreak() {
        final Continuer items = (_, _) -> Optional.of(Continuer.Continuation.next("- "));
        final var rules = EditingRules.NONE.withContinuer(items).withLineComment("#").withQuotes("\"")
                .withBrackets("  ", new BracketPair('(', ')')).withIndent(IndentRule.keep(" "))
                .withCompletion("<", NOTHING).withBlockComment("<!--", "-->");
        assertEquals(Optional.of(items), rules.continuer());
        assertEquals(Optional.empty(), EditingRules.NONE.continuer());
        assertTrue(Continuer.Continuation.replace("").replace());
        assertThrows(IllegalArgumentException.class, () -> Continuer.Continuation.next("a\nb"));
    }

    @Test
    void aCompletionMovesALineOnlyToAnIndentation() {
        assertEquals(new Completer.Result("a>", Optional.empty()), Completer.Result.of("a>"));
        assertEquals(Optional.of(" \t"), new Completer.Result("a>", Optional.of(" \t")).indentation());
        assertThrows(IllegalArgumentException.class, () -> new Completer.Result("a>", Optional.of("x")));
    }
}
