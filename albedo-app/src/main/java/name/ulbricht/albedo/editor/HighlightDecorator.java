package name.ulbricht.albedo.editor;

import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.function.IntFunction;

import javafx.application.Platform;
import javafx.scene.paint.Color;

import name.ulbricht.albedo.core.edit.Brackets;
import name.ulbricht.albedo.core.highlight.IncrementalHighlighter;
import name.ulbricht.albedo.spi.Highlighter;
import name.ulbricht.albedo.spi.Token;
import name.ulbricht.albedo.spi.TokenType;

import jfx.incubator.scene.control.richtext.SyntaxDecorator;
import jfx.incubator.scene.control.richtext.TextPos;
import jfx.incubator.scene.control.richtext.model.CodeTextModel;
import jfx.incubator.scene.control.richtext.model.RichParagraph;
import jfx.incubator.scene.control.richtext.model.StyleAttributeMap;

/// Colours the text of one model with the highlighter of its language, if it has one, and draws a wavy line below
/// the [Mark]s of problems. [Span]s, such as matching brackets and search matches, get a background, and so do whole
/// lines that differ from a compared text.
///
/// The [CodeArea][jfx.incubator.scene.control.richtext.CodeArea] asks for a paragraph when it shows it, and tells
/// about every change; [IncrementalHighlighter] keeps the states of the line starts. Every token gets the style
/// class of its type, such as `token-keyword`, so the stylesheet colours all languages the same way.
///
/// Nothing here keeps the JavaFX thread busy for long: a line far below the highlighted ones is shown plain at first,
/// and the lines up to it are highlighted in pieces of [#STEP] lines, one piece per pulse, before it is shown again.
final class HighlightDecorator implements SyntaxDecorator {

    /// How many lines beyond the highlighted ones [#inCode] highlights to answer.
    static final int REACH = 500;

    /// How many lines are highlighted at most in one go, while the user waits.
    static final int STEP = IncrementalHighlighter.EAGER_LIMIT;

    // empty for plain text
    private final Optional<IncrementalHighlighter> highlighting;
    private final CodeTextModel model;
    private final IntFunction<List<Mark>> marks;
    private final IntFunction<List<Span>> spans;
    private final IntFunction<Color> backgrounds;
    // the lines shown plain while the lines above them are highlighted, or -1 if none
    private int plainFrom = -1;
    private int plainTo = -1;

    HighlightDecorator(final Optional<Highlighter> highlighter, final CodeTextModel model,
            final IntFunction<List<Mark>> marks, final IntFunction<List<Span>> spans,
            final IntFunction<Color> backgrounds) {
        this.model = model;
        this.backgrounds = backgrounds;
        this.marks = marks;
        this.spans = spans;
        this.highlighting = highlighter.map(known -> new IncrementalHighlighter(known, lines(model)));
    }

    private static IncrementalHighlighter.Lines lines(final CodeTextModel model) {
        return new IncrementalHighlighter.Lines() {

            @Override
            public int count() {
                return model.size();
            }

            @Override
            public String line(final int index) {
                return model.getPlainText(index);
            }
        };
    }

    /// Returns the style class of a type of token.
    ///
    /// @param type the type
    /// @return the style class, such as `token-keyword` or `token-column-1`
    static String styleClass(final TokenType type) {
        return "token-" + type.name().toLowerCase(Locale.ROOT).replace('_', '-');
    }

    @Override
    public RichParagraph createRichParagraph(final CodeTextModel model, final int index) {
        final var text = model.getPlainText(index);
        final var paragraph = RichParagraph.builder();
        final var highlighter = this.highlighting.orElse(null);
        if (highlighter == null || index - highlighter.known() > STEP) {
            if (highlighter != null) {
                catchUp(index);
            }
            paragraph.addSegment(text);
            return mark(paragraph, index, text).build();
        }
        var position = 0;
        for (final var token : highlighter.tokens(index)) {
            if (token.start() > position) {
                paragraph.addSegment(text.substring(position, token.start()));
            }
            paragraph.addWithStyleNames(text.substring(token.start(), token.end()), styleClass(token.type()));
            position = token.end();
        }
        if (position < text.length() || paragraph.getSegmentCount() == 0) {
            paragraph.addSegment(text.substring(position));
        }
        return mark(paragraph, index, text).build();
    }

    /// Gives a line its background and draws the wavy lines of its marks; a mark of no characters marks the one after
    /// it, or the end.
    private RichParagraph.Builder mark(final RichParagraph.Builder paragraph, final int index, final String text) {
        final var background = this.backgrounds.apply(index);
        if (background != null) {
            paragraph.setParagraphAttributes(StyleAttributeMap.builder().setBackground(background).build());
        }
        if (text.isEmpty()) {
            // an empty line has no character to draw below
            return paragraph;
        }
        for (final var span : this.spans.apply(index)) {
            final var end = Math.min(span.end(), text.length());
            if (span.start() < end) {
                paragraph.addHighlight(span.start(), end - span.start(), span.styleClass());
            }
        }
        for (final var mark : this.marks.apply(index)) {
            final var start = Math.min(mark.start(), text.length() - 1);
            final var length = Math.max(1, Math.min(mark.end(), text.length()) - start);
            paragraph.addWavyUnderline(start, length, mark.styleClass());
        }
        return paragraph;
    }

    /// Returns a test whether a character is code, not part of a string or a comment, as far as the lines are
    /// highlighted already; it highlights nothing for the question. It keeps the tokens of the line it was asked
    /// about last and finds a token by binary search, so a long line with many brackets stays quick.
    ///
    /// @return the test, for one search of brackets
    Brackets.Position code() {
        return code(false);
    }

    /// Returns a test whether a character is code, like [#code()], but it highlights the lines it is asked about
    /// first, if they are at most [#REACH] lines beyond the highlighted ones; a character further down counts as
    /// not code.
    ///
    /// @return the test, for one search of brackets
    Brackets.Position codeNear() {
        return code(true);
    }

    private Brackets.Position code(final boolean near) {
        if (this.highlighting.isEmpty()) {
            return Brackets.Position.ALL;
        }
        final var highlighter = this.highlighting.get();
        // counted from the lines highlighted when the search starts, so it does not run on with them
        final var limit = highlighter.known() + REACH;
        return new Brackets.Position() {

            private int line = -1;
            private List<Token> tokens = List.of();

            @Override
            public boolean test(final int index, final int column) {
                if (near && index >= limit) {
                    return false;
                }
                if (!near && index >= highlighter.known() - 1) {
                    return true;
                }
                if (index != this.line) {
                    this.line = index;
                    this.tokens = highlighter.tokens(index);
                }
                var low = 0;
                var high = this.tokens.size() - 1;
                while (low <= high) {
                    final var middle = (low + high) >>> 1;
                    final var token = this.tokens.get(middle);
                    if (column < token.start()) {
                        high = middle - 1;
                    } else if (column >= token.end()) {
                        low = middle + 1;
                    } else {
                        return token.type() != TokenType.STRING && token.type() != TokenType.COMMENT
                                && token.type() != TokenType.CODE;
                    }
                }
                return true;
            }
        };
    }

    /// Tells whether a place between two characters is in code, not inside a string or a comment. Unlike [#code()],
    /// it highlights the lines up to the place first, if they are at most [#REACH] lines beyond the highlighted ones;
    /// a place further down counts as not code.
    ///
    /// @param line the index of the line
    /// @param column the column of the place
    /// @param length the length of the line
    /// @return `true` if the character before or after the place is code
    boolean inCode(final int line, final int column, final int length) {
        if (this.highlighting.isEmpty()) {
            return true;
        }
        final var highlighter = this.highlighting.get();
        if (line >= highlighter.known() + REACH) {
            return false;
        }
        final var tokens = highlighter.tokens(line);
        if (column == 0) {
            return code(tokens, 0);
        }
        return code(tokens, column - 1) || column < length && code(tokens, column);
    }

    /// Tells whether a line is literal code: its first character that is not white space is [TokenType#CODE]. Like
    /// [#inCode] it highlights the lines up to it first, if they are at most [#REACH] lines beyond the highlighted
    /// ones; a line further down counts as not literal.
    ///
    /// @param line the index of the line
    /// @param text the text of the line
    /// @return `true` if the line is literal code
    boolean literal(final int line, final String text) {
        var column = 0;
        while (column < text.length() && Character.isWhitespace(text.charAt(column))) {
            column++;
        }
        final var first = column;
        return first < text.length() && tokensNear(line).stream()
                .anyMatch(token -> token.type() == TokenType.CODE && first >= token.start() && first < token.end());
    }

    /// Returns the tokens of a line, for growing a selection. Like [#inCode] it highlights the lines up to it first,
    /// if they are at most [#REACH] lines beyond the highlighted ones.
    ///
    /// @param line the index of the line
    /// @return the tokens, empty if the line is too far down or nothing is highlighted
    List<Token> tokensNear(final int line) {
        if (this.highlighting.isEmpty() || line >= this.highlighting.get().known() + REACH) {
            return List.of();
        }
        return this.highlighting.get().tokens(line);
    }

    /// Tells whether the character in a column is not part of a string, a comment or code within text.
    private static boolean code(final List<Token> tokens, final int column) {
        return tokens.stream().filter(token -> column >= token.start() && column < token.end()).findFirst()
                .map(token -> token.type() != TokenType.STRING && token.type() != TokenType.COMMENT
                        && token.type() != TokenType.CODE).orElse(true);
    }

    @Override
    public void handleChange(final CodeTextModel model, final TextPos start, final TextPos end,
            final int charsTop, final int linesAdded, final int charsBottom) {
        if (this.highlighting.isEmpty()) {
            return;
        }
        final var first = start.index();
        final var repaintEnd = this.highlighting.get().edited(first, end.index() - first, linesAdded);
        // the changed lines are shown again anyway; lines below them whose start state changed are not
        final var below = first + linesAdded + 1;
        if (repaintEnd > below) {
            // after the change has reached the view, which still has the old lines while this method runs
            Platform.runLater(() -> {
                final var size = model.size();
                if (below < size) {
                    final var stop = repaintEnd < size ? TextPos.ofLeading(repaintEnd, 0) : model.getDocumentEnd();
                    model.fireStyleChangeEvent(TextPos.ofLeading(below, 0), stop);
                }
            });
        }
    }

    /// Shows a line plain for now and highlights the lines above it in the background of the pulses.
    private void catchUp(final int index) {
        final var started = this.plainFrom >= 0;
        this.plainFrom = started ? Math.min(this.plainFrom, index) : index;
        this.plainTo = Math.max(this.plainTo, index);
        if (!started) {
            Platform.runLater(this::step);
        }
    }

    private void step() {
        if (this.model.getDecorator() != this) {
            // the language changed meanwhile
            this.plainFrom = -1;
            this.plainTo = -1;
            return;
        }
        final var size = this.model.size();
        final var target = Math.min(this.plainTo, size - 1);
        if (this.highlighting.orElseThrow().advance(STEP) <= target) {
            Platform.runLater(this::step);
            return;
        }
        final var from = Math.min(this.plainFrom, target);
        this.plainFrom = -1;
        this.plainTo = -1;
        final var stop = target + 1 < size ? TextPos.ofLeading(target + 1, 0) : this.model.getDocumentEnd();
        this.model.fireStyleChangeEvent(TextPos.ofLeading(from, 0), stop);
    }
}
