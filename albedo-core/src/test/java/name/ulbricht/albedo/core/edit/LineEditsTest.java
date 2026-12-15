package name.ulbricht.albedo.core.edit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import name.ulbricht.albedo.core.edit.LineEdits.Change;

import org.junit.jupiter.api.Test;

final class LineEditsTest {

    private static final List<String> TEXT = List.of("a", "b", "c", "d");

    @Test
    void duplicatedLinesFollowThemselvesAndTheSelectionGoesToTheCopy() {
        assertEquals(new Change(1, 2, List.of("b", "c", "b", "c"), 2), LineEdits.duplicate(TEXT, 1, 2));
        assertEquals(List.of("a", "b", "c", "b", "c", "d"), apply(TEXT, LineEdits.duplicate(TEXT, 1, 2)));
        assertEquals(List.of("", ""), apply(List.of(""), LineEdits.duplicate(List.of(""), 0, 0)),
                "the empty line of an empty text");
    }

    @Test
    void linesMovePastTheirNeighbour() {
        assertEquals(Optional.of(new Change(0, 2, List.of("b", "c", "a"), -1)), LineEdits.move(TEXT, 1, 2, true));
        assertEquals(Optional.of(new Change(1, 3, List.of("d", "b", "c"), 1)), LineEdits.move(TEXT, 1, 2, false));
        assertEquals(List.of("a", "d", "b", "c"), apply(TEXT, LineEdits.move(TEXT, 1, 2, false).orElseThrow()));
    }

    @Test
    void theFirstLinesDoNotMoveUpAndTheLastOnesNotDown() {
        assertEquals(Optional.empty(), LineEdits.move(TEXT, 0, 1, true));
        assertEquals(Optional.empty(), LineEdits.move(TEXT, 2, 3, false));
        assertEquals(Optional.empty(), LineEdits.move(List.of(""), 0, 0, false));
    }

    @Test
    void deletedLinesTakeTheirLineSeparatorAlong() {
        assertEquals(new Change(1, 3, List.of("d"), 0), LineEdits.delete(TEXT, 1, 2));
        assertEquals(List.of("a", "d"), apply(TEXT, LineEdits.delete(TEXT, 1, 2)));
        assertEquals(List.of("a", "b"), apply(TEXT, LineEdits.delete(TEXT, 2, 3)), "the last lines join the one above");
        assertEquals(List.of(""), apply(TEXT, LineEdits.delete(TEXT, 0, 3)), "an empty line stays");
    }

    @Test
    void theLinesMustBeInTheText() {
        assertThrows(IndexOutOfBoundsException.class, () -> LineEdits.duplicate(TEXT, 0, 4));
        assertThrows(IllegalArgumentException.class, () -> LineEdits.delete(TEXT, 2, 1));
    }

    private static List<String> apply(final List<String> lines, final Change change) {
        final var result = new ArrayList<String>(lines.subList(0, change.first()));
        result.addAll(change.lines());
        result.addAll(lines.subList(change.last() + 1, lines.size()));
        return result;
    }
}
