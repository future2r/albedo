package name.ulbricht.albedo.editor;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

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
    void aLargeChangeComesWithANewModel() {
        final var large = "x".repeat(TextEdit.LARGE + 1);
        final var edit = TextEdit.of(List.of("small"), large).orElseThrow();
        assertTrue(edit.model().isPresent());
        assertEquals(1, edit.model().get().size());
    }
}
