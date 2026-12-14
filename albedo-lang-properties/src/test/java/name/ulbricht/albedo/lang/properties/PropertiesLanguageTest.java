package name.ulbricht.albedo.lang.properties;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import java.text.MessageFormat;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.ResourceBundle;
import java.util.Set;

import name.ulbricht.albedo.spi.Language;
import name.ulbricht.albedo.spi.LanguageCommand;
import name.ulbricht.albedo.spi.Match;

import org.junit.jupiter.api.Test;

final class PropertiesLanguageTest {

    @Test
    void isProvidedAsService() {
        // The module descriptor names the class as provider of the service
        final var provides = PropertiesLanguage.class.getModule().getDescriptor().provides();
        assertEquals(1, provides.size());
        final var service = provides.iterator().next();
        assertEquals(Language.class.getName(), service.service());
        assertEquals(List.of(PropertiesLanguage.class.getName()), service.providers());
    }

    @Test
    void aLineWithAKeyAndAValueIsOnlyPossible() {
        final var language = new PropertiesLanguage();
        assertEquals(Match.POSSIBLE, language.detect("# comment\n\nkey = value\n"));
        assertEquals(Match.NONE, language.detect("just text"));
        assertEquals(Match.NONE, language.detect(""));
    }

    @Test
    void newFilesAreUtf8AndOthersIsoLatin() {
        final var language = new PropertiesLanguage();
        assertEquals(StandardCharsets.UTF_8, language.defaultCharset());
        assertEquals(Optional.of(StandardCharsets.ISO_8859_1), language.fallbackCharset());
    }

    @Test
    void commentsStartWithAHash() {
        assertEquals(Optional.of("#"), new PropertiesLanguage().editingRules().lineComment());
    }

    @Test
    void bringsItsFeatures() {
        final var language = new PropertiesLanguage();
        assertTrue(language.highlighter().isPresent());
        assertTrue(language.validator().isPresent());
        assertTrue(language.formatter().isPresent());
        assertTrue(language.escaper().isPresent());
        assertEquals(List.of("to-escapes", "from-escapes", "sort-keys-blocks", "sort-keys-file"),
                language.commands().stream().map(LanguageCommand::id).toList());
    }

    @Test
    void textsExistInEnglishAndGerman() {
        final var english = ResourceBundle.getBundle("name.ulbricht.albedo.lang.properties.messages", Locale.ROOT);
        final var german = ResourceBundle.getBundle("name.ulbricht.albedo.lang.properties.messages", Locale.GERMAN);
        assertEquals(english.keySet(), german.keySet());
        assertEquals("Doppelter Schl\u00fcssel \u201ea\u201c, schon in Zeile 1",
                MessageFormat.format(german.getString("diagnostic.duplicate"), "a", "1"));
    }

    @Test
    void claimsItsExtensions() {
        assertEquals(Set.of("properties"), new PropertiesLanguage().extensions());
    }
}
