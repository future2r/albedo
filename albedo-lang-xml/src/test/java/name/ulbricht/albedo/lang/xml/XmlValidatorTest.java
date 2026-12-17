package name.ulbricht.albedo.lang.xml;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Duration;
import java.util.List;
import java.util.Locale;

import name.ulbricht.albedo.spi.Diagnostic;
import name.ulbricht.albedo.spi.Fix;
import name.ulbricht.albedo.spi.Severity;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

final class XmlValidatorTest {

    private final XmlValidator validator = new XmlValidator();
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
        assertTrue(problems.getFirst().message().endsWith("\"</b>\""), "without the full stop of the parser");
        assertEquals(List.of(2), problems.stream().map(problem -> lineOf("<a>\n  <b>\n</a>", problem)).toList());
    }

    @Test
    void manyOpenElementsOnOneLineAreClosedQuickly() {
        final var count = 300_000;
        final var text = "  " + "<a>".repeat(count);
        final var fixes = assertTimeoutPreemptively(Duration.ofSeconds(20),
                () -> Repairs.at(text, text.length() - 1));
        assertEquals("\n  </a>".repeat(count), fixes.getFirst().replacements().getFirst().text());
        assertEquals("\n    </b>\n    </c>\n  </a>", Repairs.at("  <a>\n    <c><b>", 15).getFirst().replacements()
                .getFirst().text(), "each with the indentation of its line");
    }

    @Test
    void outsideOfTheRootElementNoCharacterCanBeEscaped() {
        for (final var text : List.of("<?xml version=\"1.0\"?>\n&r>text</r>", "<r/>\n&amp &", "<r/>\n< a")) {
            final var problems = this.validator.validate(text);
            assertEquals(1, problems.size(), text);
            assertEquals(List.of(), problems.getFirst().fixes(), text);
        }
    }

    @Test
    void anElementMayHaveAnyNumberOfAttributes() {
        final var text = new StringBuilder("<a");
        for (var i = 0; i < 1000; i++) {
            text.append(" a").append(i).append("=\"\"");
        }
        assertEquals(List.of(), this.validator.validate(text.append("/>").toString()));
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

    @Test
    void deeplyNestedElementsAreWellFormed() {
        assertEquals(List.of(), this.validator.validate("<a>".repeat(150) + "</a>".repeat(150)));
    }

    @Test
    void anErrorInAnEntityIsMarkedAtItsReference() {
        final var text = "<!DOCTYPE a [<!ENTITY e \"<b>\">]>\n\n\n<a>&e;</a>";
        final var problems = this.validator.validate(text);
        assertEquals(1, problems.size());
        assertEquals(text.indexOf("&e;"), problems.getFirst().offset());
        final var twice = "<!DOCTYPE a [<!ENTITY e \"<b/>\"><!ENTITY f \"</a>\">]>\n<a>&e;&f;</a>";
        assertEquals(twice.indexOf("&f;"), this.validator.validate(twice).getFirst().offset());
        final var nested = "<!DOCTYPE a [<!ENTITY f \"</a>\"><!ENTITY e \"x&f;\">]>\n<a>&amp;&e;</a>";
        assertEquals(nested.indexOf("&e;"), this.validator.validate(nested).getFirst().offset());
        final var attribute = "<!DOCTYPE a [<!ENTITY e \"<\">]>\n<a b=\"&amp;&e;\"/>";
        assertEquals(attribute.indexOf("&e;"), this.validator.validate(attribute).getFirst().offset());
    }

    @Test
    void otherWhiteSpaceOfUnicodeIsNoEmptyText() {
        assertEquals(1, this.validator.validate("　").size());
    }

    @Test
    void anEndTagOfAnotherElementIsRenamedOrTheElementsBetweenAreClosed() {
        final var text = "<a>\n  <b>\n</a>";
        final var fixes = this.validator.validate(text).getFirst().fixes();
        assertEquals(List.of("Change to </b>", "Insert </b> before"), fixes.stream().map(Fix::title).toList());
        assertEquals("<a>\n  <b>\n</b>", apply(text, fixes.get(0)),
                "<a> stays open: the next check offers its end tag");
        assertValid(apply(text, fixes.get(1)), "<a>\n  <b>\n</b></a>");
        final var deeper = "<a><b><c>x</a>";
        assertValid(apply(deeper, fix(deeper, "Insert </c></b> before")), "<a><b><c>x</c></b></a>");
        final var unknown = "<a><b>x</c></b></a>";
        assertEquals("<a><b>x</b></a>", apply(unknown, fix(unknown, "Remove </c>")));
        assertEquals(List.of("Change to </b>", "Remove </c>"),
                this.validator.validate(unknown).getFirst().fixes().stream().map(Fix::title).toList());
    }

    @Test
    void anEndTagWithoutAnOpenElementIsRemoved() {
        final var text = "<a/>\n</a>";
        assertValid(apply(text, fix(text, "Remove </a>")), "<a/>\n");
    }

    @Test
    void elementsStillOpenAtTheEndAreClosed() {
        final var text = "<a>\n  <b>\n    <c/>\n";
        assertValid(apply(text, fix(text, "Add </b></a> at the end")), text + "  </b>\n</a>\n");
        final var noBreak = "<a><b>x";
        assertValid(apply(noBreak, fix(noBreak, "Add </b></a> at the end")), noBreak + "\n</b>\n</a>");
    }

    @Test
    void ampersandsAndLessThanSignsBecomeReferences() {
        final var text = "<a>Tom & Jerry</a>";
        assertValid(apply(text, fix(text, "Write & as &amp;")), "<a>Tom &amp; Jerry</a>");
        final var attribute = "<a b=\"x&y\"/>";
        assertValid(apply(attribute, fix(attribute, "Write & as &amp;")), "<a b=\"x&amp;y\"/>");
        final var less = "<a>1 < 2</a>";
        assertValid(apply(less, fix(less, "Write < as &lt;")), "<a>1 &lt; 2</a>");
    }

    @Test
    void aMistakeAwayFromTheErrorIsNotCorrected() {
        assertEquals(List.of(), this.validator.validate("<a b=c/>").getFirst().fixes(), "nothing to correct");
        assertEquals(List.of(), this.validator.validate("<a>\n<b x=1>").getFirst().fixes(),
                "the end tags do not correct another error in the last tag");
        assertEquals(List.of(), this.validator.validate("<a>\n\n\n<b x='1' x='2'/></a>").getFirst().fixes());
    }

    private Fix fix(final String text, final String title) {
        final var fixes = this.validator.validate(text).getFirst().fixes();
        return fixes.stream().filter(fix -> fix.title().equals(title)).findFirst()
                .orElseThrow(() -> new AssertionError(title + " not in " + fixes));
    }

    private void assertValid(final String actual, final String expected) {
        assertEquals(expected, actual);
        assertEquals(List.of(), this.validator.validate(actual), "well-formed after the fix");
    }

    // applies a correction as Albedo does
    private static String apply(final String text, final Fix fix) {
        final var result = new StringBuilder(text);
        for (final var replacement : fix.replacements().reversed()) {
            result.replace(replacement.offset(), replacement.offset() + replacement.length(), replacement.text());
        }
        return result.toString();
    }

    private static int lineOf(final String text, final Diagnostic problem) {
        return (int) text.substring(0, problem.offset()).chars().filter(c -> c == '\n').count();
    }
}
