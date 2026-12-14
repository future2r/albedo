package name.ulbricht.albedo.lang.yaml;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.List;
import java.util.Locale;
import java.util.Optional;

import name.ulbricht.albedo.spi.FormatException;
import name.ulbricht.albedo.spi.FormatSettings;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

final class YamlFormatterTest {

    private final YamlFormatter formatter = new YamlFormatter();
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
    void indentsEveryLevelEvenly() throws FormatException {
        assertEquals("""
                a:
                  b:
                    c: 1
                  d:
                    - x
                    - y: 1
                      z: 2
                e: 3""", format("""
                a:
                    b:
                         c: 1
                    d:
                    -   x
                    -   y:   1
                        z: 2
                e:    3"""));
    }

    @Test
    void theNumberOfSpacesAndSequencesBelowTheirKey() throws FormatException {
        final var text = "a:\n  - 1\n  - b:\n      c: 2\n";
        final var settings = FormatSettings.defaults().with(YamlFormatter.INDENT, 4)
                .with(YamlFormatter.SEQUENCES, false);
        assertEquals("a:\n- 1\n- b:\n      c: 2\n", this.formatter.format(text, settings));
        assertEquals("a:\n    - 1\n    - b:\n          c: 2\n",
                this.formatter.format(text, FormatSettings.defaults().with(YamlFormatter.INDENT, 4)));
        assertEquals("a:\n   - 1\n   - b:\n        c: 2\n", this.formatter.format(text,
                FormatSettings.defaults().withIndent(Optional.of("   "))), "the prescribed indentation");
        assertEquals("a:\n  - 1\n  - b:\n      c: 2\n", this.formatter.format(text,
                FormatSettings.defaults().withIndent(Optional.of("\t"))), "no tabs in YAML");
    }

    @Test
    void commentsFollowTheLineAfterThem() throws FormatException {
        assertEquals("""
                # head
                a:
                  # about b
                  b: 1 # after b
                # about c
                c: 2
                """, format("""
                # head
                a:
                      # about b
                      b: 1 # after b
                  # about c
                c: 2
                """));
    }

    @Test
    void blockScalarsMoveWithTheirKey() throws FormatException {
        assertEquals("""
                job:
                  run: |
                    echo a
                      indented

                    echo b
                  next: >2
                     text
                end: 1
                """, format("""
                job:
                    run: |
                      echo a
                        indented

                      echo b
                    next: >2
                       text
                end: 1
                """));
    }

    @Test
    void scalarsOnSeveralLinesAndFlowCollections() throws FormatException {
        assertEquals("""
                a:
                  b: one
                    two
                  c: "x
                    y"
                  d: [1,
                     2]
                """, format("""
                a:
                      b:   one
                        two
                      c: "x
                       y"
                      d: [1,
                         2]
                """));
    }

    @Test
    void whiteSpaceInsideValuesStays() throws FormatException {
        assertEquals("a: 'x   y'\nb: {k:  v}\nc: \"q  \"\nkey: value", format("a  : 'x   y'   \nb: {k:  v}\n"
                + "c: \"q  \"\t\nkey:  value"));
    }

    @Test
    void documentsAndDirectives() throws FormatException {
        assertEquals("%YAML 1.2\n---\na:\n  b: 1\n...\n---\n- x\n", format("%YAML 1.2\n---\na:\n     b: 1\n...\n"
                + "---\n-    x\n"));
    }

    @Test
    void theWorkflowAndTheCompositionStayAsTheyAre() throws FormatException {
        assertEquals(YamlValidatorTest.WORKFLOW, format(YamlValidatorTest.WORKFLOW));
        assertEquals(YamlValidatorTest.STREAM, format(YamlValidatorTest.STREAM));
        final var compose = format(YamlValidatorTest.COMPOSE);
        assertEquals(compose, format(compose), "formatting twice changes nothing");
        assertEquals(List.of(), new YamlValidator().validate(compose));
    }

    @Test
    void aTextWithAnErrorIsNotFormatted() {
        final var error = assertThrows(FormatException.class, () -> format("a: [1, 2\nb: 3"));
        assertEquals(3, error.offset());
    }

    private String format(final String text) throws FormatException {
        return this.formatter.format(text, FormatSettings.defaults());
    }
}
