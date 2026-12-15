package name.ulbricht.albedo.core.text;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.Test;

final class EncodingTest {

    @Test
    void onlyUnicodeCharsetsHaveAByteOrderMark() {
        assertTrue(Bom.supports(StandardCharsets.UTF_16LE));
        assertFalse(Bom.supports(StandardCharsets.UTF_16));
        assertFalse(Bom.supports(StandardCharsets.ISO_8859_1));
        assertThrows(IllegalArgumentException.class, () -> new Encoding(StandardCharsets.ISO_8859_1, true));
        assertEquals(new Encoding(StandardCharsets.UTF_8, true), Encoding.UTF_8.withBom(true));
        assertArrayEquals(new byte[0], Bom.of(StandardCharsets.ISO_8859_1));
    }

    @Test
    void aFileConvertedToUtf16Or32GetsAByteOrderMark() {
        assertEquals(new Encoding(StandardCharsets.UTF_16BE, true),
                Encoding.converted(StandardCharsets.UTF_16BE, false));
        assertEquals(new Encoding(Charset.forName("UTF-32LE"), true),
                Encoding.converted(Charset.forName("UTF-32LE"), false));
        assertEquals(new Encoding(Charset.forName("UTF-32BE"), true),
                Encoding.converted(Charset.forName("UTF-32"), false), "UTF-32 itself writes no mark");
        assertEquals(new Encoding(StandardCharsets.UTF_16, false), Encoding.converted(StandardCharsets.UTF_16, true),
                "UTF-16 writes the mark itself");
        assertEquals(Encoding.UTF_8, Encoding.converted(StandardCharsets.UTF_8, false));
        assertEquals(new Encoding(StandardCharsets.UTF_8, true), Encoding.converted(StandardCharsets.UTF_8, true));
        assertEquals(new Encoding(StandardCharsets.ISO_8859_1, false),
                Encoding.converted(StandardCharsets.ISO_8859_1, true));
    }

    @Test
    void utf32LittleEndianIsNotMistakenForUtf16() {
        assertEquals(Optional.of(Charset.forName("UTF-32LE")),
                Bom.detect(new byte[] {(byte) 0xFF, (byte) 0xFE, 0, 0, 'a', 0, 0, 0}));
        assertEquals(Optional.of(StandardCharsets.UTF_16LE),
                Bom.detect(new byte[] {(byte) 0xFF, (byte) 0xFE, 'a', 0}));
        assertEquals(Optional.empty(), Bom.detect(new byte[] {'a'}));
    }

    @Test
    void separatorsAreCounted() {
        assertEquals(new LineSeparators(LineSeparator.LF, false), LineSeparators.of("a\nb\n", LineSeparator.CR));
        assertEquals(new LineSeparators(LineSeparator.CR, false), LineSeparators.of("a", LineSeparator.CR));
        assertEquals(new LineSeparators(LineSeparator.CRLF, true),
                LineSeparators.of("a\nb\r\nc\r\n", LineSeparator.LF));
        assertEquals(new LineSeparators(LineSeparator.CR, true), LineSeparators.of("a\rb\nc", LineSeparator.LF),
                "the first one wins a tie");
    }

    @Test
    void unmappableCharactersHaveTheirPosition() {
        assertEquals(List.of(new Unmappable(2, 2, 0x1D11E)),
                Unmappable.find("abc\nä𝄞", StandardCharsets.ISO_8859_1, 10));
        assertEquals(1, Unmappable.find("€€€", StandardCharsets.US_ASCII, 1).size());
    }

    @Test
    void unmappableCharactersAreReplacedAsTheCharsetWritesThem() {
        assertEquals("a?\n?b", Unmappable.replace("a€\n𝄞b", StandardCharsets.US_ASCII));
        assertEquals("ä\n", Unmappable.replace("ä\n", StandardCharsets.ISO_8859_1));
    }
}
