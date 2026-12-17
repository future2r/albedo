package name.ulbricht.albedo.lang.markdown;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

import name.ulbricht.albedo.lang.markdown.LineScanner.Kind;
import name.ulbricht.albedo.lang.markdown.LineScanner.Line;
import name.ulbricht.albedo.spi.Highlighter;
import name.ulbricht.albedo.spi.LineResult;
import name.ulbricht.albedo.spi.Token;
import name.ulbricht.albedo.spi.TokenType;

/// Colours Markdown line by line: markers of headings, lists, quotes, tables and fences as punctuation, the titles
/// of headings, emphasis, code, links and their targets each in their own way, HTML as keywords and comments as
/// comments. The state at a line start is that of [LineScanner]; a heading underlined on the next line keeps the
/// colour of a paragraph, since a line is never coloured again because of the lines below it, and a first line `---`
/// starts front matter even if no line ends it.
final class MarkdownHighlighter implements Highlighter {

    private static final Pattern TASK = Pattern.compile("\\[[ xX]\\](?=[ \\t]|$)");

    private static final Pattern KEY = Pattern.compile("[ \\t]*[A-Za-z0-9_-]+(?=:)");

    @Override
    public State initialState() {
        return LineScanner.START;
    }

    @Override
    public LineResult highlight(final String line, final State state) {
        final var result = LineScanner.scan(line, (LineScanner.State) state);
        return new LineResult(tokens(line, result.line()), result.next());
    }

    /// Returns the tokens of a line that [LineScanner] classified.
    ///
    /// @param text the line
    /// @param line what the line is
    /// @return the tokens, ordered and without overlaps
    static List<Token> tokens(final String text, final Line line) {
        final var tokens = new ArrayList<Token>();
        switch (line.kind()) {
            case BLANK -> {
                // nothing to colour
            }
            case FRONT_MATTER -> frontMatter(text, tokens);
            case FENCE_OPEN -> {
                add(tokens, line.markerStart(), line.markerEnd(), TokenType.PUNCTUATION);
                add(tokens, line.contentStart(), line.contentEnd(), TokenType.ATTRIBUTE);
            }
            case FENCE_CODE, INDENTED_CODE -> add(tokens, line.contentStart(), line.contentEnd(), TokenType.CODE);
            case COMMENT -> add(tokens, line.contentStart(), line.contentEnd(), TokenType.COMMENT);
            case HTML -> tokens.addAll(Inlines.scan(text, line.contentStart(), text.length(), null).tokens());
            case HEADING -> {
                add(tokens, line.markerStart(), line.markerEnd(), TokenType.PUNCTUATION);
                tokens.addAll(Inlines.scan(text, line.contentStart(), line.contentEnd(), TokenType.HEADING).tokens());
                final var end = text.stripTrailing().length();
                if (end > line.contentEnd() && line.contentEnd() > line.markerEnd()) {
                    add(tokens, line.contentEnd(), end, TokenType.PUNCTUATION);
                }
            }
            case FENCE_CLOSE, UNDERLINE, BREAK, TABLE_DELIMITER -> add(tokens, line.markerStart(), line.markerEnd(),
                    TokenType.PUNCTUATION);
            case ITEM -> item(text, line, tokens);
            case QUOTE -> {
                add(tokens, line.markerStart(), line.markerEnd(), TokenType.PUNCTUATION);
                tokens.addAll(Inlines.scan(text, line.contentStart(), line.contentEnd(), null).tokens());
            }
            case TABLE_ROW -> row(text, tokens);
            case DEFINITION -> definition(text, line, tokens);
            case TEXT -> {
                if (text.charAt(line.contentStart()) == '|') {
                    row(text, tokens);
                } else {
                    tokens.addAll(Inlines.scan(text, line.contentStart(), line.contentEnd(), null).tokens());
                }
            }
            default -> throw new IllegalStateException("Unknown kind " + line.kind());
        }
        return List.copyOf(tokens);
    }

    private static void frontMatter(final String text, final List<Token> tokens) {
        if (text.equals("---") || text.equals("...")) {
            add(tokens, 0, 3, TokenType.PUNCTUATION);
            return;
        }
        final var key = KEY.matcher(text);
        if (key.lookingAt()) {
            final var start = LineScanner.indentation(text);
            add(tokens, start, key.end(), TokenType.ATTRIBUTE);
            add(tokens, key.end(), key.end() + 1, TokenType.PUNCTUATION);
        }
    }

    private static void item(final String text, final Line line, final List<Token> tokens) {
        var last = line;
        add(tokens, last.markerStart(), last.markerEnd(), TokenType.PUNCTUATION);
        while (last.inner() != null) {
            last = last.inner();
            if (last.kind() != Kind.ITEM) {
                tokens.addAll(tokens(text, last));
                return;
            }
            add(tokens, last.markerStart(), last.markerEnd(), TokenType.PUNCTUATION);
        }
        var content = last.contentStart();
        final var task = TASK.matcher(text).region(content, text.length());
        if (task.lookingAt()) {
            add(tokens, content, task.end(), TokenType.KEYWORD);
            content = task.end();
        }
        tokens.addAll(Inlines.scan(text, content, Math.max(content, line.contentEnd()), null).tokens());
    }

    private static void row(final String text, final List<Token> tokens) {
        final var cells = Tables.cells(text);
        var pipe = LineScanner.indentation(text);
        for (final var cell : cells) {
            if (cell.from() > pipe && text.charAt(cell.from() - 1) == '|') {
                add(tokens, cell.from() - 1, cell.from(), TokenType.PUNCTUATION);
            }
            tokens.addAll(Inlines.scan(text, cell.start(), cell.end(), null).tokens());
            pipe = cell.to();
        }
        if (!cells.isEmpty()) {
            final var last = cells.get(cells.size() - 1).to();
            if (last < text.length() && text.charAt(last) == '|') {
                add(tokens, last, last + 1, TokenType.PUNCTUATION);
            }
        }
    }

    private static void definition(final String text, final Line line, final List<Token> tokens) {
        final var open = line.contentStart();
        final var close = text.indexOf("]:", open);
        add(tokens, line.markerStart(), line.markerEnd(), TokenType.PUNCTUATION);
        add(tokens, open, open + 1, TokenType.PUNCTUATION);
        add(tokens, open + 1, close, TokenType.NAME);
        add(tokens, close, close + 2, TokenType.PUNCTUATION);
        var start = close + 2;
        while (start < text.length() && Character.isWhitespace(text.charAt(start))) {
            start++;
        }
        var end = start;
        while (end < text.length() && !Character.isWhitespace(text.charAt(end))) {
            end++;
        }
        add(tokens, start, end, TokenType.LINK);
        var title = end;
        while (title < text.length() && Character.isWhitespace(text.charAt(title))) {
            title++;
        }
        add(tokens, title, line.contentEnd(), TokenType.STRING);
    }

    private static void add(final List<Token> tokens, final int start, final int end, final TokenType type) {
        if (end > start) {
            tokens.add(new Token(start, end - start, type));
        }
    }
}
