package name.ulbricht.albedo;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.Properties;

import org.junit.jupiter.api.Test;

final class MessagesTest {

    @Test
    void germanAndEnglishHaveTheSameKeys() throws IOException {
        assertEquals(load("messages.properties").stringPropertyNames(),
                load("messages_de.properties").stringPropertyNames());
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
