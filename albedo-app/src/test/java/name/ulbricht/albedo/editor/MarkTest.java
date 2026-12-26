package name.ulbricht.albedo.editor;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.Collections;
import java.util.List;
import java.util.Optional;

import name.ulbricht.albedo.spi.Diagnostic;
import name.ulbricht.albedo.spi.Fix;
import name.ulbricht.albedo.spi.Severity;

import org.junit.jupiter.api.Test;

final class MarkTest {

    @Test
    void offsetsBecomeLinesAndColumns() {
        final var lines = List.of("first", "second", "", "fourth");
        assertEquals(List.of(new Mark(0, 1, 3, Severity.ERROR, "a"), new Mark(1, 0, 6, Severity.WARNING, "b"),
                new Mark(1, 6, 6, Severity.ERROR, "end"), new Mark(3, 2, 6, Severity.ERROR, "c")),
                Mark.of(List.of(new Diagnostic(1, 2, Severity.ERROR, "a"), new Diagnostic(6, 6, Severity.WARNING, "b"),
                        new Diagnostic(12, 0, Severity.ERROR, "end"), new Diagnostic(16, 10, Severity.ERROR, "c")),
                        lines));
    }

    @Test
    void aProblemOverSeveralLinesIsMarkedInEach() {
        final var marks = Mark.of(List.of(new Diagnostic(3, 8, Severity.ERROR, "x")), List.of("first", "two", "three"));
        assertEquals(List.of(new Mark(0, 3, 5, Severity.ERROR, "x"), continued(1, 3), continued(2, 1)), marks);
        assertEquals(List.of(new Mark(0, 3, 5, Severity.ERROR, "x")), Mark.problems(marks), "one problem");
    }

    /// Returns the mark of a problem `x` that starts in an earlier line.
    private static Mark continued(final int line, final int end) {
        return new Mark(line, 0, end, Severity.ERROR, "x", List.of(), true);
    }

    @Test
    void theMarksOfProblemsWithinOthersComeInTheOrderOfTheirLines() {
        assertEquals(List.of(new Mark(0, 3, 5, Severity.ERROR, "x"), new Mark(0, 4, 5, Severity.ERROR, "y"),
                continued(1, 3), new Mark(1, 1, 2, Severity.ERROR, "z"), continued(2, 1)),
                Mark.of(List.of(new Diagnostic(3, 8, Severity.ERROR, "x"), new Diagnostic(4, 1, Severity.ERROR, "y"),
                        new Diagnostic(7, 1, Severity.ERROR, "z")), List.of("first", "two", "three")));
    }

    @Test
    void aProblemThatEndsWithTheLineFeedMarksNothingInTheNextLine() {
        assertEquals(List.of(new Mark(0, 3, 5, Severity.ERROR, "x")),
                Mark.of(List.of(new Diagnostic(3, 3, Severity.ERROR, "x")), List.of("first", "two")));
    }

    @Test
    void onlySoManyProblemsAreMarked() {
        final var many = Collections.nCopies(Mark.MAX + 5, new Diagnostic(0, 1, Severity.WARNING, "w"));
        assertEquals(Mark.MAX, Mark.of(many, List.of("text")).size());
        assertEquals(List.of(new Mark(0, 0, 1, Severity.ERROR, "first"), new Mark(1, 0, 1, Severity.ERROR, "second")),
                Mark.of(List.of(new Diagnostic(2, 1, Severity.ERROR, "second"),
                        new Diagnostic(0, 1, Severity.ERROR, "first")), List.of("a", "b")), "in any order");
        assertEquals("mark-warning", Mark.of(many, List.of("text")).getFirst().styleClass());
    }

    @Test
    void theNextMarkFollowsTheSelectionAndTheFirstFollowsTheLast() {
        final var first = new Mark(1, 2, 4, Severity.ERROR, "first");
        final var second = new Mark(1, 6, 6, Severity.ERROR, "second");
        final var third = new Mark(3, 0, 1, Severity.WARNING, "third");
        final var marks = List.of(first, second, third);
        assertEquals(Optional.of(first), Mark.next(marks, 1, 2, true, false), "a mark at the caret");
        assertEquals(Optional.of(second), Mark.next(marks, 1, 2, false, false), "after the selected mark");
        assertEquals(Optional.of(third), Mark.next(marks, 1, 6, true, false), "not a position at the caret again");
        assertEquals(Optional.of(first), Mark.next(marks, 3, 0, false, false));
        assertEquals(Optional.of(second), Mark.next(marks, 3, 0, false, true));
        assertEquals(Optional.of(third), Mark.next(marks, 0, 0, true, true));
        assertEquals(Optional.empty(), Mark.next(List.of(), 0, 0, true, false));
    }

    @Test
    void aMarkOfNoCharactersIsFoundAtTheCharacterAfterIt() {
        final var word = new Mark(0, 1, 3, Severity.ERROR, "word");
        final var end = new Mark(0, 5, 5, Severity.ERROR, "end");
        final var marks = List.of(word, end);
        assertEquals(List.of(), Mark.at(marks, 0, 5));
        assertEquals(List.of(word), Mark.at(marks, 2, 5));
        assertEquals(List.of(), Mark.at(marks, 3, 5));
        assertEquals(List.of(end), Mark.at(marks, 4, 5), "a position at the end marks the last character");
        assertEquals(List.of(), Mark.at(marks, 0, 0), "an empty line shows no mark");
    }

    @Test
    void marksCarryTheFixesOfTheirProblemAndKeepThemWhenMoved() {
        final var fix = Fix.delete("Delete", 3, 8);
        final var marks = Mark.of(List.of(new Diagnostic(3, 8, Severity.ERROR, "x").withFixes(fix)),
                List.of("first", "two", "three"));
        assertEquals(3, marks.size());
        marks.forEach(mark -> assertEquals(List.of(fix), mark.fixes()));
        assertEquals(marks.getLast().continued(), marks.getLast().moved(1).continued());
        final var moved = marks.getFirst().moved(2);
        assertEquals(2, moved.line());
        assertEquals(List.of(fix), moved.fixes());
        assertEquals(List.of(), new Mark(0, 0, 1, Severity.ERROR, "plain").fixes());
    }

    @Test
    void theFixesAtTheCaretComeFromItsMarksOrFromTheLine() {
        final var first = Fix.delete("First", 1, 2);
        final var second = Fix.insert("Second", 6, ";");
        final var shared = Fix.insert("Shared", 0, "#");
        final var word = new Mark(0, 1, 3, Severity.ERROR, "word", List.of(first, shared));
        final var end = new Mark(0, 6, 6, Severity.WARNING, "end", List.of(second, shared));
        final var marks = List.of(word, end);
        assertEquals(List.of(first, shared), Mark.fixesAt(marks, 2, 8), "under the caret");
        assertEquals(List.of(first, shared), Mark.fixesAt(marks, 3, 8), "the character before the caret");
        assertEquals(List.of(first, shared, second), Mark.fixesAt(marks, 5, 8), "elsewhere in the line, each once");
        assertEquals(List.of(second, shared), Mark.fixesAt(marks, 6, 8));
        assertEquals(List.of(), Mark.fixesAt(List.of(), 0, 0));
    }
}
