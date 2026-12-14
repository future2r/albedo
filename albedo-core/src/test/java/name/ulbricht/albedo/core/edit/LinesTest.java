package name.ulbricht.albedo.core.edit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import name.ulbricht.albedo.core.edit.Lines.Change;

import org.junit.jupiter.api.Test;

final class LinesTest {

    private static final List<String> TEXT = List.of("a", "b", "c", "d");

    @Test
    void duplicatedLinesFollowThemselvesAndTheSelectionGoesToTheCopy() {
        assertEquals(new Change(1, 2, List.of("b", "c", "b", "c"), 2), Lines.duplicate(TEXT, 1, 2));
        assertEquals(List.of("a", "b", "c", "b", "c", "d"), apply(TEXT, Lines.duplicate(TEXT, 1, 2)));
        assertEquals(List.of("", ""), apply(List.of(""), Lines.duplicate(List.of(""), 0, 0)),
                "the empty line of an empty text");
    }

    @Test
    void linesMovePastTheirNeighbour() {
        assertEquals(Optional.of(new Change(0, 2, List.of("b", "c", "a"), -1)), Lines.move(TEXT, 1, 2, true));
        assertEquals(Optional.of(new Change(1, 3, List.of("d", "b", "c"), 1)), Lines.move(TEXT, 1, 2, false));
        assertEquals(List.of("a", "d", "b", "c"), apply(TEXT, Lines.move(TEXT, 1, 2, false).orElseThrow()));
    }

    @Test
    void theFirstLinesDoNotMoveUpAndTheLastOnesNotDown() {
        assertEquals(Optional.empty(), Lines.move(TEXT, 0, 1, true));
        assertEquals(Optional.empty(), Lines.move(TEXT, 2, 3, false));
        assertEquals(Optional.empty(), Lines.move(List.of(""), 0, 0, false));
    }

    @Test
    void deletedLinesTakeTheirLineSeparatorAlong() {
        assertEquals(new Change(1, 3, List.of("d"), 0), Lines.delete(TEXT, 1, 2));
        assertEquals(List.of("a", "d"), apply(TEXT, Lines.delete(TEXT, 1, 2)));
        assertEquals(List.of("a", "b"), apply(TEXT, Lines.delete(TEXT, 2, 3)), "the last lines join the one above");
        assertEquals(List.of(""), apply(TEXT, Lines.delete(TEXT, 0, 3)), "an empty line stays");
    }

    @Test
    void theLinesMustBeInTheText() {
        assertThrows(IndexOutOfBoundsException.class, () -> Lines.duplicate(TEXT, 0, 4));
        assertThrows(IllegalArgumentException.class, () -> Lines.delete(TEXT, 2, 1));
    }

    private static List<String> apply(final List<String> lines, final Change change) {
        final var result = new ArrayList<String>(lines.subList(0, change.first()));
        result.addAll(change.lines());
        result.addAll(lines.subList(change.last() + 1, lines.size()));
        return result;
    }
}
