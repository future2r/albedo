package name.ulbricht.albedo.lang.properties;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.io.IOException;
import java.io.StringReader;
import java.nio.charset.StandardCharsets;
import java.util.Properties;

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
    void anEscapedCharacterKeepsItsMeaning() throws IOException {
        final var text = "k\\éy=\\é \\\\é \\\\\\😀";
        final var escaped = UnicodeEscapes.toEscapes(text);
        assertEquals("k\\u00E9y=\\u00E9 \\\\\\u00E9 \\\\\\uD83D\\uDE00", escaped);
        assertEquals(load(text), load(escaped));
        assertEquals(load(text), load(UnicodeEscapes.fromEscapes(escaped)));
        assertEquals("\\\\u00E9 \\\\é", UnicodeEscapes.fromEscapes("\\\\u00E9 \\\\\\u00E9"),
                "an escaped backslash before u is no escape");
    }

    @Test
    void onlyWhatTheCharsetCannotHoldIsEscaped() {
        assertEquals("\u00e4 \\u20AC", new UnicodeEscapes().escape("\u00e4 \u20ac",
                StandardCharsets.ISO_8859_1.newEncoder()));
    }

    private static Properties load(final String text) throws IOException {
        final var properties = new Properties();
        properties.load(new StringReader(text));
        return properties;
    }
}
