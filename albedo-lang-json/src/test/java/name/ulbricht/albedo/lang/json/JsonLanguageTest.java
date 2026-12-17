package name.ulbricht.albedo.lang.json;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import java.text.MessageFormat;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.ResourceBundle;
import java.util.Set;

import name.ulbricht.albedo.spi.CommandContext;
import name.ulbricht.albedo.spi.CommandResult;
import name.ulbricht.albedo.spi.FormatException;
import name.ulbricht.albedo.spi.Language;
import name.ulbricht.albedo.spi.LanguageCommand;
import name.ulbricht.albedo.spi.Match;

import org.junit.jupiter.api.Test;

final class JsonLanguageTest {

    @Test
    void bothLanguagesAreProvidedAsServices() {
        // The module descriptor names the classes as providers of the service
        final var provides = JsonLanguage.class.getModule().getDescriptor().provides();
        assertEquals(1, provides.size());
        final var service = provides.iterator().next();
        assertEquals(Language.class.getName(), service.service());
        assertEquals(List.of(JsonLanguage.class.getName(), JsoncLanguage.class.getName()), service.providers());
    }

    @Test
    void claimTheirExtensions() {
        assertEquals(Set.of("json"), new JsonLanguage().extensions());
        assertEquals(Set.of("jsonc"), new JsoncLanguage().extensions());
    }

    @Test
    void anObjectOrArrayThatStartsLikeJsonIsLikely() {
        final var json = new JsonLanguage();
        assertEquals(Match.LIKELY, json.detect("  {\n  \"name\": 1}"));
        assertEquals(Match.LIKELY, json.detect("{}"));
        assertEquals(Match.LIKELY, json.detect("[ -1, 2 ]"));
        assertEquals(Match.LIKELY, json.detect("[\n  {"));
        assertEquals(Match.NONE, json.detect("[section]\nkey = value"));
        assertEquals(Match.NONE, json.detect("{ name: 1 }"));
        assertEquals(Match.NONE, json.detect("[1]: https://example.org\n"), "a reference link of Markdown");
        assertEquals(Match.LIKELY, json.detect("{\"cut\": \"off in the mid"), "the head may end anywhere");
        assertEquals(Match.NONE, json.detect("// comment\n{}"));
        assertEquals(Match.NONE, json.detect(""));
        final var jsonc = new JsoncLanguage();
        assertEquals(Match.LIKELY, jsonc.detect("// settings\n/* more */ {\"a\": 1}"));
        assertEquals(Match.LIKELY, jsonc.detect("/*/ more */ {\"a\": 1}"), "the comment does not end in its start");
        for (final var end : List.of("// foo", "// foo\n", "/* x", "/* x */", "/* x */ // y\n  ")) {
            assertEquals(Match.LIKELY, jsonc.detect("// c\n{\"a\": 1, " + end), "cut off after a comment");
            assertEquals(Match.NONE, jsonc.detect("// c\n{\"a\": b " + end), "wrong before the comment");
        }
        assertEquals(Match.NONE, json.detect("{\"a\": 1, // foo"), "a comment is no JSON");
        assertEquals(Match.NONE, jsonc.detect("{\"a\": 1}"), "without comments it is plain JSON");
        assertEquals(Match.NONE, jsonc.detect("/* open"));
    }

    @Test
    void bracketsIndentAndOnlyJsoncHasComments() {
        final var rules = new JsonLanguage().editingRules();
        assertEquals(List.of('{', '['), rules.brackets().stream().map(pair -> pair.open()).toList());
        assertTrue(rules.indent().opens().test("  \"a\": ["));
        assertEquals("  ", rules.indent().unit());
        assertTrue(rules.lineComment().isEmpty(), "JSON has no comments");
        assertEquals(Optional.of("//"), new JsoncLanguage().editingRules().lineComment());
        assertEquals(List.of("\"", "\""), List.of(rules.quotes().characters(),
                new JsoncLanguage().editingRules().quotes().characters()));
    }

    @Test
    void bringTheirFeaturesAndUtf8() {
        for (final Language language : List.of(new JsonLanguage(), new JsoncLanguage())) {
            assertTrue(language.highlighter().isPresent());
            assertTrue(language.validator().isPresent());
            assertTrue(language.formatter().isPresent());
            assertTrue(language.escaper().isPresent());
            assertEquals(StandardCharsets.UTF_8, language.defaultCharset());
        }
    }

    @Test
    void textsExistInEnglishAndGermanAndAreValidPatterns() {
        final var english = ResourceBundle.getBundle("name.ulbricht.albedo.lang.json.messages", Locale.ROOT);
        final var german = ResourceBundle.getBundle("name.ulbricht.albedo.lang.json.messages", Locale.GERMAN);
        assertEquals(english.keySet(), german.keySet());
        for (final var bundle : List.of(english, german)) {
            for (final var key : bundle.keySet()) {
                MessageFormat.format(bundle.getString(key), "x");
            }
        }
        assertEquals("\",\" or \"}\" expected", MessageFormat.format(english.getString("error.objectEnd"), "x"));
        assertEquals("JSON mit Kommentaren", german.getString("language.jsonc"));
    }

    @Test
    void bothLanguagesSortKeysAndCopyThePath() throws FormatException {
        for (final Language language : List.of(new JsonLanguage(), new JsoncLanguage())) {
            final var commands = language.commands();
            assertEquals(List.of("sort-keys", "sort-keys-here", "copy-path"),
                    commands.stream().map(LanguageCommand::id).toList());
            final var text = "{\"b\": {\"d\": 1, \"c\": 2}, \"a\": 3}";
            final var caret = text.indexOf("\"c\"") + 1;
            assertEquals(new CommandResult.Replace("{\"a\": 3, \"b\": {\"c\": 2, \"d\": 1}}"),
                    commands.get(0).action().run(CommandContext.at(text, caret)));
            assertEquals(new CommandResult.Replace("{\"b\": {\"c\": 2, \"d\": 1}, \"a\": 3}"),
                    commands.get(1).action().run(CommandContext.at(text, caret)));
            assertEquals(new CommandResult.Copy("$.b.c"), commands.get(2).action().run(CommandContext.at(text, caret)));
        }
        final var comment = CommandContext.at("// note\n{\"b\": 1, \"a\": 2}", 0);
        assertEquals(new CommandResult.Replace("// note\n{\"a\": 2, \"b\": 1}"),
                new JsoncLanguage().commands().getFirst().action().run(comment));
        assertThrows(FormatException.class, () -> new JsonLanguage().commands().getFirst().action().run(comment),
                "JSON does not allow comments");
    }
}
