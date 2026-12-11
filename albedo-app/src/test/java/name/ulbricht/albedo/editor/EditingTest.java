package name.ulbricht.albedo.editor;

import static name.ulbricht.albedo.FxTesting.onFx;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

import java.util.List;

import name.ulbricht.albedo.core.edit.Search.Match;
import name.ulbricht.albedo.core.testing.TestLanguage;

import org.junit.jupiter.api.Test;

import jfx.incubator.scene.control.richtext.TextPos;

final class EditingTest {

    @Test
    void aNewLineIsIndentedAndBreaksBetweenBrackets() throws Exception {
        final var result = onFx(() -> {
            final var editor = editor("  call() {}");
            editor.area().select(TextPos.ofLeading(0, 10));
            editor.newLine();
            final var caret = editor.area().getCaretPosition();
            return List.of(editor.text(), caret.index() + ":" + caret.offset());
        });
        assertEquals(List.of("  call() {\n    \n  }", "1:4"), result);
    }

    @Test
    void linesAreCommentedOutAndInAgain() throws Exception {
        final var texts = onFx(() -> {
            final var editor = editor("a\n  b\nc");
            editor.area().select(TextPos.ofLeading(0, 0), TextPos.ofLeading(2, 0));
            editor.toggleComment();
            final var commented = editor.text();
            editor.toggleComment();
            return List.of(commented, editor.text());
        });
        assertEquals(List.of("// a\n//   b\nc", "a\n  b\nc"), texts, "a selection to a line start leaves it out");
    }

    @Test
    void blankLinesStayUnmodified() throws Exception {
        final var modified = onFx(() -> {
            final var editor = editor("\n\n");
            editor.area().select(TextPos.ZERO, TextPos.ofLeading(1, 0));
            editor.toggleComment();
            return editor.modifiedProperty().get();
        });
        assertFalse(modified);
    }

    @Test
    void selectedLinesMoveByOneLevel() throws Exception {
        final var texts = onFx(() -> {
            final var editor = editor("a\nb");
            // selectAll needs the skin, which the area has only in a window
            editor.area().select(TextPos.ZERO, TextPos.ofLeading(1, 1));
            editor.indent(false);
            final var deeper = editor.text();
            editor.indent(true);
            editor.indent(true);
            return List.of(deeper, editor.text());
        });
        assertEquals(List.of("  a\n  b", "a\nb"), texts);
    }

    @Test
    void theBracketAtTheCaretAndItsPartnerGetABackground() throws Exception {
        final var spans = onFx(() -> {
            final var editor = editor("f(a, {\n})");
            editor.area().select(TextPos.ofLeading(1, 1));
            return List.of(editor.spansOf(0), editor.spansOf(1));
        });
        assertEquals(List.of(List.of(new Span(5, 6, "bracket-match")), List.of(new Span(0, 1, "bracket-match"))),
                spans);
    }

    @Test
    void searchMatchesGetABackground() throws Exception {
        final var spans = onFx(() -> {
            final var editor = editor("one two one\ntwo\none");
            editor.showMatches(List.of(new Match(0, 0, 3), new Match(0, 8, 11), new Match(2, 0, 3)));
            final var shown = List.of(editor.spansOf(0), editor.spansOf(1), editor.spansOf(2));
            editor.showMatches(List.of());
            return List.of(shown, List.of(editor.spansOf(0)));
        });
        assertEquals(List.of(List.of(List.of(new Span(0, 3, "search-match"), new Span(8, 11, "search-match")),
                List.of(), List.of(new Span(0, 3, "search-match"))), List.of(List.of())), spans);
    }

    private static EditorView editor(final String text) {
        final var editor = new EditorView();
        editor.load(text);
        editor.editingRules(TestLanguage.of("alpha").editingRules());
        return editor;
    }
}
