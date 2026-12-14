package name.ulbricht.albedo.lang.ini;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import java.text.MessageFormat;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.ResourceBundle;
import java.util.Set;

import name.ulbricht.albedo.spi.EditingRules.BracketPair;
import name.ulbricht.albedo.spi.Language;
import name.ulbricht.albedo.spi.LanguageCommand;
import name.ulbricht.albedo.spi.Match;

import org.junit.jupiter.api.Test;

final class LanguagesTest {

    private final IniLanguage ini = new IniLanguage();
    private final EditorConfigLanguage editorConfig = new EditorConfigLanguage();

    @Test
    void bothAreProvidedAsServices() {
        final var provides = IniLanguage.class.getModule().getDescriptor().provides();
        assertEquals(1, provides.size());
        final var service = provides.iterator().next();
        assertEquals(Language.class.getName(), service.service());
        assertEquals(List.of(IniLanguage.class.getName(), EditorConfigLanguage.class.getName()),
                service.providers());
    }

    @Test
    void iniFilesHaveExtensionsAndEditorConfigFilesAName() {
        assertEquals(List.of("ini", "editorconfig"), List.of(this.ini.id(), this.editorConfig.id()));
        assertEquals(Set.of("ini", "cfg"), this.ini.extensions());
        assertEquals(Set.of(), this.ini.fileNames());
        assertEquals(Set.of(), this.editorConfig.extensions());
        assertEquals(Set.of(".editorconfig"), this.editorConfig.fileNames());
    }

    @Test
    void charsets() {
        assertEquals(Optional.empty(), this.ini.fallbackCharset(), "the charset of the system");
        assertEquals(StandardCharsets.UTF_8, this.editorConfig.defaultCharset());
    }

    @Test
    void iniIsRecognizedByAPlainSection() {
        assertEquals(Match.LIKELY, this.ini.detect("; comment\n\n[section]\nkey=1"));
        assertEquals(Match.NONE, this.ini.detect("[*.md]\nindent_size=2"), "a glob");
        assertEquals(Match.NONE, this.ini.detect("[a] b"));
        assertEquals(Match.POSSIBLE, this.ini.detect("[section]\n[other]"), "no entry after it");
        assertEquals(Match.POSSIBLE, this.ini.detect("[true]"), "could be a JSON array");
        assertEquals(Match.NONE, this.ini.detect("[1, 2, 3]"));
        assertEquals(Match.NONE, this.ini.detect("[\"a\"]\nx=1"));
        assertEquals(Match.NONE, this.ini.detect("key = value"));
        assertEquals(Match.NONE, this.ini.detect(""));
    }

    @Test
    void editorConfigIsRecognizedByRootOrAGlobWithAKnownProperty() {
        assertEquals(Match.LIKELY, this.editorConfig.detect("# top\nroot = true\n"));
        assertEquals(Match.LIKELY, this.editorConfig.detect("[*]\r\nindent_style = tab\r\n"));
        assertEquals(Match.NONE, this.editorConfig.detect("root = maybe"));
        assertEquals(Match.NONE, this.editorConfig.detect("[*]\nname = x"));
        assertEquals(Match.NONE, this.editorConfig.detect("[section]\nindent_style = tab"));
        assertEquals(Match.NONE, this.editorConfig.detect("[*]"));
    }

    @Test
    void commentsAndBrackets() {
        assertEquals(Optional.of(";"), this.ini.editingRules().lineComment());
        assertEquals(Optional.of("#"), this.editorConfig.editingRules().lineComment());
        assertEquals(List.of(new BracketPair('[', ']')), this.ini.editingRules().brackets());
        assertEquals(List.of(new BracketPair('[', ']')), this.editorConfig.editingRules().brackets());
    }

    @Test
    void bothBringTheirFeatures() {
        for (final var language : List.<Language>of(this.ini, this.editorConfig)) {
            assertTrue(language.highlighter().isPresent());
            assertTrue(language.validator().isPresent());
            assertTrue(language.formatter().isPresent());
            assertTrue(language.outliner().isPresent());
            assertEquals(List.of("sort-keys"), language.commands().stream().map(LanguageCommand::id).toList());
        }
    }

    @Test
    void textsExistInEnglishAndGerman() {
        final var english = ResourceBundle.getBundle("name.ulbricht.albedo.lang.ini.messages", Locale.ROOT);
        final var german = ResourceBundle.getBundle("name.ulbricht.albedo.lang.ini.messages", Locale.GERMAN);
        assertEquals(english.keySet(), german.keySet());
        assertEquals("Doppelter Schlüssel „a“, schon in Zeile 1",
                MessageFormat.format(german.getString("diagnostic.duplicateKey"), "a", "1"));
    }
}
