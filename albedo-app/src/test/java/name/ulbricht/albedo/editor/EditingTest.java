package name.ulbricht.albedo.editor;

import static name.ulbricht.albedo.FxTesting.onFx;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.OptionalInt;

import javafx.event.Event;
import javafx.scene.Scene;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyEvent;
import javafx.scene.layout.StackPane;

import name.ulbricht.albedo.core.edit.Search.Match;
import name.ulbricht.albedo.core.testing.TestHighlighter;
import name.ulbricht.albedo.core.testing.TestLanguage;
import name.ulbricht.albedo.spi.Completer;
import name.ulbricht.albedo.spi.Continuer.Continuation;
import name.ulbricht.albedo.spi.IndentRule;
import name.ulbricht.albedo.spi.Severity;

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
    void aContinuerBeginsTheNextLineOrReplacesTheLine() throws Exception {
        final var result = onFx(() -> {
            final var editor = editor("  * a");
            editor.editingRules(editor.editingRules().withContinuer((before, _) -> Optional.of(before.endsWith("* ")
                    ? Continuation.replace("") : Continuation.next("  * "))));
            editor.area().select(TextPos.ofLeading(0, 5));
            editor.newLine();
            final var continued = List.of(editor.text(), caret(editor));
            editor.newLine();
            return List.of(continued, List.of(editor.text(), caret(editor)));
        });
        assertEquals(List.of(List.of("  * a\n  * ", "1:4"), List.of("  * a\n", "1:0")), result);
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
    void withTabsALevelOfSpacesIsAsWideAsATab() throws Exception {
        final var texts = onFx(() -> {
            final var editor = editor("      a\n\t\tb\n  c");
            editor.editingRules(editor.editingRules().withIndent(IndentRule.keep("\t")));
            editor.tabSize(OptionalInt.of(4));
            editor.area().select(TextPos.ZERO, TextPos.ofLeading(2, 1));
            editor.indent(true);
            final var shifted = editor.text();
            editor.load("        ");
            editor.area().select(TextPos.ofLeading(0, 8));
            type(editor, "}");
            return List.of(shifted, editor.text());
        });
        assertEquals(List.of("  a\n\tb\nc", "    }"), texts);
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

    @Test
    void anotherTextDoesNotShowTheMatchesOfTheOneBefore() throws Exception {
        final var spans = onFx(() -> {
            final var editor = editor("one two");
            editor.showMatches(List.of(new Match(0, 0, 3)));
            editor.showFile("two one");
            return editor.spansOf(0);
        });
        assertEquals(List.of(), spans);
    }

    @Test
    void linesAreDuplicatedMovedAndDeletedWithTheCaret() throws Exception {
        final var steps = onFx(() -> {
            final var editor = editor("a\nb\nc");
            editor.area().select(TextPos.ofLeading(0, 1));
            final var result = new ArrayList<String>();
            final Runnable note = () -> result.add(editor.text() + "@" + caret(editor));
            editor.moveLines(false);
            note.run();
            editor.duplicateLines();
            note.run();
            editor.deleteLines();
            note.run();
            editor.area().select(TextPos.ofLeading(0, 0));
            editor.moveLines(true);
            note.run();
            editor.area().select(TextPos.ofLeading(2, 1));
            editor.deleteLines();
            note.run();
            return result;
        });
        assertEquals(List.of("b\na\nc@1:1", "b\na\na\nc@2:1", "b\na\nc@2:1", "b\na\nc@0:0", "b\na@1:1"), steps);
    }

    @Test
    void theSelectionMovesWithItsLines() throws Exception {
        final var result = onFx(() -> {
            final var editor = editor("a\nb\nc\nd");
            // the selection ends at the start of a line, which is not moved
            editor.area().select(TextPos.ofLeading(1, 1), TextPos.ofLeading(3, 0));
            editor.moveLines(true);
            final var selection = editor.area().getSelection();
            return editor.text() + "@" + selection.getAnchor().index() + ":" + selection.getAnchor().offset() + "-"
                    + selection.getCaret().index() + ":" + selection.getCaret().offset();
        });
        assertEquals("b\nc\na\nd@0:1-2:0", result);
    }

    @Test
    void movingLinesIsOneEditThatCanBeUndone() throws Exception {
        final var texts = onFx(() -> {
            final var editor = new EditorView();
            // the area undoes through its skin, which it gets with the style sheets of a scene
            new Scene(new StackPane(editor.area())).getRoot().applyCss();
            editor.load("a\nb\nc");
            editor.area().select(TextPos.ofLeading(2, 0));
            editor.moveLines(true);
            final var moved = editor.text();
            editor.area().undo();
            return List.of(moved, editor.text());
        });
        assertEquals(List.of("a\nc\nb", "a\nb\nc"), texts);
    }

    @Test
    void thereIsNothingToUndoOrRedoInATextThatWasLoaded() throws Exception {
        final var text = onFx(() -> {
            final var editor = new EditorView();
            new Scene(new StackPane(editor.area())).getRoot().applyCss();
            editor.load("a\nb");
            editor.area().redo();
            editor.area().undo();
            return editor.text();
        });
        assertEquals("a\nb", text);
    }

    @Test
    void theShortcutOfDuplicatingIsLeftToTheMenu() throws Exception {
        final var text = onFx(() -> {
            final var editor = new EditorView();
            new Scene(new StackPane(editor.area())).getRoot().applyCss();
            editor.load("a\nb");
            editor.area().select(TextPos.ofLeading(0, 0));
            // the shortcut key is Command on macOS and Control elsewhere
            final var mac = System.getProperty("os.name").startsWith("Mac");
            Event.fireEvent(editor.area(),
                    new KeyEvent(KeyEvent.KEY_PRESSED, "", "", KeyCode.D, false, !mac, false, mac));
            return editor.text();
        });
        assertEquals("a\nb", text, "the area deletes a line with it by default");
    }

    @Test
    void theProblemsAreVisitedOneAfterTheOther() throws Exception {
        final var selections = onFx(() -> {
            final var editor = editor("bad\nfine\nhello world");
            editor.marks(List.of(new Mark(0, 0, 3, Severity.ERROR, "a"), new Mark(2, 0, 5, Severity.WARNING, "b"),
                    new Mark(2, 11, 11, Severity.ERROR, "c")));
            editor.area().select(TextPos.ofLeading(0, 0));
            final var result = new ArrayList<String>();
            for (var step = 0; step < 4; step++) {
                editor.nextMark(false);
                result.add(selection(editor));
            }
            editor.nextMark(true);
            result.add(selection(editor));
            return result;
        });
        assertEquals(List.of("0:0-0:3", "2:0-2:5", "2:11-2:11", "0:0-0:3", "2:11-2:11"), selections);
    }

    @Test
    void theMessagesOfTheProblemsAtACharacterAreJoined() throws Exception {
        final var messages = onFx(() -> {
            final var editor = editor("bad\nfine");
            editor.marks(List.of(new Mark(0, 0, 3, Severity.ERROR, "first"), new Mark(0, 2, 2, Severity.WARNING,
                    "second")));
            return List.of(editor.problemsAt(0, 2), editor.problemsAt(0, 0), editor.problemsAt(1, 0),
                    editor.problemsAt(5, 0));
        });
        assertEquals(List.of("first\nsecond", "first", "", ""), messages);
    }

    @Test
    void anEditorThatIsNotEditableKeepsItsLines() throws Exception {
        final var text = onFx(() -> {
            final var editor = editor("a\nb");
            editor.area().setEditable(false);
            editor.area().select(TextPos.ofLeading(0, 0));
            editor.duplicateLines();
            editor.moveLines(false);
            editor.deleteLines();
            return editor.text();
        });
        assertEquals("a\nb", text);
    }

    @Test
    void theMessagesFollowTheMarkAndGoWithIt() throws Exception {
        final var shown = onFx(() -> {
            final var editor = editor("one\ntwo");
            final var first = new Mark(0, 0, 3, Severity.WARNING, "same");
            final var second = new Mark(1, 0, 3, Severity.WARNING, "same");
            editor.marks(List.of(first, second));
            final var result = new ArrayList<List<Mark>>();
            editor.showProblemsAt(0, 1);
            result.add(editor.problemsShown());
            editor.showProblemsAt(1, 1);
            result.add(editor.problemsShown());
            editor.marks(List.of(first));
            result.add(editor.problemsShown());
            return result;
        });
        assertEquals(List.of(List.of(new Mark(0, 0, 3, Severity.WARNING, "same")),
                List.of(new Mark(1, 0, 3, Severity.WARNING, "same")), List.of()), shown,
                "the same message at another mark is shown there, and new marks hide it");
    }

    @Test
    void spacesAndTabsAreDrawnOnlyWhileTheyAreShown() throws Exception {
        final var spans = onFx(() -> {
            final var editor = editor("a b\tc");
            final var hidden = editor.spansOf(0);
            editor.showWhitespace(true);
            final var follower = new EditorView();
            follower.whitespaceOf(editor);
            return List.of(hidden, editor.spansOf(0), List.of(follower.whitespaceShown()));
        });
        assertEquals(List.of(List.of(), List.of(new Span(1, 2, "whitespace-space"), new Span(3, 4, "whitespace-tab")),
                List.of(true)), spans);
    }

    @Test
    void manyMatchesLeaveTheWhitespaceDrawn() throws Exception {
        final var whitespace = onFx(() -> {
            final var editor = editor("x ".repeat(2000));
            final var matches = new ArrayList<Match>();
            for (var column = 0; column < 4000; column += 2) {
                matches.add(new Match(0, column, column + 1));
            }
            editor.showMatches(matches);
            editor.showWhitespace(true);
            return editor.spansOf(0).stream().filter(span -> span.styleClass().startsWith("whitespace")).count();
        });
        assertEquals(1000, whitespace, "the matches take none of their place, and their own limit holds");
    }

    @Test
    void anEditorThatIsComparedWrapsItsLinesAgainAfterwards() throws Exception {
        final var wrapped = onFx(() -> {
            final var editor = editor("text");
            final var result = new ArrayList<Boolean>();
            editor.wrap(true);
            result.add(editor.area().isWrapText());
            editor.suspendWrap(true);
            result.add(editor.area().isWrapText());
            result.add(editor.wraps());
            editor.suspendWrap(false);
            result.add(editor.area().isWrapText());
            return result;
        });
        assertEquals(List.of(true, false, true, true), wrapped);
    }

    @Test
    void bracketsAndQuotesAreClosedAndTheirPartnersTypedOver() throws Exception {
        final var seen = onFx(() -> {
            final var editor = editor("");
            final var result = new ArrayList<String>();
            type(editor, "f(\"a");
            result.add(editor.text() + " " + caret(editor));
            type(editor, "\")");
            result.add(editor.text() + " " + caret(editor));
            type(editor, ")");
            result.add(editor.text() + " " + caret(editor));
            return result;
        });
        assertEquals(List.of("f(\"a\") 0:4", "f(\"a\") 0:6", "f(\"a\")) 0:7"), seen,
                "a partner typed over once is not typed over again");
    }

    @Test
    void tabInsertsOneLevelAndTheCaretFollows() throws Exception {
        final var seen = onFx(() -> {
            final var editor = editor("ab");
            final var result = new ArrayList<String>();
            editor.area().select(TextPos.ofLeading(0, 1));
            press(editor, KeyCode.TAB);
            result.add(editor.text() + "@" + caret(editor));
            type(editor, "x");
            result.add(editor.text());
            editor.area().select(TextPos.ZERO, TextPos.ofLeading(0, 1));
            press(editor, KeyCode.TAB);
            result.add(editor.text() + "@" + caret(editor));
            return result;
        });
        assertEquals(List.of("a  b@0:3", "a  xb", "    xb@0:2"), seen, "a selection in one line is replaced");
    }

    @Test
    void backspaceDeletesAnEmptyPairAndASelectionIsEnclosed() throws Exception {
        final var seen = onFx(() -> {
            final var editor = editor("x");
            final var result = new ArrayList<String>();
            editor.area().select(TextPos.ofLeading(0, 1));
            type(editor, "(");
            press(editor, KeyCode.BACK_SPACE);
            result.add(editor.text() + " " + caret(editor));
            editor.area().select(TextPos.ZERO, TextPos.ofLeading(0, 1));
            type(editor, "{");
            result.add(editor.text() + " " + selection(editor));
            return result;
        });
        assertEquals(List.of("x 0:1", "{x} 0:1-0:2"), seen);
    }

    @Test
    void aCompletionReplacesTheLineStartAsOneEdit() throws Exception {
        final var seen = onFx(() -> {
            final var editor = editor("<a>\n    x");
            // the area undoes through its skin, which it gets with the style sheets of a scene
            new Scene(new StackPane(editor.area())).getRoot().applyCss();
            editor.editingRules(editor.editingRules().withCompletion("</",
                    (_, _, _) -> Optional.of(new Completer.Result("a>", Optional.of("")))));
            editor.area().select(TextPos.ofLeading(1, 5));
            press(editor, KeyCode.ENTER);
            type(editor, "</");
            final var result = new ArrayList<String>(List.of(editor.text(), caret(editor)));
            editor.area().undo();
            result.add(editor.text());
            return result;
        });
        assertEquals(List.of("<a>\n    x\n</a>", "2:4", "<a>\n    x\n    <"), seen,
                "the line gets the indentation of the completion, and undo takes back both at once");
    }

    @Test
    void theSelectionGrowsAndShrinksStepByStep() throws Exception {
        final var seen = onFx(() -> {
            final var editor = editor("f(ab, c)\nnext");
            editor.area().select(TextPos.ofLeading(0, 3));
            final var steps = new ArrayList<String>();
            for (var step = 0; step < 5; step++) {
                editor.expandSelection();
                steps.add(selection(editor));
            }
            for (var step = 0; step < 6; step++) {
                editor.shrinkSelection();
                steps.add(selection(editor));
            }
            return steps;
        });
        assertEquals(List.of("0:2-0:4", "0:2-0:7", "0:1-0:8", "0:0-0:8", "0:0-1:4",
                "0:0-0:8", "0:1-0:8", "0:2-0:7", "0:2-0:4", "0:3-0:3", "0:3-0:3"), seen,
                "word, content of the brackets, the brackets, the line, all; then back to the caret");
    }

    @Test
    void aHighlightedTokenIsAStepAndItsBracketsDoNotCount() throws Exception {
        final var seen = onFx(() -> {
            final var editor = editor("f(a /* b (c) */, d)");
            editor.highlighter(Optional.of(new TestHighlighter()));
            editor.area().select(TextPos.ofLeading(0, 10));
            final var steps = new ArrayList<String>();
            for (var step = 0; step < 3; step++) {
                editor.expandSelection();
                steps.add(selection(editor));
            }
            return steps;
        });
        assertEquals(List.of("0:10-0:11", "0:4-0:15", "0:2-0:18"), seen,
                "the word, the comment, the content of the brackets outside the comment");
    }

    @Test
    void anEditOrAnotherSelectionEndsTheSteps() throws Exception {
        final var seen = onFx(() -> {
            final var editor = editor("f(ab, c)");
            editor.area().select(TextPos.ofLeading(0, 3));
            editor.expandSelection();
            editor.expandSelection();
            editor.area().select(TextPos.ofLeading(0, 6), TextPos.ofLeading(0, 7));
            editor.shrinkSelection();
            final var moved = selection(editor);
            editor.area().select(TextPos.ofLeading(0, 3));
            editor.expandSelection();
            editor.area().appendText("!");
            editor.shrinkSelection();
            return List.of(moved, selection(editor));
        });
        assertEquals(List.of("0:6-0:7", "0:2-0:4"), seen, "the steps end, and shrinking leaves the selection");
    }

    @Test
    void nothingIsClosedWhileItIsSwitchedOff() throws Exception {
        final var text = onFx(() -> {
            final var editor = editor("");
            editor.autoClose(false);
            type(editor, "(\"");
            press(editor, KeyCode.BACK_SPACE);
            return editor.text();
        });
        assertEquals("(\"", text, "Backspace is left to the area, which the test does not show");
    }

    /// Types characters as the keyboard does, each one inserted by the area unless the editor takes it.
    private static void type(final EditorView editor, final String text) {
        final var area = editor.area();
        for (final var character : text.split("")) {
            final var unchanged = editor.text();
            final var before = area.getCaretPosition();
            Event.fireEvent(area, new KeyEvent(KeyEvent.KEY_TYPED, character, "", KeyCode.UNDEFINED, false, false,
                    false, false));
            // the area has no skin in the test and inserts nothing itself
            if (unchanged.equals(editor.text()) && before.equals(area.getCaretPosition())) {
                final var caret = area.getCaretPosition();
                area.replaceText(caret, caret, character);
                area.select(TextPos.ofLeading(caret.index(), caret.offset() + 1));
            }
        }
    }

    private static void press(final EditorView editor, final KeyCode code) {
        Event.fireEvent(editor.area(), new KeyEvent(KeyEvent.KEY_PRESSED, "", "", code, false, false, false, false));
    }

    private static String caret(final EditorView editor) {
        final var caret = editor.area().getCaretPosition();
        return caret.index() + ":" + caret.offset();
    }

    private static String selection(final EditorView editor) {
        final var selection = editor.area().getSelection();
        return selection.getMin().index() + ":" + selection.getMin().offset() + "-" + selection.getMax().index() + ":"
                + selection.getMax().offset();
    }

    private static EditorView editor(final String text) {
        final var editor = new EditorView();
        editor.load(text);
        editor.editingRules(TestLanguage.of("alpha").editingRules());
        return editor;
    }
}
