package name.ulbricht.albedo.lang.csv;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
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

final class TableLanguageTest {

    @Test
    void bothLanguagesAreProvidedAsServices() {
        final var provides = CsvLanguage.class.getModule().getDescriptor().provides();
        assertEquals(1, provides.size());
        final var service = provides.iterator().next();
        assertEquals(Language.class.getName(), service.service());
        assertEquals(List.of(CsvLanguage.class.getName(), TsvLanguage.class.getName()), service.providers());
    }

    @Test
    void identifiersNamesAndExtensions() {
        final var csv = new CsvLanguage();
        final var tsv = new TsvLanguage();
        assertEquals("csv", csv.id());
        assertEquals("tsv", tsv.id());
        assertEquals(Set.of("csv"), csv.extensions());
        assertEquals(Set.of("tsv", "tab"), tsv.extensions());
        assertFalse(csv.displayName().isBlank());
        assertFalse(tsv.displayName().isBlank());
    }

    @Test
    void linesWithTheSameNumberOfDelimitersArePossible() {
        final var csv = new CsvLanguage();
        final var tsv = new TsvLanguage();
        assertEquals(Match.POSSIBLE, csv.detect("a,b,c\n1,2,3\n"));
        assertEquals(Match.POSSIBLE, csv.detect("a;b\n1;\"x;y\"\n"), "a delimiter in quotes does not count");
        assertEquals(Match.POSSIBLE, tsv.detect("a\tb\n1\t2"));
        assertEquals(Match.NONE, csv.detect("a,b\n1,2,3\n"));
        assertEquals(Match.NONE, csv.detect("a,b\n"), "one line is too little");
        assertEquals(Match.NONE, csv.detect("just text\nmore text"));
        assertEquals(Match.NONE, tsv.detect("a,b\n1,2"));
        assertEquals(Match.NONE, csv.detect(""));
        assertEquals(Match.NONE, csv.detect("| a | b |\n| --- | --- |\n| 1 | 2 |\n"), "a drawn table");
        assertEquals(Match.POSSIBLE, csv.detect("a|b\n1|2\n"));
    }

    @Test
    void newFilesAreUtf8() {
        assertEquals(StandardCharsets.UTF_8, new CsvLanguage().defaultCharset());
        assertEquals(Optional.empty(), new TsvLanguage().fallbackCharset());
    }

    @Test
    void aQuoteIsClosedAtTheStartOfAField() {
        final var csv = new CsvLanguage().editingRules().quotes();
        assertTrue(csv.contains('"'));
        assertTrue(csv.where().test(""));
        assertTrue(csv.where().test("a,"));
        assertTrue(csv.where().test("a; "));
        assertFalse(csv.where().test("a,b"));
        assertFalse(csv.where().test("\"a,"), "inside a quoted field the quote closes it");
        assertTrue(csv.where().test("\"a\",\"b\","));
        assertFalse(csv.where().test("Bob;30;Smith, "), "a comma in a table separated by semicolons");
        assertFalse(csv.where().test("Bob;Smith, "), "as many semicolons as commas tell nothing");
        assertTrue(csv.where().test("a;b,c;"));
        assertTrue(csv.where().test("24\" wide,"), "a quote within a field opens nothing");
        final var tsv = new TsvLanguage().editingRules().quotes();
        assertTrue(tsv.where().test("a\t"));
        assertFalse(tsv.where().test("a,"));
        assertFalse(tsv.where().test("\"a\t"));
    }

    @Test
    void tabAlwaysInsertsATabInTsv() {
        final var indent = new TsvLanguage().editingRules().indent();
        assertEquals("\t", indent.unit());
        assertTrue(indent.fixed(), "no setting replaces the delimiter");
        assertFalse(new CsvLanguage().editingRules().indent().fixed());
    }

    @Test
    void bringTheirFeatures() {
        for (final Language language : List.of(new CsvLanguage(), new TsvLanguage())) {
            assertTrue(language.highlighter().isPresent());
            assertTrue(language.validator().isPresent());
            assertTrue(language.formatter().isPresent());
            assertTrue(language.outliner().isPresent());
            assertTrue(language.escaper().isEmpty());
        }
        assertEquals(List.of("sort-by-column", "delete-column", "copy-column", "copy-markdown", "align-columns",
                "shrink-columns"), new CsvLanguage().commands().stream().map(LanguageCommand::id).toList());
        assertEquals(List.of("sort-by-column", "delete-column", "copy-column", "copy-markdown"),
                new TsvLanguage().commands().stream().map(LanguageCommand::id).toList());
    }

    @Test
    void textsExistInEnglishAndGerman() {
        final var english = ResourceBundle.getBundle("name.ulbricht.albedo.lang.csv.messages", Locale.ROOT);
        final var german = ResourceBundle.getBundle("name.ulbricht.albedo.lang.csv.messages", Locale.GERMAN);
        assertEquals(english.keySet(), german.keySet());
        assertEquals("Spaltenname „a“ ist schon der Name der Spalte 1",
                MessageFormat.format(german.getString("diagnostic.duplicateName"), "a", "1"));
    }
}
