package name.ulbricht.albedo.editor;

import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.function.IntFunction;

import javafx.application.Platform;

import name.ulbricht.albedo.core.highlight.IncrementalHighlighter;
import name.ulbricht.albedo.spi.Highlighter;
import name.ulbricht.albedo.spi.TokenType;

import jfx.incubator.scene.control.richtext.SyntaxDecorator;
import jfx.incubator.scene.control.richtext.TextPos;
import jfx.incubator.scene.control.richtext.model.CodeTextModel;
import jfx.incubator.scene.control.richtext.model.RichParagraph;

/// Colours the text of one model with the highlighter of its language, if it has one, and draws a wavy line below
/// the [Mark]s of problems.
///
/// The [CodeArea][jfx.incubator.scene.control.richtext.CodeArea] asks for a paragraph when it shows it, and tells
/// about every change; [IncrementalHighlighter] keeps the states of the line starts. Every token gets the style
/// class of its type, such as `token-keyword`, so the stylesheet colours all languages the same way.
///
/// Nothing here keeps the JavaFX thread busy for long: a line far below the highlighted ones is shown plain at first,
/// and the lines up to it are highlighted in pieces of [#STEP] lines, one piece per pulse, before it is shown again.
final class HighlightDecorator implements SyntaxDecorator {

    /// How many lines are highlighted at most in one go, while the user waits.
    static final int STEP = IncrementalHighlighter.EAGER_LIMIT;

    // empty for plain text
    private final Optional<IncrementalHighlighter> highlighting;
    private final CodeTextModel model;
    private final IntFunction<List<Mark>> marks;
    // the lines shown plain while the lines above them are highlighted, or -1 if none
    private int plainFrom = -1;
    private int plainTo = -1;

    HighlightDecorator(final Optional<Highlighter> highlighter, final CodeTextModel model,
            final IntFunction<List<Mark>> marks) {
        this.model = model;
        this.marks = marks;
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
    /// @return the style class, such as `token-keyword`
    static String styleClass(final TokenType type) {
        return "token-" + type.name().toLowerCase(Locale.ROOT);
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

    /// Draws the wavy lines of the marks of a line; a mark of no characters marks the one after it, or the end.
    private RichParagraph.Builder mark(final RichParagraph.Builder paragraph, final int index, final String text) {
        if (text.isEmpty()) {
            // an empty line has no character to draw below
            return paragraph;
        }
        for (final var mark : this.marks.apply(index)) {
            final var start = Math.min(mark.start(), text.length() - 1);
            final var length = Math.max(1, Math.min(mark.end(), text.length()) - start);
            paragraph.addWavyUnderline(start, length, mark.styleClass());
        }
        return paragraph;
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
