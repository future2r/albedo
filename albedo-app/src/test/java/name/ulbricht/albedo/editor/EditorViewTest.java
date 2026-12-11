package name.ulbricht.albedo.editor;

import static name.ulbricht.albedo.FxTesting.eventually;
import static name.ulbricht.albedo.FxTesting.onFx;
import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.stream.IntStream;

import name.ulbricht.albedo.core.testing.TestHighlighter;
import name.ulbricht.albedo.spi.TokenType;

import org.junit.jupiter.api.Test;

import jfx.incubator.scene.control.richtext.TextPos;
import jfx.incubator.scene.control.richtext.model.StyleAttributeMap;

final class EditorViewTest {

    @Test
    void tokensBecomeSegmentsWithTheStyleClassOfTheirType() throws Exception {
        assertEquals("token-keyword", HighlightDecorator.styleClass(TokenType.KEYWORD));
        assertEquals("token-punctuation", HighlightDecorator.styleClass(TokenType.PUNCTUATION));
        final var segments = onFx(() -> {
            final var editor = new EditorView();
            editor.load("KEY 12 text\n\nplain");
            editor.highlighter(Optional.of(new TestHighlighter()));
            final var highlighted = List.of(segments(editor, 0), segments(editor, 1), segments(editor, 2));
            editor.highlighter(Optional.empty());
            return List.of(highlighted, List.of(segments(editor, 0)));
        });
        assertEquals(List.of(List.of("KEY", " ", "12", " text"), List.of(""), List.of("plain")), segments.get(0));
        assertEquals(List.of(List.of("KEY 12 text")), segments.get(1), "plain text again");
    }

    @Test
    void aLoadedTextKeepsTheHighlighter() throws Exception {
        final var segments = onFx(() -> {
            final var editor = new EditorView();
            editor.highlighter(Optional.of(new TestHighlighter()));
            editor.load(EditorView.model("A b"));
            return segments(editor, 0);
        });
        assertEquals(List.of("A", " b"), segments);
    }

    @Test
    void anOpenedCommentRepaintsTheLinesBelow() throws Exception {
        final var editor = onFx(() -> {
            final var view = new EditorView();
            view.load("a\nB\nc\nD x");
            view.highlighter(Optional.of(new TestHighlighter()));
            IntStream.range(0, 4).forEach(line -> segments(view, line));
            return view;
        });
        final var repainted = new ArrayList<Integer>();
        onFx(() -> {
            editor.area().getModel().addListener(change -> {
                if (!change.isEdit()) {
                    repainted.add(change.getStart().index());
                }
            });
            editor.area().insertText(TextPos.ZERO, "/*", StyleAttributeMap.EMPTY);
            return null;
        });
        eventually("the lines below are shown again", () -> repainted.contains(1));
        assertEquals(List.of("D x"), onFx(() -> segments(editor, 3)), "now inside the comment");
    }

    @Test
    void aLineFarBelowIsShownPlainUntilTheLinesAboveAreHighlighted() throws Exception {
        final var repainted = new ArrayList<Integer>();
        final var editor = onFx(() -> {
            final var view = new EditorView();
            view.load(String.join("\n", Collections.nCopies(5 * HighlightDecorator.STEP, "KEY x")));
            view.highlighter(Optional.of(new TestHighlighter()));
            view.area().getModel().addListener(change -> {
                if (!change.isEdit()) {
                    repainted.add(change.getStart().index());
                }
            });
            return view;
        });
        final var last = 5 * HighlightDecorator.STEP - 1;
        assertEquals(List.of("KEY x"), onFx(() -> segments(editor, last)), "plain at first");
        eventually("shown again once the lines above are known", () -> repainted.contains(last));
        assertEquals(List.of("KEY", " x"), onFx(() -> segments(editor, last)));
    }

    @Test
    void theHeadIsTheStartOfTheText() throws Exception {
        final var heads = onFx(() -> {
            final var editor = new EditorView();
            editor.load("first\nsecond\nthird");
            return List.of(editor.head(9), editor.head(100));
        });
        assertEquals(List.of("first\nsec", "first\nsecond\nthird"), heads);
    }

    private static List<String> segments(final EditorView editor, final int index) {
        final var paragraph = editor.area().getModel().getParagraph(index);
        return IntStream.range(0, paragraph.getSegmentCount())
                .mapToObj(segment -> paragraph.getSegment(segment).getText())
                .toList();
    }
}
