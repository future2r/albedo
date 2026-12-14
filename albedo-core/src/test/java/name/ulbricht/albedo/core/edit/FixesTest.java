package name.ulbricht.albedo.core.edit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.List;

import org.junit.jupiter.api.Test;

import name.ulbricht.albedo.spi.Fix;

final class FixesTest {

    @Test
    void oneChangeInsertsDeletesOrReplaces() {
        assertEquals("a,b", Fixes.apply("ab", Fix.insert("Insert", 1, ",")));
        assertEquals("ab", Fixes.apply("a,b", Fix.delete("Delete", 1, 1)));
        assertEquals("a;b", Fixes.apply("a,b", Fix.replace("Replace", 1, 1, ";")));
        assertEquals("ab\n", Fixes.apply("ab", Fix.insert("End", 2, "\n")));
    }

    @Test
    void severalChangesReferToTheOriginalText() {
        final var fix = new Fix("Tags", List.of(new Fix.Replacement(1, 1, "x"), new Fix.Replacement(5, 3, "yy")));
        assertEquals("<x></yy>", Fixes.apply("<a></bbb>", fix));
    }

    @Test
    void aChangeOutsideOfTheTextFails() {
        assertThrows(IllegalArgumentException.class, () -> Fixes.apply("ab", Fix.delete("Delete", 1, 2)));
        assertThrows(IllegalArgumentException.class, () -> Fixes.apply("ab", Fix.insert("Insert", 3, "x")));
    }

    @Test
    void theCaretGoesBehindTheFirstChange() {
        assertEquals(2, Fixes.caretAfter(Fix.insert("Insert", 1, ",")));
        assertEquals(1, Fixes.caretAfter(Fix.delete("Delete", 1, 3)));
        assertEquals(4, Fixes.caretAfter(new Fix("Two",
                List.of(new Fix.Replacement(1, 1, "xyz"), new Fix.Replacement(5, 0, "w")))));
    }
}
