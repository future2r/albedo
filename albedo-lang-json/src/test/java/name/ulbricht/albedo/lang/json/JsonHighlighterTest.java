package name.ulbricht.albedo.lang.json;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;

import name.ulbricht.albedo.spi.Highlighter;
import name.ulbricht.albedo.spi.Token;
import name.ulbricht.albedo.spi.TokenType;

import org.junit.jupiter.api.Test;

final class JsonHighlighterTest {

    private final JsonHighlighter highlighter = new JsonHighlighter();

    @Test
    void namesValuesAndPunctuation() {
        final var line = "{\"a\": [1, true, \"x\\ty\"], \"b\" : null}";
        assertEquals(List.of(
                "{ PUNCTUATION", "\"a\" ATTRIBUTE", ": OPERATOR", "[ PUNCTUATION", "1 NUMBER", ", PUNCTUATION",
                "true LITERAL", ", PUNCTUATION", "\"x STRING", "\\t ESCAPE", "y\" STRING", "] PUNCTUATION",
                ", PUNCTUATION", "\"b\" ATTRIBUTE", ": OPERATOR", "null LITERAL", "} PUNCTUATION"),
                pieces(line, JsonHighlighter.Start.TEXT));
        assertEquals(JsonHighlighter.Start.TEXT, this.highlighter.highlight(line, JsonHighlighter.Start.TEXT).next());
    }

    @Test
    void mistakesAreErrors() {
        assertEquals(List.of("{ PUNCTUATION", "\"a ATTRIBUTE", "\\q ERROR", "\" ATTRIBUTE", ": OPERATOR", "01 ERROR",
                ", PUNCTUATION", "True ERROR", "; ERROR", "\"open STRING"),
                pieces("{\"a\\q\": 01, True; \"open", JsonHighlighter.Start.TEXT));
    }

    @Test
    void aNameIsKnownByItsPlaceAlsoWhenTheColonFollowsInTheNextLine() {
        final var first = this.highlighter.highlight("{\"list\": [\"a\",", JsonHighlighter.Start.TEXT);
        assertEquals(new JsonHighlighter.Start(false, "{[", 0, false), first.next());
        assertEquals(List.of("\"b\" STRING", "] PUNCTUATION", ", PUNCTUATION",
                "\"key\" ATTRIBUTE"), pieces("\"b\"], \"key\"", first.next()));
        final var second = this.highlighter.highlight("\"b\"], \"key\"", first.next());
        assertEquals(new JsonHighlighter.Start(false, "{", 0, false), second.next());
        assertEquals(List.of(": OPERATOR", "1 NUMBER", "} PUNCTUATION"), pieces(": 1}", second.next()));
    }

    @Test
    void bracketsBeyondTheKeptOnesAreCounted() {
        final var deep = "[".repeat(JsonHighlighter.MAX_KEPT + 2);
        final var next = (JsonHighlighter.Start) this.highlighter.highlight(deep, JsonHighlighter.Start.TEXT).next();
        assertEquals(JsonHighlighter.MAX_KEPT, next.open().length());
        assertEquals(2, next.deeper());
        assertEquals(JsonHighlighter.Start.TEXT, this.highlighter.highlight("]".repeat(JsonHighlighter.MAX_KEPT + 2),
                next).next());
    }

    @Test
    void aBlockCommentGoesOnInTheNextLines() {
        final var first = this.highlighter.highlight("1, /* a", JsonHighlighter.Start.TEXT);
        final var inside = new JsonHighlighter.Start(true, "", 0, false);
        assertEquals(inside, first.next());
        final var middle = this.highlighter.highlight("still", inside);
        assertEquals(List.of(new Token(0, 5, TokenType.COMMENT)), middle.tokens());
        assertEquals(inside, middle.next());
        assertEquals(List.of("end */ COMMENT", "2 NUMBER", "// done COMMENT"), pieces("end */ 2 // done", inside));
        assertEquals(JsonHighlighter.Start.TEXT, this.highlighter.highlight("end */ 2", inside).next());
    }

    private List<String> pieces(final String line, final Highlighter.State state) {
        return this.highlighter.highlight(line, state).tokens().stream()
                .map(token -> line.substring(token.start(), token.end()) + " " + token.type())
                .toList();
    }
}
