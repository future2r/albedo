package name.ulbricht.albedo.editor;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Collections;
import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.Test;

final class TextEditTest {

    @Test
    void onlyTheLinesThatDifferAreReplaced() {
        assertEquals(Optional.of(new TextEdit(1, 1, "X\nY", Optional.empty())),
                TextEdit.of(List.of("a", "b", "c"), "a\nX\nY\nc"));
        assertEquals(Optional.of(new TextEdit(0, 0, "a\nb", Optional.empty())), TextEdit.of(List.of("a"), "a\nb"),
                "at least one line stays in the range");
        assertEquals(Optional.of(new TextEdit(1, 2, "c", Optional.empty())),
                TextEdit.of(List.of("a", "b", "c"), "a\nc"));
        assertEquals(Optional.empty(), TextEdit.of(List.of("a", ""), "a\n"));
    }

    @Test
    void linesAreReplacedInsertedAndDeleted() {
        final var lines = List.of("a", "b", "c");
        assertEquals(Optional.of(new TextEdit(1, 1, "X\nY", Optional.empty())),
                TextEdit.replace(lines, 1, 2, List.of("X", "Y")));
        assertEquals(Optional.of(new TextEdit(0, 0, "X\na", Optional.empty())),
                TextEdit.replace(lines, 0, 0, List.of("X")), "insert at the start");
        assertEquals(Optional.of(new TextEdit(2, 2, "c\nX", Optional.empty())),
                TextEdit.replace(lines, 3, 3, List.of("X")), "insert at the end");
        assertEquals(Optional.of(new TextEdit(0, 1, "b", Optional.empty())),
                TextEdit.replace(lines, 0, 1, List.of()), "delete at the start");
        assertEquals(Optional.of(new TextEdit(1, 2, "b", Optional.empty())),
                TextEdit.replace(lines, 2, 3, List.of()), "delete at the end");
        assertEquals(Optional.of(new TextEdit(0, 2, "", Optional.empty())),
                TextEdit.replace(lines, 0, 3, List.of()), "delete everything");
        assertEquals(Optional.empty(), TextEdit.replace(lines, 1, 2, List.of("b")));
        assertEquals(Optional.empty(), TextEdit.replace(lines, 1, 1, List.of()));
        assertTrue(TextEdit.replace(List.of("a"), 0, 1, List.of("x".repeat(TextEdit.LARGE + 1))).orElseThrow()
                .model().isPresent());
    }

    @Test
    void aLargeChangeComesWithANewModel() {
        final var large = "x".repeat(TextEdit.LARGE + 1);
        final var edit = TextEdit.of(List.of("small"), large).orElseThrow();
        assertTrue(edit.model().isPresent());
        assertEquals(1, edit.model().get().size());
    }

    @Test
    void aChangeOfManyLinesComesWithANewModel() {
        final var many = Collections.nCopies(TextEdit.MANY + 1, "x");
        final var joined = String.join("\n", many);
        assertEquals(1, TextEdit.of(many, "x x").orElseThrow().model().orElseThrow().size(), "many old lines");
        assertEquals(many.size(), TextEdit.of(List.of("a"), joined).orElseThrow().model().orElseThrow().size());
        assertEquals(1, TextEdit.replace(many, 0, many.size(), List.of()).orElseThrow().model().orElseThrow().size());
        assertEquals(many.size() + 1,
                TextEdit.replace(List.of("a"), 1, 1, many).orElseThrow().model().orElseThrow().size());
        assertEquals(Optional.empty(), TextEdit.of(many, joined + "y").orElseThrow().model(),
                "one line of many that stay");
    }
}
