package name.ulbricht.albedo.lang.csv;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Locale;
import java.util.Optional;

import name.ulbricht.albedo.spi.Diagnostic;
import name.ulbricht.albedo.spi.Fix;
import name.ulbricht.albedo.spi.Severity;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

final class TableValidatorTest {

    private final TableValidator csv = new TableValidator(Optional.empty());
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
    void aGoodTableHasNoProblems() {
        assertEquals(List.of(), this.csv.validate("a,b\n1,\"x,\"\"y\"\"\"\n\"multi\nline\",3\n"));
        assertEquals(List.of(), this.csv.validate(""));
        assertEquals(List.of(), this.csv.validate("one\n\nvalue"), "a blank line is a value in one column");
        assertEquals(List.of(), this.csv.validate("a , b\n \"1\" , 2"), "blanks around quotes are padding");
    }

    @Test
    void anOpenQuoteIsClosedAtTheEndOfItsLine() {
        final var text = "a,b\n1,\"two\n3,4";
        final var problem = single(text);
        assertEquals(Severity.ERROR, problem.severity());
        assertEquals(6, problem.offset());
        assertEquals("Quoted field without its closing quote", problem.message());
        assertEquals("a,b\n1,\"two\"\n3,4", apply(text, problem.fixes().getFirst()));
        assertEquals(List.of(), this.csv.validate(apply(text, problem.fixes().getFirst())));
    }

    @Test
    void textAfterTheClosingQuoteMovesIntoTheQuotes() {
        final var text = "a,b\n\"x\" y,2";
        final var problem = single(text);
        assertEquals(8, problem.offset());
        assertEquals(1, problem.length());
        assertEquals("a,b\n\"x y\",2", apply(text, problem.fixes().getFirst()));
    }

    @Test
    void aQuoteInAPlainFieldIsQuoted() {
        final var text = "a,b\n5\" disk,2";
        final var problem = single(text);
        assertEquals(5, problem.offset());
        assertEquals("Quote in a field without quotes", problem.message());
        assertEquals("a,b\n\"5\"\" disk\",2", apply(text, problem.fixes().getFirst()));
    }

    @Test
    void aShortRowGetsTheMissingFields() {
        final var text = "a,b,c\n1\n";
        final var problem = single(text);
        assertEquals(Severity.WARNING, problem.severity());
        assertEquals("Fields in this row: 1, in the heading: 3", problem.message());
        assertEquals(7, problem.offset());
        assertEquals(0, problem.length());
        assertEquals("a,b,c\n1,,\n", apply(text, problem.fixes().getFirst()));
    }

    @Test
    void emptyFieldsTooManyAreRemoved() {
        final var text = "a;b\n1;2;;";
        final var problem = single(text);
        assertEquals(8, problem.offset());
        assertEquals("a;b\n1;2", apply(text, problem.fixes().getFirst()));
        assertTrue(single("a,b\n1,2,3").fixes().isEmpty(), "a value is not removed");
    }

    @Test
    void aBlankLineBetweenRowsIsRemoved() {
        final var text = "a,b\n1,2\n\n3,4";
        final var problem = single(text);
        assertEquals(8, problem.offset());
        assertEquals("Blank line between the rows", problem.message());
        assertEquals("a,b\n1,2\n3,4", apply(text, problem.fixes().getFirst()));
        assertEquals("a,b\n1,2\n", apply("a,b\n1,2\n\n", single("a,b\n1,2\n\n").fixes().getFirst()));
    }

    @Test
    void aColumnNameTwiceIsAWarning() {
        final var problem = single("id,name,id\n1,2,3");
        assertEquals(8, problem.offset());
        assertEquals(2, problem.length());
        assertEquals("Column name \"id\" is already the name of column 1", problem.message());
        assertTrue(problem.fixes().isEmpty());
    }

    @Test
    void problemsAreOrderedByTheirPlace() {
        final var problems = this.csv.validate("a,b,a\n1\"\n");
        assertEquals(List.of(4, 7, 8), problems.stream().map(Diagnostic::offset).toList());
    }

    @Test
    void tsvCountsTabs() {
        final var tsv = new TableValidator(Optional.of(Dialect.TSV));
        assertEquals(List.of(), tsv.validate("a,b\tc\n1,2\t3"));
        assertEquals("a\tb\n1\t", apply("a\tb\n1", tsv.validate("a\tb\n1").getFirst().fixes().getFirst()));
    }

    @Test
    void theNumberOfProblemsIsLimited() {
        final var text = "a,b\n" + "1\n".repeat(TableValidator.MAX_PROBLEMS + 10);
        assertEquals(TableValidator.MAX_PROBLEMS, this.csv.validate(text).size());
    }

    private Diagnostic single(final String text) {
        final var problems = this.csv.validate(text);
        assertEquals(1, problems.size(), problems::toString);
        return problems.getFirst();
    }

    private static String apply(final String text, final Fix fix) {
        final var result = new StringBuilder(text);
        for (final var replacement : fix.replacements().reversed()) {
            result.replace(replacement.offset(), replacement.offset() + replacement.length(), replacement.text());
        }
        return result.toString();
    }
}
