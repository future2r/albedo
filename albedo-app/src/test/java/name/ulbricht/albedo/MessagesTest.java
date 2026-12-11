package name.ulbricht.albedo;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;

import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Properties;
import java.util.regex.Pattern;

import org.junit.jupiter.api.Test;

final class MessagesTest {

    @Test
    void germanAndEnglishHaveTheSameKeys() throws IOException {
        assertEquals(load("messages.properties").stringPropertyNames(),
                load("messages_de.properties").stringPropertyNames());
    }

    @Test
    void textsAreNotEncodedTwice() throws IOException {
        // UTF-8 read as ISO-8859-1 and written as UTF-8 again: an ellipsis becomes \u00e2\u0080\u00a6
        final var twice = Pattern.compile("[\u00c2-\u00ef][\u0080-\u00bf]");
        for (final var name : List.of("messages.properties", "messages_de.properties")) {
            final var texts = load(name);
            for (final var key : texts.stringPropertyNames()) {
                assertFalse(twice.matcher(texts.getProperty(key)).find(), name + ": " + key);
            }
        }
    }

    private static Properties load(final String name) throws IOException {
        final var stream = MessagesTest.class.getResourceAsStream(name);
        assertNotNull(stream, name);
        try (var reader = new InputStreamReader(stream, StandardCharsets.UTF_8)) {
            final var properties = new Properties();
            properties.load(reader);
            return properties;
        }
    }
}
