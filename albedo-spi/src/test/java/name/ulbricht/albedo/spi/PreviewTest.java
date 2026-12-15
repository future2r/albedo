package name.ulbricht.albedo.spi;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.Test;

class PreviewTest {

    @Test
    void keepsShortTexts() {
        assertEquals("", Preview.of("", 1));
        assertEquals("abcd", Preview.of("abcd", 4));
    }

    @Test
    void cutsLongTexts() {
        assertEquals("abc…", Preview.of("abcde", 4));
        assertEquals("…", Preview.of("ab", 1));
    }

    @Test
    void neverCutsACharacterInTwo() {
        assertEquals("ab…", Preview.of("ab😀cd", 4));
        assertEquals("ab😀…", Preview.of("ab😀cd", 5));
        assertEquals("…", Preview.of("😀😀", 2));
    }

    @Test
    void refusesALengthWithoutRoom() {
        assertThrows(IllegalArgumentException.class, () -> Preview.of("a", 0));
    }
}
