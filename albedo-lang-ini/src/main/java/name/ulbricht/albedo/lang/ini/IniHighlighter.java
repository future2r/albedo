package name.ulbricht.albedo.lang.ini;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

import name.ulbricht.albedo.spi.Highlighter;
import name.ulbricht.albedo.spi.LineResult;
import name.ulbricht.albedo.spi.Token;
import name.ulbricht.albedo.spi.TokenType;

/// Colours an INI text: the brackets and the name of a section, keys, separators, values, numbers, `true` and `false`,
/// comments, and lines that are not valid. The state is the indentation of the entry whose value may go on in the
/// next line, as [IniLines] finds it.
final class IniHighlighter implements Highlighter {

    private static final Pattern NUMBER = Pattern.compile("[+-]?\\d+(?:\\.\\d+)?");
    private static final Pattern LITERAL = Pattern.compile("(?i)true|false");

    private final Dialect dialect;

    /// Creates a highlighter.
    ///
    /// @param dialect the dialect
    IniHighlighter(final Dialect dialect) {
        this.dialect = dialect;
    }

    @Override
    public Highlighter.State initialState() {
        return new Indent(IniLines.NO_ENTRY);
    }

    @Override
    public LineResult highlight(final String line, final Highlighter.State state) {
        final var indent = ((Indent) state).value();
        final var parsed = IniLines.parse(line, 0, 0, line.length(), this.dialect, indent);
        final var tokens = new ArrayList<Token>();
        switch (parsed) {
            case IniLines.Blank _ -> {
                // nothing to colour
            }
            case IniLines.Comment comment -> add(tokens, comment.content(), line.stripTrailing().length(),
                    TokenType.COMMENT);
            case IniLines.Section section -> {
                add(tokens, section.open(), section.open() + 1, TokenType.PUNCTUATION);
                add(tokens, section.nameStart(), section.nameEnd(), TokenType.NAME);
                if (section.closed()) {
                    add(tokens, section.close(), section.close() + 1, TokenType.PUNCTUATION);
                    add(tokens, section.close() + 1, section.contentEnd(), TokenType.ERROR);
                }
            }
            case IniLines.Entry entry -> {
                add(tokens, entry.keyStart(), entry.keyEnd(), TokenType.ATTRIBUTE);
                add(tokens, entry.separator(), entry.separator() + 1, TokenType.OPERATOR);
                add(tokens, entry.valueStart(), entry.valueEnd(), valueType(entry.value()));
            }
            case IniLines.Continuation continuation -> add(tokens, continuation.content(), continuation.contentEnd(),
                    TokenType.STRING);
            case IniLines.Invalid invalid -> add(tokens, invalid.content(), invalid.contentEnd(), TokenType.ERROR);
        }
        // without lines that go on, every line starts the same, so a change never colours the lines after it again
        return new LineResult(tokens,
                new Indent(this.dialect.continues() ? IniLines.next(parsed, indent) : IniLines.NO_ENTRY));
    }

    private static TokenType valueType(final String value) {
        if (NUMBER.matcher(value).matches()) {
            return TokenType.NUMBER;
        }
        return LITERAL.matcher(value).matches() ? TokenType.LITERAL : TokenType.STRING;
    }

    private static void add(final List<Token> tokens, final int start, final int end, final TokenType type) {
        if (end > start) {
            tokens.add(new Token(start, end - start, type));
        }
    }

    /// Where a line starts: after an entry whose value may go on, or not.
    ///
    /// @param value the indentation of that entry; [IniLines#NO_ENTRY] if no value goes on
    record Indent(int value) implements Highlighter.State {
    }
}
