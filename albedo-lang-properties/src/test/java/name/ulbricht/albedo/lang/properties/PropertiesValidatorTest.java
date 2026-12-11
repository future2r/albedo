package name.ulbricht.albedo.lang.properties;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;
import java.util.Locale;

import name.ulbricht.albedo.spi.Diagnostic;
import name.ulbricht.albedo.spi.Severity;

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
}
