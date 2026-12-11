package name.ulbricht.albedo.lang.properties;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.nio.charset.StandardCharsets;

import org.junit.jupiter.api.Test;

final class UnicodeEscapesTest {

    @Test
    void charactersThatAreNotAsciiBecomeEscapes() {
        assertEquals("caf\\u00E9 = \\u20AC \\uD83D\\uDE00",
                UnicodeEscapes.toEscapes("caf\u00e9 = \u20ac \ud83d\ude00"));
    }

    @Test
    void escapesOfCharactersThatAreNotAsciiBecomeCharacters() {
        assertEquals("caf\u00e9 = \u20ac \ud83d\ude00 \\u003D \\\\u00E9 \\uD83D",
                UnicodeEscapes.fromEscapes("caf\\u00e9 = \\u20AC \\uD83D\\uDE00 \\u003D \\\\u00E9 \\uD83D"));
        final var text = "k\u00e4y = \u00fc\u20ac\n";
        assertEquals(text, UnicodeEscapes.fromEscapes(UnicodeEscapes.toEscapes(text)));
    }

    @Test
    void onlyWhatTheCharsetCannotHoldIsEscaped() {
        assertEquals("\u00e4 \\u20AC", new UnicodeEscapes().escape("\u00e4 \u20ac",
                StandardCharsets.ISO_8859_1.newEncoder()));
    }
}
