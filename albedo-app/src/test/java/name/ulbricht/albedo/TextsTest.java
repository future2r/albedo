package name.ulbricht.albedo;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Properties;
import java.util.function.BiPredicate;
import java.util.regex.Pattern;

import org.junit.jupiter.api.Test;

/// Checks that the application and every language module use the same terms and the same form in their texts.
final class TextsTest {

    private static final Path PROJECT = Path.of("..");

    // what the same thing must not be called besides its one term
    private static final Pattern OTHER_TERMS = Pattern.compile("(?i)\\b(?:charset|line separators?|white space|results?"
            + "|switched off|members?|tab size)\\b");
    private static final Pattern OTHER_GERMAN_TERMS = Pattern.compile("(?i)\\b(?:caret|einf\u00fcgemarke|keys?|encoding"
            + "|codierung|zeilentrenner|ergebnis(?:se)?|enter|abgeschaltet|mitglied(?:er)?|marke|stufe)\\b");

    @Test
    void everyThingHasOneTerm() throws IOException {
        assertEquals(List.of(), find("messages.properties", (_, text) -> OTHER_TERMS.matcher(text).find()));
        assertEquals(List.of(), find("messages_de.properties", (_, text) -> OTHER_GERMAN_TERMS.matcher(text).find()));
    }

    @Test
    void textsOfLanguagesEndWithoutFullStop() throws IOException {
        for (final var name : List.of("messages.properties", "messages_de.properties")) {
            assertEquals(List.of(), find(name, (file, text) -> file.toString().contains("albedo-lang-")
                    && text.endsWith(".")));
        }
    }

    @Test
    void germanTextsUseGermanQuotes() throws IOException {
        assertEquals(List.of(), find("messages_de.properties", (_, text) -> text.contains("\"")));
    }

    // the texts of all modules in the files of a name for which the test is true
    private static List<String> find(final String name, final BiPredicate<Path, String> test) throws IOException {
        final var found = new ArrayList<String>();
        try (var folders = Files.list(PROJECT)) {
            final var modules = folders.filter(folder -> folder.getFileName().toString().startsWith("albedo-"))
                    .map(folder -> folder.resolve("src/main/resources")).filter(Files::isDirectory).sorted().toList();
            assertFalse(modules.isEmpty());
            for (final var module : modules) {
                try (var files = Files.walk(module)) {
                    for (final var file : files.filter(path -> path.endsWith(name)).toList()) {
                        final var texts = new Properties();
                        try (var reader = Files.newBufferedReader(file)) {
                            texts.load(reader);
                        }
                        texts.stringPropertyNames().stream().filter(key -> test.test(file, texts.getProperty(key)))
                                .map(key -> file + ": " + key + " = " + texts.getProperty(key)).sorted()
                                .forEach(found::add);
                    }
                }
            }
        }
        return found;
    }
}
