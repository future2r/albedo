package name.ulbricht.albedo.lang.csv;

import java.util.ArrayList;
import java.util.List;

import name.ulbricht.albedo.spi.Highlighter;
import name.ulbricht.albedo.spi.LineResult;
import name.ulbricht.albedo.spi.Token;
import name.ulbricht.albedo.spi.TokenType;

/// Colours a table by its columns: every field gets the colour of its column, the fields of the first row the bold
/// colour of a heading, and neighbouring columns differ. Delimiters are punctuation, a doubled quote in a quoted field
/// is an escape, and a quote in a field without quotes or text after a closing quote is an error.
///
/// A quoted field may go on over several lines, so a line starts in the column and inside the quotes that the line
/// before left. A CSV text takes its delimiter from the first line of its heading with one outside of quotes, which
/// passes it on to the next ones.
final class TableHighlighter implements Highlighter {

    private final char delimiter;

    /// Creates a highlighter.
    ///
    /// @param delimiter the delimiter, or 0 to find it in the heading
    TableHighlighter(final char delimiter) {
        this.delimiter = delimiter;
    }

    @Override
    public State initialState() {
        return new Position(this.delimiter, true, 0, false);
    }

    @Override
    public LineResult highlight(final String line, final State state) {
        final var start = (Position) state;
        final var delimiter = start.delimiter() == 0 ? Dialect.delimiterOf(line, start.quoted()) : start.delimiter();
        final var dialect = new Dialect(delimiter);
        final var heading = start.heading();
        final var tokens = new ArrayList<Token>();
        final var length = line.length();
        var column = start.column();
        var index = 0;
        var inQuotes = start.quoted();
        // where the search for the closing quote begins: after the opening one
        var from = 0;
        while (true) {
            final var type = heading ? TokenType.header(column) : TokenType.column(column);
            if (inQuotes) {
                final var close = quoted(line, index, from, type, tokens);
                if (close < 0) {
                    // within the first field no delimiter was found yet
                    return new LineResult(tokens, new Position(column == 0 ? start.delimiter() : delimiter, heading,
                            column, true));
                }
                inQuotes = false;
                index = endOfField(line, close + 1, delimiter);
                if (!line.substring(close + 1, index).isBlank()) {
                    add(tokens, close + 1, index, TokenType.ERROR);
                }
            } else {
                var open = index;
                while (open < length && dialect.blank(line.charAt(open))) {
                    open++;
                }
                if (open < length && line.charAt(open) == Dialect.QUOTE) {
                    index = open;
                    from = open + 1;
                    inQuotes = true;
                    continue;
                }
                final var end = endOfField(line, index, delimiter);
                unquoted(line, index, end, type, tokens);
                index = end;
            }
            if (index >= length) {
                return new LineResult(tokens, new Position(delimiter, false, 0, false));
            }
            add(tokens, index, index + 1, TokenType.PUNCTUATION);
            index++;
            from = index;
            column++;
        }
    }

    // colours the quoted part of a field from its start; returns the index of the closing quote or -1
    private static int quoted(final String line, final int start, final int from, final TokenType type,
            final List<Token> tokens) {
        var piece = start;
        var index = from;
        while (index < line.length()) {
            if (line.charAt(index) == Dialect.QUOTE) {
                if (index + 1 < line.length() && line.charAt(index + 1) == Dialect.QUOTE) {
                    add(tokens, piece, index, type);
                    add(tokens, index, index + 2, TokenType.ESCAPE);
                    index += 2;
                    piece = index;
                    continue;
                }
                add(tokens, piece, index + 1, type);
                return index;
            }
            index++;
        }
        add(tokens, piece, line.length(), type);
        return -1;
    }

    // colours a field without quotes; a quote in it is an error
    private static void unquoted(final String line, final int start, final int end, final TokenType type,
            final List<Token> tokens) {
        var piece = start;
        for (var index = start; index < end; index++) {
            if (line.charAt(index) == Dialect.QUOTE) {
                add(tokens, piece, index, type);
                add(tokens, index, index + 1, TokenType.ERROR);
                piece = index + 1;
            }
        }
        add(tokens, piece, end, type);
    }

    private static int endOfField(final String line, final int from, final char delimiter) {
        final var end = line.indexOf(delimiter, from);
        return end < 0 ? line.length() : end;
    }

    private static void add(final List<Token> tokens, final int start, final int end, final TokenType type) {
        if (end > start) {
            tokens.add(new Token(start, end - start, type));
        }
    }

    /// Where a line starts.
    ///
    /// @param delimiter the delimiter, or 0 before the heading has told it
    /// @param heading whether the line belongs to the first row
    /// @param column the index of the column at the start of the line
    /// @param quoted whether the line starts inside the quotes of a field
    record Position(char delimiter, boolean heading, int column, boolean quoted) implements State {
    }
}
