package name.ulbricht.albedo.lang.json;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;

import java.time.Duration;
import java.util.List;
import java.util.Locale;

import name.ulbricht.albedo.spi.Diagnostic;
import name.ulbricht.albedo.spi.Fix;
import name.ulbricht.albedo.spi.Severity;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

final class JsonValidatorTest {

    private final JsonValidator json = new JsonValidator(false);
    private final JsonValidator jsonc = new JsonValidator(true);
    private Locale locale;

    @BeforeEach
    void english() {
        this.locale = Locale.getDefault();
        Locale.setDefault(Locale.ROOT);
    }

    @AfterEach
    void restore() {
        Locale.setDefault(this.locale);
    }

    @Test
    void aValidTextHasNoProblems() {
        assertEquals(List.of(), this.json.validate("{\"a\": [1, -2.5e3, \"\\u20AC\", {}], \"b\": {\"c\": null}}\n"));
        assertEquals(List.of(), this.json.validate("  \n"), "an empty file is not yet wrong");
        assertEquals(List.of(), this.jsonc.validate("// settings\n{\"a\": 1 /* one */}"));
        assertEquals(List.of(), this.json.validate("\"x\""), "any value may stand at the top");
        assertEquals(List.of(), this.json.validate(" 1\n"));
        assertEquals(List.of(), this.json.validate("null"));
    }

    @Test
    void aMalformedEscapeAtTheEndOfALineLeavesTheLineBreak() {
        assertEquals(List.of(new Diagnostic(1, 3, Severity.ERROR, "String without its closing quote"),
                new Diagnostic(3, 1, Severity.ERROR, "Malformed escape")),
                plain(this.json.validate("[\"a\\\n, \"b\"]")));
        assertEquals(List.of(new Diagnostic(1, 3, Severity.ERROR, "String without its closing quote"),
                new Diagnostic(3, 1, Severity.ERROR, "Malformed escape")),
                plain(this.json.validate("[\"a\\\r\n, \"b\"]")));
    }

    @Test
    void piecesWithMistakesAreAllReported() {
        assertEquals(List.of(
                new Diagnostic(7, 2, Severity.ERROR, "Malformed escape"),
                new Diagnostic(17, 2, Severity.ERROR, "Malformed number \"01\""),
                new Diagnostic(26, 4, Severity.ERROR, "Unknown word \"True\"; JSON knows true, false and null")),
                plain(this.json.validate("{\"a\": \"\\x\", \"b\": 01, \"c\": True}")));
    }

    @Test
    void theFirstErrorOfTheStructureEndsTheCheck() {
        assertEquals(List.of(new Diagnostic(8, 3, Severity.ERROR, "\",\" or \"}\" expected")),
                plain(this.json.validate("{\"a\": 1 \"b\": 2 \"c\"}")));
        assertEquals(List.of(new Diagnostic(1, 1, Severity.ERROR, "Key in double quotes expected")),
                plain(this.json.validate("{1: 1}")));
        assertEquals(List.of("Unknown word \"a\"; JSON knows true, false and null"),
                this.json.validate("{a: 1}").stream().map(Diagnostic::message).toList(), "one problem at one place");
        assertEquals(List.of(new Diagnostic(4, 1, Severity.ERROR, "\",\" or \"]\" expected")),
                plain(this.json.validate("[1, 2")), "at the end the last piece is marked");
        assertEquals(List.of(new Diagnostic(3, 1, Severity.ERROR, "Nothing may follow the value")),
                plain(this.json.validate("{} {}")));
        assertEquals(List.of(new Diagnostic(Parser.MAX_DEPTH, 1, Severity.ERROR, "Nested too deeply")),
                plain(this.json.validate("[".repeat(Parser.MAX_DEPTH + 5))));
    }

    @Test
    void commentsAndTrailingCommasDependOnTheLanguage() {
        final var text = "// c\n[1,]";
        assertEquals(List.of(new Diagnostic(0, 4, Severity.ERROR, "JSON does not allow comments"),
                new Diagnostic(7, 1, Severity.ERROR, "JSON does not allow a comma before a closing bracket")),
                plain(this.json.validate(text)));
        assertEquals(List.of(new Diagnostic(7, 1, Severity.WARNING, "Comma before a closing bracket")),
                plain(this.jsonc.validate(text)));
        assertEquals(List.of(new Diagnostic(2, 2, Severity.ERROR, "Comment without its closing */")),
                plain(this.jsonc.validate("1 /* open")));
    }

    @Test
    void aNameWithoutItsClosingQuoteIsNoDuplicate() {
        for (final var text : List.of("{\"\": 1, \"", "{\"\": 1, \"\n\"", "{\"a\": 1, \"a", "{\"a\": 1, \"a\n: 2}")) {
            assertEquals("String without its closing quote", this.json.validate(text).getFirst().message(), text);
            assertEquals(List.of(), this.json.validate(text).stream()
                    .filter(problem -> problem.severity() == Severity.WARNING).toList(), text);
        }
    }

    @Test
    void namesThatAnObjectHasTwiceAreWarnings() {
        assertEquals(List.of(new Diagnostic(9, 3, Severity.WARNING, "Duplicate key \"a\", already in line 1")),
                plain(this.json.validate("{\"a\": 1, \"a\": {\"a\": 2}}")));
        assertEquals(List.of(new Diagnostic(9, 8, Severity.WARNING, "Duplicate key \"\\u0061\", already in line 1")),
                plain(this.json.validate("{\"a\": 1, \"\\u0061\": 2}")), "the same name, written with an escape");
        assertEquals(List.of("Duplicate key \"b\", already in line 3", "Duplicate key \"a\", already in line 2"),
                this.json.validate("{\n\"a\": 1,\n\"b\": 2,\n\"b\": 3,\n\"a\": 4}").stream().map(Diagnostic::message)
                        .toList(), "the line of the first one");
        final var many = "{" + "\"a\": 1, ".repeat(3 * Lexer.MAX_PROBLEMS) + "\"b\": 2}";
        assertEquals(Lexer.MAX_PROBLEMS, this.json.validate(many).size(), "a limited number");
    }

    @Test
    void aTrailingCommaIsRemoved() {
        assertFixed(this.json, "[1, 2,]", "Remove the comma", "[1, 2]");
        assertFixed(this.jsonc, "{\"a\": 1,\n}", "Remove the comma", "{\"a\": 1\n}");
    }

    @Test
    void aMissingCommaIsInsertedAfterTheElementBefore() {
        assertFixed(this.json, "{\"a\": 1\n  \"b\": 2}", "Insert a comma", "{\"a\": 1,\n  \"b\": 2}");
        assertFixed(this.json, "[{\"a\": [1]} [2]]", "Insert a comma", "[{\"a\": [1]}, [2]]");
        assertEquals(List.of(), this.json.validate("[1 :]").getFirst().fixes(), "a colon starts no element");
        assertEquals(List.of(), this.json.validate("{\"a\": 1 2}").getFirst().fixes(), "a number is no name");
    }

    @Test
    void eitherMemberOfADuplicateNameIsRemoved() {
        final var text = "{\n  \"a\": 1,\n  \"b\": 2,\n  \"a\": {\"c\": 3}\n}";
        final var fixes = this.json.validate(text).getFirst().fixes();
        assertEquals(List.of("Remove this entry", "Remove the entry in line 2"),
                fixes.stream().map(Fix::title).toList());
        assertEquals("{\n  \"a\": 1,\n  \"b\": 2\n}", apply(text, fixes.get(0)), "the last one with the comma before");
        assertEquals("{\n  \"b\": 2,\n  \"a\": {\"c\": 3}\n}", apply(text, fixes.get(1)), "with the comma after");
        assertEquals(List.of(), this.json.validate(apply(text, fixes.get(0))));
        assertEquals(List.of(), this.json.validate(apply(text, fixes.get(1))));
        final var unfinished = "{\"a\": 1, \"a\": 2";
        final var removals = this.json.validate(unfinished).stream().flatMap(problem -> problem.fixes().stream())
                .filter(fix -> fix.title().equals("Remove this entry")).toList();
        assertEquals(List.of("{\"a\": 1"), removals.stream().map(fix -> apply(unfinished, fix)).toList(),
                "the last member of an unfinished text goes with its value");
        final var inside = "{\"a\": 1, \"a\": 2, \"b\": 3}";
        assertFixed(this.json, inside, "Remove this entry", "{\"a\": 1, \"b\": 3}");
        assertEquals(List.of("Remove the entry in line 1"),
                this.json.validate("{\"a\": 1, \"a\": [").stream().flatMap(problem -> problem.fixes().stream())
                        .map(Fix::title).filter(title -> title.startsWith("Remove")).toList(),
                "a member whose value is not read cannot be removed");
    }

    @Test
    void aCommentInJsonIsRemoved() {
        assertFixed(this.json, "{\n  // note\n  \"a\": 1\n}", "Remove the comment", "{\n  \"a\": 1\n}");
        assertFixed(this.json, "{\"a\": 1 /* one */}", "Remove the comment", "{\"a\": 1}");
        assertFixed(this.json, "1\n// end", "Remove the comment", "1");
    }

    @Test
    void manyCommentsOnOneLineAreCheckedQuickly() {
        final var text = "[" + "/* c */1,".repeat(100_000) + "1]";
        assertEquals(Lexer.MAX_PROBLEMS,
                assertTimeoutPreemptively(Duration.ofSeconds(10), () -> this.json.validate(text)).size());
    }

    @Test
    void theCommentsOfOtherMembersStayWhenAMemberIsRemoved() {
        assertFixed(this.jsonc, "{\n  \"a\": 1,\n  \"a\": 2, // two\n  // about b\n  \"b\": 3\n}", "Remove this entry",
                "{\n  \"a\": 1,\n  // about b\n  \"b\": 3\n}");
        assertFixed(this.jsonc, "{\"a\": 1, \"a\": 2, /* b */ \"b\": 3}", "Remove this entry",
                "{\"a\": 1, /* b */ \"b\": 3}");
        assertFixed(this.jsonc, "{\n  \"a\": 1, // one\n  \"a\": 2\n}", "Remove this entry",
                "{\n  \"a\": 1 // one\n}");
        assertFixed(this.jsonc, "{\n  \"a\": 1, // one\n  \"a\": 2 }", "Remove this entry",
                "{\n  \"a\": 1 // one\n   }");
        assertFixed(this.jsonc, "{\"a\": 1 /* one */, \"a\": 2}", "Remove this entry", "{\"a\": 1 /* one */}");
        final var first = "{\n  \"a\": 1,\n  // about b\n  \"b\": 2,\n  \"a\": 3\n}";
        assertEquals("{\n  // about b\n  \"b\": 2,\n  \"a\": 3\n}",
                apply(first, this.jsonc.validate(first).getFirst().fixes().get(1)));
    }

    @Test
    void piecesWithMistakesAreCorrected() {
        assertFixed(this.json, "[True, 1]", "Change to true", "[true, 1]");
        assertFixed(this.json, "[NULL]", "Change to null", "[null]");
        assertEquals(List.of(), this.json.validate("[nil]").getFirst().fixes(), "no word JSON knows");
        assertFixed(this.json, "[\"a\tb\"]", "Write it as an escape", "[\"a\\tb\"]");
        assertFixed(this.json, "[\"a\u0001\"]", "Write it as an escape", "[\"a\\u0001\"]");
        assertFixed(this.json, "[\"open\n]", "Add the closing quote", "[\"open\"\n]");
        final var dangling = "[\"a\\\n]";
        final var quote = this.json.validate(dangling).stream().flatMap(problem -> problem.fixes().stream())
                .filter(fix -> fix.title().equals("Add the closing quote")).findFirst().orElseThrow();
        assertEquals("[\"a\\\\\"\n]", apply(dangling, quote), "a backslash at the end is escaped before the quote");
        assertEquals(List.of(), this.json.validate(apply(dangling, quote)));
    }

    // applies the only fix of the first problem and checks that the text is then valid
    private static void assertFixed(final JsonValidator validator, final String text, final String title,
            final String expected) {
        final var fixes = validator.validate(text).getFirst().fixes();
        assertEquals(title, fixes.getFirst().title());
        final var fixed = apply(text, fixes.getFirst());
        assertEquals(expected, fixed);
        assertEquals(List.of(), validator.validate(fixed), "valid after the fix");
    }

    // the problems without their corrections
    private static List<Diagnostic> plain(final List<Diagnostic> diagnostics) {
        return diagnostics.stream().map(diagnostic -> new Diagnostic(diagnostic.offset(), diagnostic.length(),
                diagnostic.severity(), diagnostic.message())).toList();
    }

    // applies a correction as Albedo does
    private static String apply(final String text, final Fix fix) {
        final var result = new StringBuilder(text);
        for (final var replacement : fix.replacements().reversed()) {
            result.replace(replacement.offset(), replacement.offset() + replacement.length(), replacement.text());
        }
        return result.toString();
    }
}
