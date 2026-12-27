package name.ulbricht.albedo.editor;

import static name.ulbricht.albedo.FxTesting.eventually;
import static name.ulbricht.albedo.FxTesting.onFx;
import static name.ulbricht.albedo.FxTesting.runOnFx;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.IntStream;

import javafx.scene.Scene;
import javafx.scene.control.MenuItem;
import javafx.scene.control.SeparatorMenuItem;
import javafx.scene.layout.StackPane;
import javafx.scene.paint.Color;

import name.ulbricht.albedo.Messages;
import name.ulbricht.albedo.core.testing.TestHighlighter;
import name.ulbricht.albedo.spi.Fix;
import name.ulbricht.albedo.spi.Severity;
import name.ulbricht.albedo.spi.TokenType;

import org.junit.jupiter.api.Test;

import jfx.incubator.scene.control.richtext.TextPos;
import jfx.incubator.scene.control.richtext.model.StyleAttributeMap;

final class EditorViewTest {

    @Test
    void theStylesheetColoursEveryTypeOfToken() throws Exception {
        try (var in = EditorView.class.getResourceAsStream("/name/ulbricht/albedo/albedo.css")) {
            final var css = new String(in.readAllBytes(), StandardCharsets.UTF_8).replace("\r\n", "\n");
            for (final var type : TokenType.values()) {
                final var rule = ".editor Text." + HighlightDecorator.styleClass(type);
                assertTrue(css.contains(rule + " {") || css.contains(rule + ",\n"), rule);
            }
        }
    }

    @Test
    void tokensBecomeSegmentsWithTheStyleClassOfTheirType() throws Exception {
        assertEquals("token-keyword", HighlightDecorator.styleClass(TokenType.KEYWORD));
        assertEquals("token-punctuation", HighlightDecorator.styleClass(TokenType.PUNCTUATION));
        assertEquals("token-warning", HighlightDecorator.styleClass(TokenType.WARNING));
        assertEquals("token-heading", HighlightDecorator.styleClass(TokenType.HEADING));
        assertEquals("token-header-6", HighlightDecorator.styleClass(TokenType.HEADER_6));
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
        runOnFx(() -> {
            editor.area().getModel().addListener(change -> {
                if (!change.isEdit()) {
                    repainted.add(change.getStart().index());
                }
            });
            editor.area().insertText(TextPos.ZERO, "/*", StyleAttributeMap.EMPTY);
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
    void marksMoveWithTheirLinesAndVanishWithAnEditOfTheirLine() throws Exception {
        final var marks = onFx(() -> {
            final var editor = new EditorView();
            editor.load("one\ntwo\nthree");
            editor.marks(List.of(new Mark(0, 0, 3, Severity.ERROR, "a"), new Mark(2, 0, 5, Severity.WARNING, "b")));
            editor.area().insertText(TextPos.ofLeading(1, 0), "new\n", StyleAttributeMap.EMPTY);
            final var moved = editor.marksProperty().get();
            editor.area().insertText(TextPos.ofLeading(3, 1), "x", StyleAttributeMap.EMPTY);
            return List.of(moved, editor.marksProperty().get());
        });
        assertEquals(List.of(new Mark(0, 0, 3, Severity.ERROR, "a"), new Mark(3, 0, 5, Severity.WARNING, "b")),
                marks.get(0), "the mark above the edit stays, the one below moves down");
        assertEquals(List.of(new Mark(0, 0, 3, Severity.ERROR, "a")), marks.get(1), "its line was edited");
    }

    @Test
    void aLargeEditShowsItsModelAndCountsAsModified() throws Exception {
        final var state = onFx(() -> {
            final var editor = new EditorView();
            editor.load("one\ntwo");
            final var text = "x".repeat(TextEdit.LARGE + 1);
            editor.apply(TextEdit.of(editor.lines(), text).orElseThrow());
            return List.of(editor.text().length() == text.length(), editor.isModified(),
                    editor.area().getModel().isUndoable());
        });
        assertEquals(List.of(true, true, false), state);
    }

    @Test
    void replacingTheTextCanBeUndone() throws Exception {
        final var texts = onFx(() -> {
            final var editor = new EditorView();
            editor.load("one\ntwo");
            editor.moveTo(1, 2);
            editor.apply(TextEdit.of(editor.lines(), "ONE\nTWO\nTHREE").orElseThrow());
            final var replaced = editor.text();
            final var caret = editor.area().getCaretPosition();
            // the area undoes through its skin, which it has only in a window
            editor.area().getModel().undo(null);
            return List.of(replaced, caret.index() + ":" + caret.offset(), editor.text());
        });
        assertEquals(List.of("ONE\nTWO\nTHREE", "1:2", "one\ntwo"), texts);
    }

    @Test
    void undoAndRedoBackToTheSavedTextIsNoModification() throws Exception {
        final var states = onFx(() -> {
            final var editor = new EditorView();
            // the area undoes through its skin, which it gets with the style sheets of a scene
            new Scene(new StackPane(editor.area())).getRoot().applyCss();
            editor.load("one");
            final var modified = new ArrayList<String>();
            final Runnable note = () -> modified.add(editor.text() + ":" + editor.isModified());
            type(editor, "1");
            editor.saved(editor.state());
            type(editor, "2");
            note.run();
            editor.area().undo();
            note.run();
            editor.area().undo();
            note.run();
            editor.area().redo();
            note.run();
            editor.area().redo();
            note.run();
            editor.area().undo();
            type(editor, "3");
            note.run();
            editor.area().undo();
            note.run();
            editor.markModified();
            note.run();
            editor.area().undo();
            editor.area().redo();
            note.run();
            return modified;
        });
        assertEquals(List.of("one12:true", "one1:false", "one:true", "one1:false", "one12:true", "one13:true",
                "one1:false", "one1:true", "one1:true"), states);
    }

    private static void type(final EditorView editor, final String text) {
        final var end = editor.area().getDocumentEnd();
        editor.area().replaceText(end, end, text);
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

    @Test
    void differentLinesGetABackgroundAndDifferentCharactersAHighlight() throws Exception {
        final var result = onFx(() -> {
            final var editor = new EditorView();
            editor.load("same\nchanged line\nsame");
            editor.showDifferences(Map.of(1, Color.LIGHTBLUE), List.of(new Difference(1, 0, 7)));
            final var shown = List.of(background(editor, 0), background(editor, 1), editor.spansOf(1));
            editor.showDifferences(Map.of(), List.of());
            return List.of(shown, List.of(background(editor, 1), editor.spansOf(1)));
        });
        assertEquals(List.of(Optional.empty(), Optional.of(Color.LIGHTBLUE), List.of(new Span(0, 7, "diff-char"))),
                result.get(0));
        assertEquals(List.of(Optional.empty(), List.of()), result.get(1), "no longer compared");
    }

    @Test
    void theFixesFitTheTextOnlyUntilItIsEdited() throws Exception {
        final var fix = Fix.delete("Remove", 4, 3);
        final var state = onFx(() -> {
            final var editor = new EditorView();
            editor.load("one\ntwo");
            final var before = editor.marksCurrent();
            editor.marks(List.of(new Mark(1, 0, 3, Severity.WARNING, "w", List.of(fix))));
            final var checked = List.of(editor.marksCurrent(), editor.fixesAt(1, 1), editor.fixesAt(0, 0));
            editor.moveTo(1, 3);
            final var atCaret = editor.fixesAtCaret();
            editor.area().insertText(TextPos.ofLeading(0, 0), "x", StyleAttributeMap.EMPTY);
            return List.of(before, checked, atCaret, editor.marksCurrent());
        });
        assertEquals(false, state.get(0), "never checked");
        assertEquals(List.of(true, List.of(fix), List.of()), state.get(1));
        assertEquals(List.of(fix), state.get(2), "the caret behind the mark");
        assertEquals(false, state.get(3), "edited since");
    }

    @Test
    void theContextMenuStartsWithTheFixesWhereTheMouseIs() throws Exception {
        final var fix = Fix.delete("Remove", 4, 3);
        final var picked = new ArrayList<Fix>();
        final var menus = onFx(() -> {
            final var editor = new EditorView();
            editor.load("one\ntwo");
            editor.onFix(picked::add);
            editor.marks(List.of(new Mark(1, 0, 3, Severity.WARNING, "w", List.of(fix))));
            editor.fillContextMenu(TextPos.ofLeading(1, 1));
            final var withFix = texts(editor.contextMenu().getItems());
            final var caret = editor.area().getCaretPosition();
            editor.contextMenu().getItems().getFirst().fire();
            editor.fillContextMenu(TextPos.ofLeading(0, 1));
            final var without = texts(editor.contextMenu().getItems());
            return List.of(withFix, without, List.of(caret));
        });
        assertEquals(List.of("Remove", "-", Messages.get("menu.edit.undo")), menus.get(0).subList(0, 3));
        assertEquals(Messages.get("menu.edit.undo"), menus.get(1).getFirst(), "no fixes in the first line");
        assertEquals(List.of(TextPos.ofLeading(1, 1)), menus.get(2), "the caret goes where the mouse was pressed");
        assertEquals(List.of(fix), picked);
    }

    @Test
    void theContextMenuOffersUndoAndRedoOnlyWhenTheHistoryHasThem() throws Exception {
        final var states = onFx(() -> {
            final var editor = new EditorView();
            new Scene(new StackPane(editor.area())).getRoot().applyCss();
            editor.load("one");
            final var result = new ArrayList<List<Boolean>>();
            final Runnable note = () -> {
                editor.fillContextMenu(TextPos.ZERO);
                final var items = editor.contextMenu().getItems();
                result.add(List.of(items.get(0).isDisable(), items.get(1).isDisable()));
            };
            note.run();
            editor.area().insertText(TextPos.ZERO, "x", StyleAttributeMap.EMPTY);
            note.run();
            editor.area().undo();
            note.run();
            editor.area().redo();
            editor.apply(new TextEdit(0, 0, "two", Optional.of(EditorView.model("two"))));
            note.run();
            return result;
        });
        assertEquals(List.of(List.of(true, true), List.of(false, true), List.of(true, false), List.of(true, true)),
                states, "disabled undo and redo: after loading, after an edit, after its undo, and after a large edit");
    }

    // the labels of menu items, "-" for a separator
    private static List<String> texts(final List<MenuItem> items) {
        return items.stream().map(item -> item instanceof SeparatorMenuItem ? "-" : item.getText()).toList();
    }

    private static Optional<Color> background(final EditorView editor, final int index) {
        return Optional.ofNullable(editor.area().getModel().getParagraph(index).getParagraphAttributes())
                .map(attributes -> attributes.get(StyleAttributeMap.BACKGROUND));
    }

    private static List<String> segments(final EditorView editor, final int index) {
        final var paragraph = editor.area().getModel().getParagraph(index);
        return IntStream.range(0, paragraph.getSegmentCount())
                .mapToObj(segment -> paragraph.getSegment(segment).getText())
                .toList();
    }
}
