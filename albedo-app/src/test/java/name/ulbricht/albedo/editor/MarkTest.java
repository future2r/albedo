package name.ulbricht.albedo.editor;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.Collections;
import java.util.List;
import java.util.Optional;

import name.ulbricht.albedo.spi.Diagnostic;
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
        assertEquals(List.of(new Mark(0, 3, 5, Severity.ERROR, "x"), new Mark(1, 0, 3, Severity.ERROR, "x"),
                new Mark(2, 0, 1, Severity.ERROR, "x")),
                Mark.of(List.of(new Diagnostic(3, 8, Severity.ERROR, "x")), List.of("first", "two", "three")));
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
}
