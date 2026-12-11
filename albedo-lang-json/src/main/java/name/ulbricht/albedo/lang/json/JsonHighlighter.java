package name.ulbricht.albedo.lang.json;

import java.util.ArrayList;
import java.util.List;

import name.ulbricht.albedo.spi.Highlighter;
import name.ulbricht.albedo.spi.LineResult;
import name.ulbricht.albedo.spi.Token;
import name.ulbricht.albedo.spi.TokenType;

/// Colours a JSON text: names, strings with their escapes, numbers, literals, punctuation and comments. Pieces that
/// JSON does not allow are errors. Comments are coloured even where they are not allowed; the validator reports
/// them.
///
/// A string is a name where an object expects one: after `{` or after a comma inside an object, wherever the colon
/// follows. So the state at a line start holds the open brackets and whether a name comes next; a change of the
/// brackets highlights the lines below again.
final class JsonHighlighter implements Highlighter {

    /// How many open brackets the state keeps; deeper ones are only counted, and strings in them are values.
    static final int MAX_KEPT = 200;

    /// Where a line starts.
    ///
    /// @param comment whether it starts inside a block comment
    /// @param open the open brackets, `{` and `[`, from the outermost one
    /// @param deeper how many more brackets are open beyond the kept ones
    /// @param name whether the next string is a name
    record Start(boolean comment, String open, int deeper, boolean name) implements Highlighter.State {

        /// The start of a text.
        static final Start TEXT = new Start(false, "", 0, false);
    }

    @Override
    public Highlighter.State initialState() {
        return Start.TEXT;
    }

    @Override
    public LineResult highlight(final String line, final Highlighter.State state) {
        final var start = (Start) state;
        final var lexer = new Lexer(line, start.comment());
        final var tokens = new ArrayList<Token>();
        final var open = new StringBuilder(start.open());
        var deeper = start.deeper();
        var name = start.name();
        while (lexer.hasNext()) {
            final var lexeme = lexer.next();
            final var kind = lexeme.kind();
            if (kind.comment()) {
                add(tokens, lexeme, TokenType.COMMENT);
                continue;
            }
            switch (kind) {
                case OPEN_OBJECT, OPEN_ARRAY -> {
                    final var bracket = kind == Lexeme.Kind.OPEN_OBJECT ? '{' : '[';
                    if (deeper == 0 && open.length() < MAX_KEPT) {
                        open.append(bracket);
                    } else {
                        deeper++;
                    }
                    add(tokens, lexeme, TokenType.PUNCTUATION);
                }
                case CLOSE_OBJECT, CLOSE_ARRAY -> {
                    if (deeper > 0) {
                        deeper--;
                    } else if (!open.isEmpty()) {
                        open.setLength(open.length() - 1);
                    }
                    add(tokens, lexeme, TokenType.PUNCTUATION);
                }
                case STRING -> string(line, lexeme, name, tokens);
                case NUMBER -> {
                    // a malformed number is the last problem the lexer noted
                    final var noted = lexer.problems();
                    final var malformed = !noted.isEmpty() && noted.getLast().offset() == lexeme.start();
                    add(tokens, lexeme, malformed ? TokenType.ERROR : TokenType.NUMBER);
                }
                case LITERAL -> add(tokens, lexeme, TokenType.LITERAL);
                case COLON -> add(tokens, lexeme, TokenType.OPERATOR);
                case WORD, UNEXPECTED -> add(tokens, lexeme, TokenType.ERROR);
                default -> add(tokens, lexeme, TokenType.PUNCTUATION);
            }
            name = switch (kind) {
                case OPEN_OBJECT -> deeper == 0;
                case COMMA -> deeper == 0 && !open.isEmpty() && open.charAt(open.length() - 1) == '{';
                default -> false;
            };
        }
        return new LineResult(tokens, new Start(lexer.openComment(), open.toString(), deeper, name));
    }

    private static void string(final String line, final Lexeme lexeme, final boolean name, final List<Token> tokens) {
        final var type = name ? TokenType.ATTRIBUTE : TokenType.STRING;
        var run = lexeme.start();
        var index = lexeme.start() + 1;
        while (index < lexeme.end()) {
            final var c = line.charAt(index);
            if (c == '\\') {
                add(tokens, run, index, type);
                final var length = Strings.escapeLength(line, index);
                final var end = Math.min(index + (length < 0 ? 2 : length), lexeme.end());
                add(tokens, index, end, length < 0 ? TokenType.ERROR : TokenType.ESCAPE);
                index = end;
                run = end;
            } else if (c < ' ') {
                add(tokens, run, index, type);
                add(tokens, index, index + 1, TokenType.ERROR);
                index++;
                run = index;
            } else {
                index++;
            }
        }
        add(tokens, run, lexeme.end(), type);
    }

    private static void add(final List<Token> tokens, final Lexeme lexeme, final TokenType type) {
        add(tokens, lexeme.start(), lexeme.end(), type);
    }

    private static void add(final List<Token> tokens, final int start, final int end, final TokenType type) {
        if (end > start) {
            tokens.add(new Token(start, end - start, type));
        }
    }
}
