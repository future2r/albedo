package name.ulbricht.albedo.lang.xml;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;

import name.ulbricht.albedo.spi.Diagnostic;
import name.ulbricht.albedo.spi.Severity;

import org.junit.jupiter.api.Test;

final class XmlValidatorTest {

    private final XmlValidator validator = new XmlValidator();

    @Test
    void aWellFormedTextHasNoProblems() {
        assertEquals(List.of(),
                this.validator.validate("<?xml version=\"1.0\"?>\n<a b=\"1\"><c/>text &amp; more</a>\n"));
        assertEquals(List.of(), this.validator.validate(" \n"), "an empty file is not yet wrong");
    }

    @Test
    void theFirstErrorIsMarkedWhereTheParserStopped() {
        final var problems = this.validator.validate("<a>\n  <b>\n</a>");
        assertEquals(1, problems.size());
        assertEquals(Severity.ERROR, problems.getFirst().severity());
        assertEquals(List.of(2), problems.stream().map(problem -> lineOf("<a>\n  <b>\n</a>", problem)).toList());
    }

    @Test
    void nothingIsLoadedFromOutside() {
        final var text = "<!DOCTYPE a [<!ENTITY x SYSTEM \"file:///does/not/exist\">]><a>&x;</a>";
        assertEquals(List.of(), this.validator.validate(text));
        assertEquals(List.of(), this.validator.validate("<!DOCTYPE a SYSTEM \"http://example.invalid/a.dtd\"><a/>"));
    }

    @Test
    void tooManyExpandedEntitiesAreAnError() {
        final var entities = new StringBuilder("<!DOCTYPE a [<!ENTITY e0 \"lol\">");
        for (var i = 1; i < 12; i++) {
            entities.append("<!ENTITY e").append(i).append(" \"").append(("&e" + (i - 1) + ";").repeat(10))
                    .append("\">");
        }
        final var problems = this.validator.validate(entities + "]><a>&e11;</a>");
        assertEquals(1, problems.size());
    }

    private static int lineOf(final String text, final Diagnostic problem) {
        return (int) text.substring(0, problem.offset()).chars().filter(c -> c == '\n').count();
    }
}
