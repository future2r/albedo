package name.ulbricht.albedo.lang.properties;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.io.IOException;
import java.io.StringReader;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Properties;
import java.util.Set;

import name.ulbricht.albedo.spi.Diagnostic;
import name.ulbricht.albedo.spi.Fix;
import name.ulbricht.albedo.spi.Severity;
import name.ulbricht.albedo.spi.ValidationContext;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

final class PropertiesValidatorTest {

    private Locale locale;

    @BeforeEach
    void english() {
        this.locale = Locale.getDefault();
        Locale.setDefault(Locale.ROOT);
    }

    @AfterEach
    void restore() {
        Locale.setDefault(this.locale);
    }

    @Test
    void marksMalformedEscapesAndDuplicateKeys() {
        final var text = "a = \\u00e4\n# a = 1\nb = \\u12x \\\n  \\uZ\na\\u0020 = 2\n  a=3";
        assertEquals(List.of(
                new Diagnostic(23, 4, Severity.ERROR, "Malformed \\uXXXX escape"),
                new Diagnostic(33, 2, Severity.ERROR, "Malformed \\uXXXX escape"),
                new Diagnostic(51, 1, Severity.WARNING, "Duplicate key \"a\", already in line 1")),
                plain(new PropertiesValidator().validate(text)));
    }

    @Test
    void onlyAsciiDigitsAreHexadecimal() {
        assertEquals(List.of(new Diagnostic(4, 2, Severity.ERROR, "Malformed \\uXXXX escape")),
                plain(new PropertiesValidator().validate("key=\\u\u0660\u0660\u0664\u0661")), "Arabic-Indic digits");
        assertEquals(List.of(new Diagnostic(4, 2, Severity.ERROR, "Malformed \\uXXXX escape")),
                plain(new PropertiesValidator().validate("key=\\u\uff10\uff10\uff14\uff11")), "fullwidth digits");
    }

    @Test
    void validTextHasNoProblems() {
        assertEquals(List.of(), new PropertiesValidator().validate("a = 1\nb = 2 \\\\\nc = \\u0041\n"));
    }

    @Test
    void theFilesOfABundleAreComparedWithEachOther() {
        final var context = new Folder("messages.properties",
                Map.of("messages_de.properties", "a = 1\nmore = 3\nextra = 4", "other.txt", "only = 0"));
        assertEquals(List.of(
                new Diagnostic(0, 0, Severity.WARNING,
                        "Keys of messages_de.properties that are missing here: more, extra"),
                new Diagnostic(6, 4, Severity.WARNING, "Key \"only\" is missing in messages_de.properties")),
                plain(new PropertiesValidator().validate("a = 1\nonly = 2", context)));
    }

    @Test
    void aBundleNeedsNoBaseFileAndAKeyMayBeMissingInSeveralFiles() {
        final var context = new Folder("messages_en.properties", Map.of(
                "messages_de.properties", "a = 1\nb = 2\nz = 0",
                "messages_fr.properties", "",
                "messages_it.properties", "z = 0"));
        assertEquals(List.of(
                new Diagnostic(0, 0, Severity.WARNING, "Keys of messages_de.properties that are missing here: b"),
                new Diagnostic(0, 1, Severity.WARNING,
                        "Key \"a\" is missing in messages_fr.properties, messages_it.properties"),
                new Diagnostic(6, 1, Severity.WARNING, "Key \"z\" is missing in messages_fr.properties")),
                plain(new PropertiesValidator().validate("a = 1\nz = 0", context)));
    }

    @Test
    void aFileOfACountryMayLackTheKeysOfTheFileOfItsLanguage() {
        final var validator = new PropertiesValidator();
        final var all = "a = 1\nb = 2";
        assertEquals(List.of(), validator.validate(all, new Folder("messages.properties",
                Map.of("messages_de.properties", all, "messages_de_CH.properties", "a = 1"))));
        assertEquals(List.of(), validator.validate(all, new Folder("messages_de.properties",
                Map.of("messages.properties", all, "messages_de_CH.properties", "a = 1"))));
        final var swiss = new Folder("messages_de_CH.properties",
                Map.of("messages.properties", all, "messages_de.properties", all));
        assertEquals(List.of(), validator.validate("a = 1", swiss));
        assertEquals(List.of(new Diagnostic(6, 1, Severity.WARNING,
                "Key \"c\" is missing in messages.properties, messages_de.properties")),
                validator.validate("a = 1\nc = 3", swiss).stream().map(found -> new Diagnostic(found.offset(),
                        found.length(), found.severity(), found.message().replace(
                                "messages_de.properties, messages.properties",
                                "messages.properties, messages_de.properties"))).toList(),
                "a key that only the country has");
        assertEquals(List.of(new Diagnostic(0, 0, Severity.WARNING,
                "Keys of messages_de_CH.properties that are missing here: c")),
                plain(validator.validate("a = 1", new Folder("messages_de.properties",
                        Map.of("messages_de_CH.properties", "c = 3\na = 1")))));
        assertEquals(1, validator.validate(all, new Folder("messages.properties",
                Map.of("messages_de_CH.properties", "a = 1"))).size(), "the file of the language does not exist");
    }

    @Test
    void filesThatShareNoKeyAreNoBundleUnlessOneHasNoneYet() {
        final var validator = new PropertiesValidator();
        assertEquals(List.of(), validator.validate("url = x", new Folder("config.properties",
                Map.of("config_id.properties", "first = 1\nsecond = 2"))), "only the name looks like a bundle");
        assertEquals(List.of(new Diagnostic(0, 3, Severity.WARNING, "Key \"url\" is missing in config_de.properties")),
                validator.validate("url = x", new Folder("config.properties", Map.of("config_de.properties", ""))),
                "a new translation without keys");
    }

    @Test
    void manyMissingKeysAreNamedInPartAndTheWarningGoesToTheFirstLineThatIsNotBlank() {
        final var keys = new StringBuilder();
        for (var key = 1; key <= 12; key++) {
            keys.append("k").append(key).append(" = ").append(key).append('\n');
        }
        final var context = new Folder("t.properties", Map.of("t_de.properties", keys.toString()));
        assertEquals(List.of(new Diagnostic(3, 0, Severity.WARNING,
                "Keys of t_de.properties that are missing here: k1, k2, k3, k4, k5, k6, k7, k8, k9, k10 and 2 more")),
                plain(new PropertiesValidator().validate("\n  # nothing", context)));
    }

    @Test
    void filesThatCannotBeReadAndTextsWithoutAFileAreNotCompared() {
        final var unreadable = new Folder("messages.properties", Map.of()) {

            @Override
            public List<String> siblings() {
                return List.of("messages_de.properties");
            }
        };
        final var validator = new PropertiesValidator();
        assertEquals(validator.validate("a = 1\na = 2"), validator.validate("a = 1\na = 2", unreadable));
        assertEquals(validator.validate("a = 1\na = 2"), validator.validate("a = 1\na = 2", ValidationContext.NONE));
        assertEquals(List.of(), validator.validate("a = 1",
                new Folder("notes.txt", Map.of("notes_de.properties", "b = 2"))), "no Properties file");
    }

    @Test
    void aMalformedEscapeIsFixedByEscapingTheBackslash() throws IOException {
        final var text = "b = \\u12x";
        final var fix = only(new PropertiesValidator().validate(text)).fixes().getFirst();
        assertEquals("Escape the backslash", fix.title());
        final var fixed = apply(text, fix);
        assertEquals("b = \\\\u12x", fixed);
        assertEquals(List.of(), new PropertiesValidator().validate(fixed));
        assertEquals("\\u12x", load(fixed).getProperty("b"));
    }

    @Test
    void aDuplicateKeyIsFixedByRemovingOneOfTheEntries() throws IOException {
        final var text = "a = 1\nb = 2\na = 3 \\\n  continued\nc = 4";
        final var fixes = only(new PropertiesValidator().validate(text)).fixes();
        assertEquals(List.of("Remove this entry", "Remove the entry in line 1"),
                fixes.stream().map(Fix::title).toList());
        assertEquals("a = 1\nb = 2\nc = 4", apply(text, fixes.get(0)), "with its continued line");
        final var withoutFirst = apply(text, fixes.get(1));
        assertEquals("b = 2\na = 3 \\\n  continued\nc = 4", withoutFirst);
        assertEquals(load(text), load(withoutFirst), "the first entry never counted");
        assertEquals(List.of(), new PropertiesValidator().validate(withoutFirst));

        final var last = new PropertiesValidator().validate("a = 1\na = 2").getFirst().fixes();
        assertEquals("a = 1", apply("a = 1\na = 2", last.get(0)), "the last line takes the separator before it");
        assertEquals("a = 2", apply("a = 1\na = 2", last.get(1)));
        final var indented = "\n  a = 1\n\t a = 2\nb = 3";
        final var white = new PropertiesValidator().validate(indented).getFirst().fixes();
        assertEquals("\n  a = 1\nb = 3", apply(indented, white.get(0)), "with the white space before it");
        assertEquals("\n\t a = 2\nb = 3", apply(indented, white.get(1)));
        final var ended = new PropertiesValidator().validate("a = 1\na = 2 \\\n\nb = 3").getFirst().fixes();
        assertEquals("a = 1\n\nb = 3", apply("a = 1\na = 2 \\\n\nb = 3", ended.getFirst()),
                "the empty line that ends the entry stays");
    }

    @Test
    void removingTheLastEntryLeavesNoBackslashThatBecomesAnEmptyKey() throws IOException {
        for (final var end : List.of("", "\n")) {
            final var text = "a = 1\n \\\n\\\na = 2" + end;
            final var fixed = apply(text, only(new PropertiesValidator().validate(text)).fixes().getFirst());
            assertEquals("a = 1" + end, fixed);
            assertEquals(Set.of("a"), load(fixed).keySet());
        }
        final var text = "\\\na = 1\na = 2";
        assertEquals("\\\na = 2", apply(text, only(new PropertiesValidator().validate(text)).fixes().get(1)),
                "a backslash before another entry stays");
        final var space = "a = 1\n\\ \na = 2\n";
        assertEquals("a = 1\n\\ \n", apply(space, only(new PropertiesValidator().validate(space)).fixes().getFirst()),
                "an escaped space is a key");
    }

    @Test
    void aBackslashAboveBlankLinesGoesWithTheLastEntryToo() throws IOException {
        for (final var text : List.of("b\n\\\n\nb", "b\n\\\n\n \\\n\nb", "b\n\\\n\n\nb\n", "b\n\\\nb")) {
            final var fix = only(new PropertiesValidator().validate(text)).fixes().getFirst();
            assertEquals("Remove this entry", fix.title());
            assertEquals(load("b"), load(apply(text, fix)), text);
        }
        assertEquals("b\n\n", apply("b\n\n\nb", only(new PropertiesValidator().validate("b\n\n\nb")).fixes()
                .getFirst()), "blank lines alone stay");
    }

    @Test
    void missingKeysAreNotJoinedToABackslashAtTheEndOfTheText() throws IOException {
        final var context = new Folder("m.properties", Map.of("m_de.properties", "a = 1\nc = d"));
        for (final var text : List.of("a = b\\", "a = b\\\n", "a = b\\\n  ", "a = b \\\n  more\\", "a = b\\\\")) {
            final var fix = only(new PropertiesValidator().validate(text, context)).fixes().getFirst();
            final var expected = load(text);
            expected.setProperty("c", "d");
            assertEquals(expected, load(apply(text, fix)), text);
        }
    }

    @Test
    void theMissingKeysOfAnotherFileAreAddedWithTheirValues() {
        final var context = new Folder("messages.properties",
                Map.of("messages_de.properties", "a = 1\nmore = 3\nextra = x \\\n  y\n"));
        final var validator = new PropertiesValidator();
        final var missing = validator.validate("a = 1", context).stream()
                .filter(diagnostic -> !diagnostic.fixes().isEmpty()).toList();
        final var fix = only(missing).fixes().getFirst();
        assertEquals("Add the missing keys of messages_de.properties", fix.title());
        final var fixed = apply("a = 1", fix);
        assertEquals("a = 1\nmore = 3\nextra = x y\n", fixed);
        assertEquals(List.of(), validator.validate(fixed, context));
        assertEquals("a = 1\nb = 2\n", apply("a = 1\n",
                only(validator.validate("a = 1\n", new Folder("m.properties", Map.of("m_de.properties",
                        "a = 1\nb = 2")))).fixes().getFirst()), "after the line separator at the end");
    }

    private static Diagnostic only(final List<Diagnostic> diagnostics) {
        assertEquals(1, diagnostics.size(), String.valueOf(diagnostics));
        return diagnostics.getFirst();
    }

    // the problems without their corrections
    private static List<Diagnostic> plain(final List<Diagnostic> diagnostics) {
        return diagnostics.stream().map(diagnostic -> new Diagnostic(diagnostic.offset(), diagnostic.length(),
                diagnostic.severity(), diagnostic.message())).toList();
    }

    // applies a correction as Albedo does
    private static String apply(final String text, final Fix fix) {
        final var result = new StringBuilder(text);
        for (final var replacement : fix.replacements().reversed()) {
            result.replace(replacement.offset(), replacement.offset() + replacement.length(), replacement.text());
        }
        return result.toString();
    }

    private static Properties load(final String text) throws IOException {
        final var properties = new Properties();
        properties.load(new StringReader(text));
        return properties;
    }

    /// A folder in memory.
    private static class Folder implements ValidationContext {

        private final String name;
        private final Map<String, String> files;

        Folder(final String name, final Map<String, String> files) {
            this.name = name;
            this.files = files;
        }

        @Override
        public Optional<String> fileName() {
            return Optional.of(this.name);
        }

        @Override
        public List<String> siblings() {
            return this.files.keySet().stream().sorted().toList();
        }

        @Override
        public Optional<String> read(final String file) {
            return Optional.ofNullable(this.files.get(file));
        }
    }
}
