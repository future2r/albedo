package name.ulbricht.albedo.core.text;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.Optional;

import org.junit.jupiter.api.Test;

final class LineSeparatorTest {

    @Test
    void theFirstSeparatorDecides() {
        assertEquals(Optional.of(LineSeparator.CRLF), LineSeparator.detect("a\r\nb\nc"));
        assertEquals(Optional.of(LineSeparator.LF), LineSeparator.detect("a\nb\r\n"));
        assertEquals(Optional.of(LineSeparator.CR), LineSeparator.detect("a\rb"));
        assertEquals(Optional.of(LineSeparator.CR), LineSeparator.detect("a\r"));
        assertEquals(Optional.empty(), LineSeparator.detect("one line"));
    }

    @Test
    void normalizeAndApplyAreInverse() {
        assertEquals("a\nb\nc\n", LineSeparator.normalize("a\r\nb\rc\n"));
        assertEquals("a\r\nb\r\n", LineSeparator.CRLF.apply("a\nb\n"));
        assertEquals("a\rb", LineSeparator.CR.apply("a\nb"));
        assertEquals("a\nb", LineSeparator.LF.apply("a\nb"));
    }
}
