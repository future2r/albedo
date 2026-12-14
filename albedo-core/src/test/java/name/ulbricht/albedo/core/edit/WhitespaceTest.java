package name.ulbricht.albedo.core.edit;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.Test;

final class WhitespaceTest {

    @Test
    void whiteSpaceAtTheEndOfLinesIsRemoved() {
        assertEquals(List.of("a", "  b", "", "c"), Whitespace.cleanUp(List.of("a \t", "  b", "   ", "c"), true,
                Optional.empty()));
        assertEquals(List.of("a ", "b"), Whitespace.cleanUp(List.of("a ", "b"), false, Optional.empty()));
    }

    @Test
    void aTextEndsWithALineSeparator() {
        assertEquals(List.of("a", ""), Whitespace.cleanUp(List.of("a"), false, Optional.of(true)));
        assertEquals(List.of("a", ""), Whitespace.cleanUp(List.of("a", ""), false, Optional.of(true)),
                "it has one already");
        assertEquals(List.of(""), Whitespace.cleanUp(List.of(""), false, Optional.of(true)),
                "an empty text stays empty");
        assertEquals(List.of("a", ""), Whitespace.cleanUp(List.of("a", "  "), true, Optional.of(true)));
    }

    @Test
    void aTextEndsWithoutALineSeparatorIfTheFileSaysSo() {
        assertEquals(List.of("a"), Whitespace.cleanUp(List.of("a", "", ""), false, Optional.of(false)));
        assertEquals(List.of("a"), Whitespace.cleanUp(List.of("a"), false, Optional.of(false)), "it has none");
        assertEquals(List.of(""), Whitespace.cleanUp(List.of("", ""), false, Optional.of(false)), "one line stays");
    }
}
