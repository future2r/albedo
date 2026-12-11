package name.ulbricht.albedo.lang.json;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;
import java.util.Locale;

import name.ulbricht.albedo.spi.Diagnostic;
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
                this.json.validate("[\"a\\\n, \"b\"]"));
        assertEquals(List.of(new Diagnostic(1, 3, Severity.ERROR, "String without its closing quote"),
                new Diagnostic(3, 1, Severity.ERROR, "Malformed escape")),
                this.json.validate("[\"a\\\r\n, \"b\"]"));
    }

    @Test
    void piecesWithMistakesAreAllReported() {
        assertEquals(List.of(
                new Diagnostic(7, 2, Severity.ERROR, "Malformed escape"),
                new Diagnostic(17, 2, Severity.ERROR, "Malformed number \"01\""),
                new Diagnostic(26, 4, Severity.ERROR, "Unknown word \"True\"; JSON knows true, false and null")),
                this.json.validate("{\"a\": \"\\x\", \"b\": 01, \"c\": True}"));
    }

    @Test
    void theFirstErrorOfTheStructureEndsTheCheck() {
        assertEquals(List.of(new Diagnostic(8, 3, Severity.ERROR, "\",\" or \"}\" expected")),
                this.json.validate("{\"a\": 1 \"b\": 2 \"c\"}"));
        assertEquals(List.of(new Diagnostic(1, 1, Severity.ERROR, "Name in double quotes expected")),
                this.json.validate("{1: 1}"));
        assertEquals(List.of("Unknown word \"a\"; JSON knows true, false and null"),
                this.json.validate("{a: 1}").stream().map(Diagnostic::message).toList(), "one problem at one place");
        assertEquals(List.of(new Diagnostic(4, 1, Severity.ERROR, "\",\" or \"]\" expected")),
                this.json.validate("[1, 2"), "at the end the last piece is marked");
        assertEquals(List.of(new Diagnostic(3, 1, Severity.ERROR, "Nothing may follow the value")),
                this.json.validate("{} {}"));
        assertEquals(List.of(new Diagnostic(Parser.MAX_DEPTH, 1, Severity.ERROR, "Nested too deeply")),
                this.json.validate("[".repeat(Parser.MAX_DEPTH + 5)));
    }

    @Test
    void commentsAndTrailingCommasDependOnTheLanguage() {
        final var text = "// c\n[1,]";
        assertEquals(List.of(new Diagnostic(0, 4, Severity.ERROR, "JSON does not allow comments"),
                new Diagnostic(7, 1, Severity.ERROR, "JSON does not allow a comma before a closing bracket")),
                this.json.validate(text));
        assertEquals(List.of(new Diagnostic(7, 1, Severity.WARNING, "Comma before a closing bracket")),
                this.jsonc.validate(text));
        assertEquals(List.of(new Diagnostic(2, 2, Severity.ERROR, "Comment without its closing */")),
                this.jsonc.validate("1 /* open"));
    }

    @Test
    void namesThatAnObjectHasTwiceAreWarnings() {
        assertEquals(List.of(new Diagnostic(9, 3, Severity.WARNING, "Duplicate name \"a\"")),
                this.json.validate("{\"a\": 1, \"a\": {\"a\": 2}}"));
        assertEquals(List.of(new Diagnostic(9, 8, Severity.WARNING, "Duplicate name \"\\u0061\"")),
                this.json.validate("{\"a\": 1, \"\\u0061\": 2}"), "the same name, written with an escape");
        final var many = "{" + "\"a\": 1, ".repeat(3 * Lexer.MAX_PROBLEMS) + "\"b\": 2}";
        assertEquals(Lexer.MAX_PROBLEMS, this.json.validate(many).size(), "a limited number");
    }
}
