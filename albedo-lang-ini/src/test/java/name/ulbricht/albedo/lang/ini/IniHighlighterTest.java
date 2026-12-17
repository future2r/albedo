package name.ulbricht.albedo.lang.ini;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;

import name.ulbricht.albedo.spi.Token;
import name.ulbricht.albedo.spi.TokenType;

import org.junit.jupiter.api.Test;

final class IniHighlighterTest {

    private final IniHighlighter ini = new IniHighlighter(Dialect.INI);
    private final IniHighlighter editorConfig = new IniHighlighter(Dialect.EDITORCONFIG);

    @Test
    void keySeparatorAndValue() {
        assertEquals(List.of(new Token(2, 3, TokenType.ATTRIBUTE), new Token(6, 1, TokenType.OPERATOR),
                new Token(8, 5, TokenType.STRING)), tokens(this.ini, "  key = value"));
        assertEquals(List.of(new Token(0, 1, TokenType.ATTRIBUTE), new Token(1, 1, TokenType.OPERATOR),
                new Token(3, 3, TokenType.NUMBER)), tokens(this.ini, "a: 1.5"));
        assertEquals(List.of(new Token(0, 1, TokenType.ATTRIBUTE), new Token(2, 1, TokenType.OPERATOR),
                new Token(4, 4, TokenType.LITERAL)), tokens(this.ini, "x = TRUE"));
        assertEquals(List.of(new Token(0, 1, TokenType.ATTRIBUTE), new Token(1, 1, TokenType.OPERATOR)),
                tokens(this.ini, "x="), "no value");
        assertEquals(List.of(new Token(0, 1, TokenType.ATTRIBUTE), new Token(1, 1, TokenType.OPERATOR),
                new Token(2, 5, TokenType.STRING)), tokens(this.ini, "x=a ; b"), "a comment after a value is in it");
    }

    @Test
    void onlyAnEqualsSignSeparatesInEditorConfig() {
        assertEquals(List.of(new Token(0, 4, TokenType.ERROR)), tokens(this.editorConfig, "a: 1"));
        assertEquals(List.of(new Token(0, 1, TokenType.ATTRIBUTE), new Token(1, 1, TokenType.OPERATOR),
                new Token(2, 3, TokenType.STRING)), tokens(this.editorConfig, "a=b:c"));
    }

    @Test
    void sections() {
        assertEquals(List.of(new Token(0, 1, TokenType.PUNCTUATION), new Token(1, 3, TokenType.NAME),
                new Token(4, 1, TokenType.PUNCTUATION)), tokens(this.ini, "[sec]"));
        assertEquals(List.of(new Token(0, 1, TokenType.PUNCTUATION), new Token(1, 3, TokenType.NAME)),
                tokens(this.ini, "[sec"), "not closed");
        assertEquals(List.of(new Token(0, 1, TokenType.PUNCTUATION), new Token(1, 3, TokenType.NAME),
                new Token(4, 1, TokenType.PUNCTUATION), new Token(5, 2, TokenType.ERROR)), tokens(this.ini, "[sec] x"));
        assertEquals(List.of(new Token(0, 1, TokenType.PUNCTUATION), new Token(1, 6, TokenType.NAME),
                new Token(7, 1, TokenType.PUNCTUATION)), tokens(this.editorConfig, "[*.[ch]]"), "up to the last ]");
    }

    @Test
    void commentsBlankAndInvalidLines() {
        assertEquals(List.of(new Token(1, 6, TokenType.COMMENT)), tokens(this.ini, " ; note "));
        assertEquals(List.of(new Token(0, 3, TokenType.COMMENT)), tokens(this.editorConfig, "# x"));
        assertEquals(List.of(), tokens(this.ini, "   "));
        assertEquals(List.of(new Token(1, 7, TokenType.ERROR)), tokens(this.ini, " garbage"));
        assertEquals(List.of(new Token(0, 2, TokenType.ERROR)), tokens(this.ini, "=x"), "no key");
    }

    @Test
    void aValueGoesOnInLinesIndentedDeeper() {
        final var entry = this.ini.highlight("  key =", this.ini.initialState());
        final var first = this.ini.highlight("    pytest", entry.next());
        assertEquals(List.of(new Token(4, 6, TokenType.STRING)), first.tokens());
        final var comment = this.ini.highlight("; note", first.next());
        assertEquals(List.of(new Token(0, 6, TokenType.COMMENT)), comment.tokens());
        assertEquals(List.of(new Token(3, 10, TokenType.STRING)),
                this.ini.highlight("   flake8 x=1", comment.next()).tokens(), "a separator in it does not count");
        assertEquals(List.of(new Token(2, 1, TokenType.ATTRIBUTE), new Token(3, 1, TokenType.OPERATOR),
                new Token(4, 1, TokenType.NUMBER)), this.ini.highlight("  b=1", entry.next()).tokens(),
                "not deeper than the entry");
        final var blank = this.ini.highlight("", first.next());
        assertEquals(List.of(new Token(4, 5, TokenType.STRING)), this.ini.highlight("    x = 1", blank.next())
                .tokens(), "a blank line does not end the value");
        assertEquals(new Token(2, 1, TokenType.ATTRIBUTE), this.ini.highlight("  x = 1", blank.next()).tokens()
                .getFirst(), "a line that is not deeper does");
        assertEquals(this.ini.initialState(), this.ini.highlight("[s]", first.next()).next());
    }

    @Test
    void everyEditorConfigLineStartsTheSame() {
        final var start = this.editorConfig.initialState();
        final var entry = this.editorConfig.highlight("key = value", start);
        assertEquals(start, entry.next());
        assertEquals(List.of(new Token(4, 3, TokenType.ERROR)), this.editorConfig.highlight("    abc", entry.next())
                .tokens());
    }

    private static List<Token> tokens(final IniHighlighter highlighter, final String line) {
        return highlighter.highlight(line, highlighter.initialState()).tokens();
    }
}
