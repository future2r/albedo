package name.ulbricht.albedo.lang.yaml;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;

import java.util.ArrayList;
import java.util.List;

import name.ulbricht.albedo.spi.Highlighter;
import name.ulbricht.albedo.spi.Token;
import name.ulbricht.albedo.spi.TokenType;

import org.junit.jupiter.api.Test;

final class YamlHighlighterTest {

    private final YamlHighlighter highlighter = new YamlHighlighter();

    @Test
    void keysAndValuesByWhatTheyStandFor() {
        assertEquals(List.of(new Token(2, 4, TokenType.NAME), new Token(6, 1, TokenType.OPERATOR),
                new Token(8, 5, TokenType.STRING)), tokens("  name: Build"));
        assertEquals(List.of(new Token(0, 1, TokenType.NAME), new Token(1, 1, TokenType.OPERATOR),
                new Token(3, 3, TokenType.NUMBER)), tokens("a: 1.5"));
        assertEquals(List.of(new Token(0, 1, TokenType.NAME), new Token(1, 1, TokenType.OPERATOR),
                new Token(3, 4, TokenType.LITERAL)), tokens("a: true"));
        assertEquals(List.of(new Token(0, 1, TokenType.NAME), new Token(1, 1, TokenType.OPERATOR),
                new Token(3, 1, TokenType.LITERAL)), tokens("a: ~"));
        assertEquals(List.of(new Token(0, 3, TokenType.NAME), new Token(3, 1, TokenType.OPERATOR),
                new Token(5, 8, TokenType.STRING)), tokens("url: http://x"), "a colon without space is text");
    }

    @Test
    void indicatorsCommentsAndQuotes() {
        assertEquals(List.of(new Token(0, 1, TokenType.OPERATOR), new Token(2, 6, TokenType.STRING),
                new Token(9, 6, TokenType.COMMENT)), tokens("- 'x''y' # note"));
        assertEquals(List.of(new Token(0, 3, TokenType.NAME), new Token(3, 1, TokenType.OPERATOR),
                new Token(5, 2, TokenType.STRING), new Token(7, 2, TokenType.ESCAPE), new Token(9, 1,
                        TokenType.STRING), new Token(10, 2, TokenType.ERROR), new Token(12, 1, TokenType.STRING)),
                tokens("key: \"a\\nb\\q\""));
        assertEquals(List.of(new Token(0, 1, TokenType.PUNCTUATION), new Token(1, 1, TokenType.NUMBER),
                new Token(2, 1, TokenType.PUNCTUATION), new Token(4, 1, TokenType.NAME),
                new Token(5, 1, TokenType.OPERATOR), new Token(7, 1, TokenType.STRING),
                new Token(8, 1, TokenType.PUNCTUATION)), tokens("[1, a: b]"));
    }

    @Test
    void aFurtherLineOfAPlainValueIsAStringWhateverItStartsWith() {
        for (final var line : List.of("  \"foo\" to", "  *b* c", "  [b] c", "  `b` c", "  | b", "  %b")) {
            final var first = this.highlighter.highlight("a: run", this.highlighter.initialState());
            final var second = this.highlighter.highlight(line, first.next());
            assertEquals(List.of(new Token(2, line.length() - 2, TokenType.STRING)), second.tokens(), line);
            assertEquals(first.next(), second.next(), "a third line may follow");
        }
    }

    @Test
    void anchorsAliasesTagsAndMarkers() {
        assertEquals(List.of(new Token(0, 1, TokenType.NAME), new Token(1, 1, TokenType.OPERATOR),
                new Token(3, 2, TokenType.ATTRIBUTE), new Token(6, 5, TokenType.KEYWORD),
                new Token(12, 1, TokenType.NUMBER)), tokens("a: &x !!int 1"));
        assertEquals(List.of(new Token(0, 2, TokenType.NAME), new Token(2, 1, TokenType.OPERATOR),
                new Token(4, 2, TokenType.ATTRIBUTE)), tokens("<<: *x"));
        assertEquals(List.of(new Token(0, 3, TokenType.KEYWORD), new Token(4, 3, TokenType.COMMENT)),
                tokens("--- # c"));
        assertEquals(List.of(new Token(0, 9, TokenType.KEYWORD)), tokens("%YAML 1.2"));
    }

    @Test
    void aTagInAngleBracketsIsOneToken() {
        assertEquals(List.of(new Token(0, 1, TokenType.NAME), new Token(1, 1, TokenType.OPERATOR),
                new Token(3, 24, TokenType.KEYWORD), new Token(28, 2, TokenType.NUMBER)),
                tokens("t: !<tag:yaml.org,2002:str> 12"));
    }

    @Test
    void errors() {
        assertEquals(List.of(new Token(0, 1, TokenType.ERROR), new Token(1, 1, TokenType.NAME),
                new Token(2, 1, TokenType.OPERATOR)), tokens("\tb:"));
        assertEquals(List.of(new Token(0, 1, TokenType.NAME), new Token(1, 1, TokenType.OPERATOR),
                new Token(3, 5, TokenType.ERROR)), tokens("a: @home"));
    }

    @Test
    void blockScalarsGoOnWhileIndented() {
        assertEquals(List.of(
                List.of(new Token(0, 3, TokenType.NAME), new Token(3, 1, TokenType.OPERATOR),
                        new Token(5, 1, TokenType.OPERATOR)),
                List.of(new Token(2, 10, TokenType.STRING)),
                List.of(),
                List.of(new Token(2, 6, TokenType.STRING)),
                List.of(new Token(0, 1, TokenType.NAME), new Token(1, 1, TokenType.OPERATOR),
                        new Token(3, 1, TokenType.NUMBER))),
                lines("run: |", "  echo a: #1", "", "    more", "b: 2"));
    }

    @Test
    void quotedScalarsAndFlowsGoOn() {
        final var quoted = lines("a: \"one", "  two\"", "b: 1");
        assertEquals(List.of(new Token(2, 4, TokenType.STRING)), quoted.get(1));
        assertEquals(TokenType.NAME, quoted.get(2).getFirst().type());

        final var flow = lines("a: [", "  x: 1,", "]");
        assertEquals(List.of(new Token(2, 1, TokenType.NAME), new Token(3, 1, TokenType.OPERATOR),
                new Token(5, 1, TokenType.NUMBER), new Token(6, 1, TokenType.PUNCTUATION)), flow.get(1));
    }

    @Test
    void statesAreValues() {
        final var open = this.highlighter.highlight("a: [", this.highlighter.initialState()).next();
        assertEquals(open, this.highlighter.highlight("b: [", this.highlighter.initialState()).next());
        assertNotEquals(this.highlighter.initialState(), open);
        assertEquals(this.highlighter.initialState(),
                this.highlighter.highlight("a: '1'", this.highlighter.initialState()).next());
    }

    @Test
    void theNextLinesOfAPlainScalarAreAString() {
        final var lines = lines("note: the answer is", "  42", "", "  true", "next: 1", "  - 2", "x: y # c", "  3");
        assertEquals(List.of(new Token(2, 2, TokenType.STRING)), lines.get(1));
        assertEquals(List.of(new Token(2, 4, TokenType.STRING)), lines.get(3), "also after a blank line");
        assertEquals(TokenType.NAME, lines.get(4).getFirst().type());
        assertEquals(TokenType.NUMBER, lines.get(5).getLast().type(), "an item is no part of the scalar");
        assertEquals(List.of(new Token(2, 1, TokenType.NUMBER)), lines.get(7), "a comment ends the scalar");
        assertEquals(List.of(new Token(0, 1, TokenType.NUMBER)), lines("- a", "1").get(1), "not deeper than `-`");
    }

    private List<Token> tokens(final String line) {
        return this.highlighter.highlight(line, this.highlighter.initialState()).tokens();
    }

    private List<List<Token>> lines(final String... lines) {
        final var result = new ArrayList<List<Token>>();
        Highlighter.State state = this.highlighter.initialState();
        for (final var line : lines) {
            final var highlighted = this.highlighter.highlight(line, state);
            result.add(highlighted.tokens());
            state = highlighted.next();
        }
        return result;
    }
}
