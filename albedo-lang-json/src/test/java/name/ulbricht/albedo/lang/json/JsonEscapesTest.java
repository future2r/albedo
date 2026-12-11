package name.ulbricht.albedo.lang.json;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.nio.charset.StandardCharsets;

import org.junit.jupiter.api.Test;

final class JsonEscapesTest {

    @Test
    void onlyCharactersInStringsAreEscaped() {
        final var encoder = StandardCharsets.ISO_8859_1.newEncoder();
        assertEquals("{\"\\u20AC\": \"\u00e4 \\uD83D\\uDE00\"} // \u20ac",
                new JsonEscapes().escape("{\"\u20ac\": \"\u00e4 \uD83D\uDE00\"} // \u20ac", encoder));
    }
}
