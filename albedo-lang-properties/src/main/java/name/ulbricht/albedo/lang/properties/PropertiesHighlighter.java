package name.ulbricht.albedo.lang.properties;

import java.util.ArrayList;
import java.util.List;

import name.ulbricht.albedo.spi.Highlighter;
import name.ulbricht.albedo.spi.LineResult;
import name.ulbricht.albedo.spi.Token;
import name.ulbricht.albedo.spi.TokenType;

/// Colours a Properties file: keys, separators, values, escapes, comments and the backslashes that join lines.
///
/// A line that ends with an odd number of backslashes goes on in the next one; the state tells in which part of
/// an entry the next line goes on. A line that holds only a backslash where an entry could start joins nothing.
final class PropertiesHighlighter implements Highlighter {

    /// Where a line starts.
    enum Part implements Highlighter.State {

        /// At the start of an entry: a comment, a blank line or a key.
        START,

        /// Inside a key that goes on from the line before.
        KEY,

        /// After a key, before the separator.
        SEPARATOR,

        /// Inside a value that goes on from the line before.
        VALUE
    }

    @Override
    public Highlighter.State initialState() {
        return Part.START;
    }

    @Override
    public LineResult highlight(final String line, final Highlighter.State state) {
        final var start = Syntax.skipWhitespace(line, 0);
        if (start == line.length()) {
            // a blank line; it also ends an entry that went on
            return new LineResult(List.of(), Part.START);
        }
        if (state == Part.START) {
            if (Syntax.startsComment(line.charAt(start))) {
                return new LineResult(List.of(new Token(start, line.length() - start, TokenType.COMMENT)), Part.START);
            }
            if (isJoin(line, start)) {
                return new LineResult(List.of(new Token(start, 1, TokenType.PUNCTUATION)), Part.START);
            }
        }
        final var tokens = new ArrayList<Token>();
        var part = state == Part.START ? Part.KEY : (Part) state;
        var index = start;
        if (part == Part.KEY) {
            index = scan(line, index, true, TokenType.NAME, tokens);
            if (index < 0) {
                return new LineResult(tokens, Part.KEY);
            }
            part = Part.SEPARATOR;
        }
        if (part == Part.SEPARATOR) {
            index = Syntax.skipWhitespace(line, index);
            if (index < line.length() && (line.charAt(index) == '=' || line.charAt(index) == ':')) {
                tokens.add(new Token(index, 1, TokenType.OPERATOR));
                index = Syntax.skipWhitespace(line, index + 1);
            } else if (isJoin(line, index)) {
                tokens.add(new Token(index, 1, TokenType.PUNCTUATION));
                return new LineResult(tokens, Part.SEPARATOR);
            }
        }
        index = scan(line, index, false, TokenType.STRING, tokens);
        return new LineResult(tokens, index < 0 ? Part.VALUE : Part.START);
    }

    /// Tells whether an index is that of a backslash at the end of the line.
    private static boolean isJoin(final String line, final int index) {
        return index == line.length() - 1 && line.charAt(index) == '\\';
    }

    /// Scans a key or a value with its escapes.
    ///
    /// @return the index after it, or -1 if the line goes on in the next one
    private static int scan(final String line, final int from, final boolean key, final TokenType type,
            final List<Token> tokens) {
        var index = from;
        var run = from;
        while (index < line.length()) {
            final var c = line.charAt(index);
            if (key && Syntax.endsKey(c)) {
                break;
            }
            if (c != '\\') {
                index++;
                continue;
            }
            add(tokens, run, index, type);
            if (index == line.length() - 1) {
                tokens.add(new Token(index, 1, TokenType.PUNCTUATION));
                return -1;
            }
            final var length = Syntax.escapeLength(line, index);
            tokens.add(new Token(index, length,
                    Syntax.isMalformed(line, index) ? TokenType.ERROR : TokenType.ESCAPE));
            index += length;
            run = index;
        }
        add(tokens, run, index, type);
        return index;
    }

    private static void add(final List<Token> tokens, final int start, final int end, final TokenType type) {
        if (end > start) {
            tokens.add(new Token(start, end - start, type));
        }
    }
}
