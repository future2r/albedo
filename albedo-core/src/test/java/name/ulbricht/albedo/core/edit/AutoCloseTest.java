package name.ulbricht.albedo.core.edit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Optional;

import name.ulbricht.albedo.core.edit.AutoClose.Closers;
import name.ulbricht.albedo.core.edit.AutoClose.Completed;
import name.ulbricht.albedo.core.edit.AutoClose.Edit;
import name.ulbricht.albedo.spi.Completer;
import name.ulbricht.albedo.spi.EditingRules;
import name.ulbricht.albedo.spi.EditingRules.BracketPair;

import org.junit.jupiter.api.Test;

final class AutoCloseTest {

    private static final EditingRules RULES = EditingRules.NONE
            .withBrackets("  ", new BracketPair('{', '}'), new BracketPair('(', ')')).withQuotes("\"");

    @Test
    void anOpeningBracketOrAQuoteGetsItsPartner() {
        assertEquals(Optional.of(new Edit(0, "{}", 1, "}")), AutoClose.typed("a ", "", '{', RULES, true, ""));
        assertEquals(Optional.of(new Edit(0, "\"\"", 1, "\")")), AutoClose.typed("(", ")", '"', RULES, true, ")"),
                "the new partner comes before the ones inserted earlier");
        assertEquals(Optional.of(new Edit(0, "()", 1, ")")), AutoClose.typed("", ", x", '(', RULES, true, ""));
    }

    @Test
    void aPartnerIsInsertedOnlyWhereItHelps() {
        final var values = RULES.withQuotes("\"", before -> before.endsWith("="));
        assertEquals(Optional.of(new Edit(0, "\"\"", 1, "\"")), AutoClose.typed("x=", "", '"', values, true, ""));
        assertEquals(Optional.empty(), AutoClose.typed("x ", "", '"', values, true, ""), "not where the language says");
        assertEquals(Optional.empty(), AutoClose.typed("", "x", '(', RULES, true, ""), "before a word");
        assertEquals(Optional.empty(), AutoClose.typed("", "", '(', RULES, false, ""), "in a string or comment");
        assertEquals(Optional.empty(), AutoClose.typed("don", "", '"', RULES, true, ""), "after a letter");
        assertEquals(Optional.empty(), AutoClose.typed("", "", 'x', RULES, true, ""));
        assertEquals(Optional.empty(), AutoClose.typed("", "", '[', RULES, true, ""), "not a bracket here");
    }

    @Test
    void anInsertedPartnerIsTypedOver() {
        assertEquals(Optional.of(new Edit(1, ")", 1, "")), AutoClose.typed("(a", ")", ')', RULES, true, ")"));
        assertEquals(Optional.of(new Edit(1, "\"", 1, ")")), AutoClose.typed("(\"a", "\")", '"', RULES, false,
                "\")"));
        assertEquals(Optional.empty(), AutoClose.typed("(a", ")", ')', RULES, true, ""),
                "a bracket the user typed stays");
    }

    @Test
    void theInsertedPartnersCountWhileTheyFollowTheCaret() {
        final var closers = new Edit(0, "()", 1, ")").closersAfter(3, " x");
        assertEquals(new Closers(3, ")", 2), closers);
        assertEquals(")", closers.at(3, ") x"));
        assertEquals("", closers.at(2, ") x"), "another line");
        assertEquals("", closers.at(3, " x"), "the caret moved on");
        assertEquals("", closers.at(3, "a) x"), "the caret moved back");
        assertEquals("", Closers.NONE.at(0, ""));
    }

    @Test
    void backspaceBetweenABracketAndItsInsertedPartnerDeletesBoth() {
        assertTrue(AutoClose.deletesPair("x(", ")", RULES, ")"));
        assertTrue(AutoClose.deletesPair("\"", "\")", RULES, "\")"));
        assertFalse(AutoClose.deletesPair("x(", ")", RULES, ""), "a bracket the user typed stays");
        assertFalse(AutoClose.deletesPair("\"a\"", "\"b\"", RULES, ""), "two strings next to each other");
        assertFalse(AutoClose.deletesPair("x(", "a)", RULES, ""));
        assertFalse(AutoClose.deletesPair("", ")", RULES, ")"));
        assertFalse(AutoClose.deletesPair("{", ")", RULES, ")"), "not its partner");
    }

    @Test
    void aTriggerAsksTheLanguageForACompletion() {
        final var rules = RULES.withCompletion("</", (lines, line, column) -> Optional.of(new Completer.Result(
                lines.apply(line - 1) + "|" + lines.apply(line).substring(0, column), Optional.of(" "))));
        final var text = List.of("<a>", "x<");
        assertEquals(Optional.of(new Completed("x</", "<a>|x</")), AutoClose.complete(text::get, 1, "x<", "", '/',
                rules), "the line keeps its start before other text");
        assertEquals(Optional.of(new Completed(" </", "<a>|      </")), AutoClose.complete(text::get, 1, "      <",
                "", '/', rules), "a line of its own gets the indentation the completion asks for");
        final var keep = RULES.withCompletion("</", (_, _, _) -> Optional.of(Completer.Result.of("a>")));
        assertEquals(Optional.of(new Completed("  </", "a>")), AutoClose.complete(text::get, 1, "  <", "", '/',
                keep));
        assertEquals(Optional.empty(), AutoClose.complete(text::get, 1, "x", "", '/', rules));
        assertEquals(Optional.empty(), AutoClose.complete(text::get, 1, "x<", "", '/', RULES));
    }

    @Test
    void aFailingCompletionCompletesNothing() {
        final var rules = RULES.withCompletion("/", (_, _, _) -> {
            throw new IllegalStateException("broken completion (expected by the test)");
        });
        assertEquals(Optional.empty(), AutoClose.complete(_ -> "", 0, "", "", '/', rules));
    }
}
