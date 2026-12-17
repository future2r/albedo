package name.ulbricht.albedo.core.edit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.Optional;

import org.junit.jupiter.api.Test;

final class LinePositionTest {

    @Test
    void aLineAndMaybeAColumnAreRead() {
        assertEquals(Optional.of(new LinePosition(12, 1)), LinePosition.parse(" 12 ", 20));
        assertEquals(Optional.of(new LinePosition(12, 5)), LinePosition.parse("12:5", 20));
        assertEquals(Optional.of(new LinePosition(3, 7)), LinePosition.parse("3, 7", 20));
        assertEquals(Optional.of(new LinePosition(99, 1)), LinePosition.parse("99"), "without a number of lines");
    }

    @Test
    void whatIsNoPositionInTheTextIsRejected() {
        assertEquals(Optional.empty(), LinePosition.parse("21", 20));
        assertEquals(Optional.empty(), LinePosition.parse("0", 20));
        assertEquals(Optional.empty(), LinePosition.parse("3:0", 20));
        assertEquals(Optional.empty(), LinePosition.parse("a", 20));
        assertEquals(Optional.empty(), LinePosition.parse("", 20));
        assertThrows(IllegalArgumentException.class, () -> new LinePosition(0, 1));
    }

    @Test
    void aPositionAfterANameIsSplitOff() {
        assertEquals(new LinePosition.Suffixed("Main.java", Optional.of(new LinePosition(12, 5)), true),
                LinePosition.split("Main.java:12:5"));
        assertEquals(new LinePosition.Suffixed("Main", Optional.of(new LinePosition(12, 1)), true),
                LinePosition.split("Main:12"));
        assertEquals(new LinePosition.Suffixed("", Optional.of(new LinePosition(40, 1)), true),
                LinePosition.split(":40"));
        assertEquals(new LinePosition.Suffixed("Main", Optional.empty(), true), LinePosition.split("Main:"),
                "a colon alone means a position is coming");
        assertEquals(new LinePosition.Suffixed("Main", Optional.empty(), true), LinePosition.split("Main:0"));
        assertEquals(new LinePosition.Suffixed("Main", Optional.of(new LinePosition(12, 1)), true),
                LinePosition.split("Main:12:"), "a column is coming");
        assertEquals(new LinePosition.Suffixed("Main", Optional.of(new LinePosition(12, 1)), true),
                LinePosition.split("Main:12, "));
        assertEquals(new LinePosition.Suffixed("Main", Optional.of(new LinePosition(12, 5)), true),
                LinePosition.split("Main:12:5:"), "as a compiler writes it");
        assertEquals(new LinePosition.Suffixed("a:b", Optional.of(new LinePosition(3, 1)), true),
                LinePosition.split("a:b:3"), "only the last colon");
        assertEquals(new LinePosition.Suffixed("C:\\docs", Optional.empty(), false), LinePosition.split("C:\\docs"));
        assertEquals(new LinePosition.Suffixed("Main", Optional.empty(), false), LinePosition.split("Main"));
    }
}
