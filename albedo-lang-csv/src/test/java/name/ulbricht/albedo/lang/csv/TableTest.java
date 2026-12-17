package name.ulbricht.albedo.lang.csv;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;

import org.junit.jupiter.api.Test;

final class TableTest {

    private static final Dialect COMMA = new Dialect(',');

    @Test
    void theFirstLineTellsTheDelimiter() {
        assertEquals(',', Dialect.csv("a,b\nc;d;e;f").delimiter());
        assertEquals(';', Dialect.csv("a;b;c,d\n").delimiter());
        assertEquals('|', Dialect.csv("a|b").delimiter());
        assertEquals(',', Dialect.csv("\"a;b;c\",d").delimiter(), "not in quotes");
        assertEquals(',', Dialect.csv("plain").delimiter(), "a comma without any");
        assertEquals(',', Dialect.csv("a;b,c").delimiter(), "a tie goes to the comma");
    }

    @Test
    void aQuoteWithinAFieldHidesNoDelimiter() {
        assertEquals(';', Dialect.csv("Monitor 24\";Price\nA;199\n").delimiter());
        assertEquals(';', Dialect.csv("24\"\";a, \"b,c\",d;e;f\n").delimiter(), "after another delimiter");
        assertEquals(',', Dialect.csv("a, \"b;\"\";c;d\",e\n").delimiter(), "a doubled quote closes nothing");
    }

    @Test
    void aHeadingOverSeveralLinesTellsTheDelimiter() {
        assertEquals(';', Dialect.csv("\"Unit\nprice\";Name\n2,5;x\n3,5;y\n").delimiter());
        assertEquals(';', Dialect.csv("a,b;\"b\n\"\"c\"\"\n\";d;e\n1,2,3,4").delimiter());
        assertEquals('|', Dialect.csv("a|\"b\n1,2,3").delimiter(), "a quote without its partner counts for its line");
        assertEquals('|', Dialect.csv("a|b|c,\"d\ne\";f;g;h\n").delimiter(), "not a quoted field with the semicolon");
        assertEquals(';', Dialect.csv("Name;5\"\"\nA,B,C,\"x\"").delimiter(), "nor do two");
        assertEquals(';', Dialect.csv("Name;Size 5\"\nA,B,C,\"x\"").delimiter(), "a quote in a field");
    }

    @Test
    void rowsAndFields() {
        final var table = Table.read("a,b\n1,\n", COMMA);
        assertEquals(2, table.rows().size(), "the final line break starts no row");
        assertEquals(List.of("a", "b"), values(table.rows().get(0)));
        assertEquals(List.of("1", ""), values(table.rows().get(1)));
        final var empty = table.rows().get(1).fields().get(1);
        assertEquals(6, empty.start());
        assertEquals(6, empty.end());
        assertTrue(Table.read("", COMMA).rows().isEmpty());
        assertNull(Table.read("", COMMA).heading());
    }

    @Test
    void quotedFieldsHoldDelimitersLineBreaksAndDoubledQuotes() {
        final var table = Table.read("\"a,b\",\"x\ny\",\"say \"\"hi\"\"\"\nnext", COMMA);
        assertEquals(2, table.rows().size());
        assertEquals(List.of("a,b", "x\ny", "say \"hi\""), values(table.rows().getFirst()));
        final var field = table.rows().getFirst().fields().getFirst();
        assertEquals(0, field.open());
        assertEquals(4, field.close());
    }

    @Test
    void blanksAroundQuotesArePaddingButInPlainFieldsValues() {
        final var row = Table.read("  \"a\"  , b ", COMMA).rows().getFirst();
        assertEquals(List.of("a", " b "), values(row));
        assertEquals(2, row.fields().getFirst().open());
        assertEquals("\"a\"", row.fields().getFirst().trimmed("  \"a\"  , b "));
        assertEquals("b", row.fields().get(1).trimmed("  \"a\"  , b "));
    }

    @Test
    void misplacedQuotesAreReadAnyway() {
        final var table = Table.read("\"ab\"c,d\"e\n\"open,x\ny", COMMA);
        assertEquals(List.of("abc", "d\"e"), values(table.rows().getFirst()));
        final var open = table.rows().get(1).fields().getFirst();
        assertFalse(open.closed());
        assertEquals("open,x\ny", open.value(), "an open quote runs to the end");
        assertEquals(open, table.unclosed());
    }

    @Test
    void blankLinesAreRowsOfTheirOwn() {
        final var rows = Table.read("a\n\nb", COMMA).rows();
        assertEquals(3, rows.size());
        assertTrue(rows.get(1).blank());
        assertEquals(List.of(""), values(rows.get(1)));
    }

    @Test
    void tabsSeparateTsvAndAreNoBlanks() {
        final var row = Table.read("a b\t \"c\"", Dialect.TSV).rows().getFirst();
        assertEquals(List.of("a b", "c"), values(row));
        assertTrue(new Dialect(',').blank('\t'));
        assertFalse(Dialect.TSV.blank('\t'));
    }

    @Test
    void theFieldAtAPlace() {
        final var row = Table.read("ab,cd,", COMMA).rows().getFirst();
        assertEquals(0, row.fieldAt(0));
        assertEquals(0, row.fieldAt(2), "the end of a field before its delimiter");
        assertEquals(1, row.fieldAt(3));
        assertEquals(2, row.fieldAt(6));
        assertEquals(-1, row.fieldAt(7));
    }

    @Test
    void valuesAreQuotedWhenTheyNeedIt() {
        assertEquals("a", COMMA.field("a", false));
        assertEquals("\"a\"", COMMA.field("a", true));
        assertEquals("\"a,b\"", COMMA.field("a,b", false));
        assertEquals("\"x\"\"y\"", COMMA.field("x\"y", false));
        assertEquals("\"1\n2\"", COMMA.field("1\n2", false));
        assertEquals("a,b", Dialect.TSV.field("a,b", false));
        assertEquals("\"a\tb\"", Dialect.TSV.field("a\tb", false));
    }

    private static List<String> values(final Table.Row row) {
        return row.fields().stream().map(Table.Field::value).toList();
    }
}
