package name.ulbricht.albedo.core.text;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

final class LineSeparatorTest {

    @Test
    void normalizeAndApplyAreInverse() {
        assertEquals("a\nb\nc\n", LineSeparator.normalize("a\r\nb\rc\n"));
        assertEquals("a\r\nb\r\n", LineSeparator.CRLF.apply("a\nb\n"));
        assertEquals("a\rb", LineSeparator.CR.apply("a\nb"));
        assertEquals("a\nb", LineSeparator.LF.apply("a\nb"));
    }
}
