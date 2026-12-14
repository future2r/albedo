package name.ulbricht.albedo.lang.yaml;

import java.util.ArrayList;
import java.util.List;

import name.ulbricht.albedo.spi.Highlighter;
import name.ulbricht.albedo.spi.LineResult;
import name.ulbricht.albedo.spi.Token;
import name.ulbricht.albedo.spi.TokenType;

/// Colours a YAML text: keys, values by what they stand for (strings, numbers, `true` and `false`, `null`), escapes,
/// the indicators `-`, `?`, `:` and the headers of block scalars, brackets and commas of flow collections, anchors and
/// aliases, tags, directives and the markers of documents, and comments. Tabs in the indentation, unknown escapes,
/// values that start with a reserved character and text after the header of a block scalar are errors.
///
/// The state is the one of the [Lexer]: the open brackets, a quoted scalar that goes on and the content of a block
/// scalar.
final class YamlHighlighter implements Highlighter {

    @Override
    public Highlighter.State initialState() {
        return Lexer.State.TEXT;
    }

    @Override
    public LineResult highlight(final String line, final Highlighter.State state) {
        final var result = Lexer.line(line, 0, line.length(), (Lexer.State) state);
        final var tokens = new ArrayList<Token>();
        for (final var lexeme : result.lexemes()) {
            switch (lexeme.kind()) {
                case DOUBLE, DOUBLE_MORE -> doubleQuoted(line, lexeme, tokens);
                // the next line of a plain scalar is part of a string, whatever it looks like alone
                case PLAIN -> add(tokens, lexeme.start(), lexeme.end(),
                        result.continued() ? TokenType.STRING : type(line, lexeme));
                default -> add(tokens, lexeme.start(), lexeme.end(), type(line, lexeme));
            }
        }
        return new LineResult(tokens, result.next());
    }

    private static TokenType type(final String line, final Lexeme lexeme) {
        return switch (lexeme.kind()) {
            case COMMENT -> TokenType.COMMENT;
            case DIRECTIVE, DOCUMENT_START, DOCUMENT_END, TAG -> TokenType.KEYWORD;
            case ENTRY, KEY, VALUE, HEADER -> TokenType.OPERATOR;
            case OPEN, CLOSE, COMMA -> TokenType.PUNCTUATION;
            case ANCHOR, ALIAS -> TokenType.ATTRIBUTE;
            case PLAIN -> lexeme.key() ? TokenType.NAME : plain(line.substring(lexeme.start(), lexeme.end()));
            case SINGLE, SINGLE_MORE -> lexeme.key() ? TokenType.NAME : TokenType.STRING;
            case BLOCK -> TokenType.STRING;
            case TAB, RESERVED, JUNK -> TokenType.ERROR;
            default -> TokenType.STRING;
        };
    }

    private static TokenType plain(final String value) {
        return switch (Scalars.type(value)) {
            case NULL, BOOLEAN -> TokenType.LITERAL;
            case NUMBER -> TokenType.NUMBER;
            case STRING -> TokenType.STRING;
        };
    }

    private static void doubleQuoted(final String line, final Lexeme lexeme, final List<Token> tokens) {
        final var type = lexeme.key() ? TokenType.NAME : TokenType.STRING;
        var index = lexeme.start();
        for (final var escape : Escapes.find(line, lexeme.start(), lexeme.end())) {
            add(tokens, index, escape.start(), type);
            add(tokens, escape.start(), escape.end(), escape.valid() ? TokenType.ESCAPE : TokenType.ERROR);
            index = escape.end();
        }
        add(tokens, index, lexeme.end(), type);
    }

    private static void add(final List<Token> tokens, final int start, final int end, final TokenType type) {
        if (end > start) {
            tokens.add(new Token(start, end - start, type));
        }
    }
}
