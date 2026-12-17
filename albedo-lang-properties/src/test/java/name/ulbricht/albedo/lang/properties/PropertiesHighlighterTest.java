package name.ulbricht.albedo.lang.properties;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;

import name.ulbricht.albedo.spi.Highlighter;
import name.ulbricht.albedo.spi.LineResult;
import name.ulbricht.albedo.spi.Token;
import name.ulbricht.albedo.spi.TokenType;

import org.junit.jupiter.api.Test;

final class PropertiesHighlighterTest {

    private final PropertiesHighlighter highlighter = new PropertiesHighlighter();

    @Test
    void keySeparatorAndValue() {
        assertEquals(List.of(new Token(2, 3, TokenType.NAME), new Token(6, 1, TokenType.OPERATOR),
                new Token(8, 5, TokenType.STRING)), tokens("  key = value"));
        assertEquals(List.of(new Token(0, 1, TokenType.NAME), new Token(2, 1, TokenType.STRING)), tokens("a b"),
                "white space separates too");
        assertEquals(List.of(new Token(0, 1, TokenType.OPERATOR), new Token(1, 1, TokenType.STRING)), tokens(":x"),
                "an empty key");
    }

    @Test
    void commentsAndBlankLines() {
        assertEquals(List.of(new Token(1, 8, TokenType.COMMENT)), tokens(" # note \\"));
        assertEquals(List.of(new Token(0, 2, TokenType.COMMENT)), tokens("!x"));
        assertEquals(List.of(), tokens("   "));
    }

    @Test
    void escapesInKeysAndValues() {
        assertEquals(List.of(new Token(0, 1, TokenType.NAME), new Token(1, 2, TokenType.ESCAPE),
                new Token(3, 1, TokenType.NAME), new Token(4, 1, TokenType.OPERATOR),
                new Token(5, 6, TokenType.ESCAPE), new Token(11, 3, TokenType.ERROR)), tokens("a\\ b=\\u00e4\\u1"));
        assertEquals(List.of(new Token(0, 3, TokenType.NAME), new Token(3, 1, TokenType.OPERATOR),
                new Token(4, 2, TokenType.ERROR), new Token(6, 4, TokenType.STRING)),
                tokens("key=\\u\u0660\u0660\u0664\u0661"), "only ASCII digits are hexadecimal");
    }

    @Test
    void anEscapedCharacterOfTwoHalvesIsNotTorn() {
        assertEquals(List.of(new Token(0, 3, TokenType.ESCAPE), new Token(3, 1, TokenType.NAME),
                new Token(4, 1, TokenType.OPERATOR), new Token(5, 3, TokenType.ESCAPE)),
                tokens("\\😀a=\\😀"));
        assertEquals("😀a\t", Syntax.unescape("\\😀\\a\\t"));
    }

    @Test
    void aBackslashAtTheEndJoinsTheNextLine() {
        final var first = this.highlighter.highlight("key = one \\", this.highlighter.initialState());
        assertEquals(new Token(10, 1, TokenType.PUNCTUATION), first.tokens().getLast());
        assertEquals(PropertiesHighlighter.Part.VALUE, first.next());
        final var second = this.highlighter.highlight("   # two", first.next());
        assertEquals(List.of(new Token(3, 5, TokenType.STRING)), second.tokens(), "no comment inside a value");
        assertEquals(PropertiesHighlighter.Part.START, second.next());

        assertEquals(PropertiesHighlighter.Part.START, this.highlighter.highlight("key = two \\\\",
                Highlighter.State.class.cast(PropertiesHighlighter.Part.START)).next(), "an escaped backslash");
        final var key = this.highlighter.highlight("ke\\", PropertiesHighlighter.Part.START);
        assertEquals(PropertiesHighlighter.Part.KEY, key.next());
        final var separator = this.highlighter.highlight("y \\", key.next());
        assertEquals(PropertiesHighlighter.Part.SEPARATOR, separator.next());
        assertEquals(List.of(new Token(1, 1, TokenType.OPERATOR), new Token(3, 1, TokenType.STRING)),
                this.highlighter.highlight(" = v", separator.next()).tokens());
        final LineResult empty = this.highlighter.highlight("", PropertiesHighlighter.Part.VALUE);
        assertEquals(PropertiesHighlighter.Part.START, empty.next(), "an empty line ends the entry");
    }

    @Test
    void aLineThatHoldsOnlyABackslashJoinsNothing() {
        final var first = this.highlighter.highlight("  \\", this.highlighter.initialState());
        assertEquals(List.of(new Token(2, 1, TokenType.PUNCTUATION)), first.tokens());
        assertEquals(List.of(new Token(0, 6, TokenType.COMMENT)),
                this.highlighter.highlight("# note", first.next()).tokens());
        final var value = this.highlighter.highlight("\\", PropertiesHighlighter.Part.VALUE);
        assertEquals(PropertiesHighlighter.Part.VALUE, value.next(), "within a value it joins the next line");
    }

    private List<Token> tokens(final String line) {
        return this.highlighter.highlight(line, this.highlighter.initialState()).tokens();
    }
}
