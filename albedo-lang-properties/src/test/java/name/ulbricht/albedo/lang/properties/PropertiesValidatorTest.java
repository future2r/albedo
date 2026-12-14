package name.ulbricht.albedo.lang.properties;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

import name.ulbricht.albedo.spi.Diagnostic;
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
                new PropertiesValidator().validate(text));
    }

    @Test
    void onlyAsciiDigitsAreHexadecimal() {
        assertEquals(List.of(new Diagnostic(4, 2, Severity.ERROR, "Malformed \\uXXXX escape")),
                new PropertiesValidator().validate("key=\\u\u0660\u0660\u0664\u0661"), "Arabic-Indic digits");
        assertEquals(List.of(new Diagnostic(4, 2, Severity.ERROR, "Malformed \\uXXXX escape")),
                new PropertiesValidator().validate("key=\\u\uff10\uff10\uff14\uff11"), "fullwidth digits");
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
                new PropertiesValidator().validate("a = 1\nonly = 2", context));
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
                new PropertiesValidator().validate("a = 1\nz = 0", context));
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
                new PropertiesValidator().validate("\n  # nothing", context));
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
