package name.ulbricht.albedo.core.testing;

import java.util.ArrayList;

import name.ulbricht.albedo.spi.Highlighter;
import name.ulbricht.albedo.spi.LineResult;
import name.ulbricht.albedo.spi.Token;
import name.ulbricht.albedo.spi.TokenType;

/// A highlighter for tests: words in capitals are keywords, digits are numbers, and `/*` to `*/` is a comment,
/// also over several lines.
public final class TestHighlighter implements Highlighter {

    /// Where a line starts.
    public enum State implements Highlighter.State {

        /// Outside of a comment.
        CODE,

        /// Inside a comment.
        COMMENT
    }

    /// Creates the highlighter.
    public TestHighlighter() {
    }

    @Override
    public Highlighter.State initialState() {
        return State.CODE;
    }

    @Override
    public LineResult highlight(final String line, final Highlighter.State state) {
        final var tokens = new ArrayList<Token>();
        var comment = state == State.COMMENT;
        var i = 0;
        while (i < line.length()) {
            final var start = i;
            if (comment || line.startsWith("/*", i)) {
                final var end = line.indexOf("*/", comment ? i : i + 2);
                i = end < 0 ? line.length() : end + 2;
                comment = end < 0;
                tokens.add(new Token(start, i - start, TokenType.COMMENT));
            } else if (Character.isUpperCase(line.charAt(i))) {
                while (i < line.length() && Character.isUpperCase(line.charAt(i))) {
                    i++;
                }
                tokens.add(new Token(start, i - start, TokenType.KEYWORD));
            } else if (Character.isDigit(line.charAt(i))) {
                while (i < line.length() && Character.isDigit(line.charAt(i))) {
                    i++;
                }
                tokens.add(new Token(start, i - start, TokenType.NUMBER));
            } else {
                i++;
            }
        }
        return new LineResult(tokens, comment ? State.COMMENT : State.CODE);
    }
}
