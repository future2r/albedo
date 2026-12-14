package name.ulbricht.albedo.core.edit;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;

import org.junit.jupiter.api.Test;

final class WhitespaceTest {

    @Test
    void whiteSpaceAtTheEndOfLinesIsRemoved() {
        assertEquals(List.of("a", "  b", "", "c"), Whitespace.cleanUp(List.of("a \t", "  b", "   ", "c"), true, false));
        assertEquals(List.of("a ", "b"), Whitespace.cleanUp(List.of("a ", "b"), false, false));
    }

    @Test
    void aTextEndsWithALineSeparator() {
        assertEquals(List.of("a", ""), Whitespace.cleanUp(List.of("a"), false, true));
        assertEquals(List.of("a", ""), Whitespace.cleanUp(List.of("a", ""), false, true), "it has one already");
        assertEquals(List.of(""), Whitespace.cleanUp(List.of(""), false, true), "an empty text stays empty");
        assertEquals(List.of("a", ""), Whitespace.cleanUp(List.of("a", "  "), true, true));
    }
}
