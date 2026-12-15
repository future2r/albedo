package name.ulbricht.albedo.editor;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;

import org.junit.jupiter.api.Test;

class ByLineTest {

    private static final List<String> ELEMENTS = List.of("1a", "1b", "1c", "3a", "4a", "4b");

    @Test
    void findsTheElementsOfALine() {
        assertEquals(List.of("1a", "1b", "1c"), of(1));
        assertEquals(List.of("3a"), of(3));
        assertEquals(List.of("4a", "4b"), of(4));
    }

    @Test
    void findsNothingInOtherLines() {
        assertEquals(List.of(), of(0));
        assertEquals(List.of(), of(2));
        assertEquals(List.of(), of(5));
        assertEquals(List.of(), ByLine.of(List.<String>of(), ByLineTest::line, 0));
    }

    private static List<String> of(final int line) {
        return ByLine.of(ELEMENTS, ByLineTest::line, line);
    }

    private static int line(final String element) {
        return element.charAt(0) - '0';
    }
}
