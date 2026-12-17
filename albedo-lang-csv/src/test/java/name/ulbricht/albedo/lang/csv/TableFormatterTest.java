package name.ulbricht.albedo.lang.csv;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.List;
import java.util.Optional;

import name.ulbricht.albedo.spi.FormatException;
import name.ulbricht.albedo.spi.FormatSettings;

import org.junit.jupiter.api.Test;

final class TableFormatterTest {

    private final TableFormatter csv = new TableFormatter(Optional.empty());

    @Test
    void offersQuotingAndTrimming() {
        assertEquals(List.of("quote-all", "trim"), this.csv.options().stream().map(option -> option.id()).toList());
    }

    @Test
    void quotesOnlyWhereNeeded() throws FormatException {
        assertEquals("a,b\n1,x\n\"y,z\",\"say \"\"hi\"\"\"\n",
                this.csv.format("\"a\",b\n1,  \"x\"  \n\"y,z\",\"say \"\"hi\"\"\"\n", FormatSettings.defaults()));
    }

    @Test
    void quotesOutOfPlaceAreRepaired() throws FormatException {
        assertEquals("a,b\n\"5\"\" disk\",x y",
                this.csv.format("a,b\n5\" disk,\"x\" y", FormatSettings.defaults()));
    }

    @Test
    void blankLinesAndTheEndStay() throws FormatException {
        assertEquals("a\n\nb", this.csv.format("a\n\nb", FormatSettings.defaults()));
        assertEquals("", this.csv.format("", FormatSettings.defaults()));
    }

    @Test
    void aRowWithOnlyAnEmptyValueDoesNotBecomeABlankLine() throws FormatException {
        assertEquals("a\n\"\"\nb", this.csv.format("\"a\"\n \"\" \nb", FormatSettings.defaults()));
        assertEquals("a\n\"\"\nb", this.csv.format("a\n\"  \"\nb",
                FormatSettings.defaults().with(TableFormatter.TRIM, true)));
        assertEquals("a,b\n,", this.csv.format("a,b\n\"\",\"\"", FormatSettings.defaults()), "two fields");
        assertEquals("a\n\"\"\nb", new Columns(Optional.empty()).align("a\n\"\"\nb", true));
    }

    @Test
    void everyFieldInQuotesAndValuesTrimmed() throws FormatException {
        final var settings = FormatSettings.defaults().with(TableFormatter.QUOTE_ALL, true)
                .with(TableFormatter.TRIM, true);
        assertEquals("\"a\";\"b\"\n\"1\";\"\"", this.csv.format(" a ; b \n1;", settings));
    }

    @Test
    void theHeadingKeepsItsDelimiter() throws FormatException {
        final var text = "\"a,b,c\";d\n\"x,y\";1";
        final var formatted = this.csv.format(text, FormatSettings.defaults());
        assertEquals("\"a,b,c\";d\nx,y;1", formatted, "only the heading keeps the quotes it does not need");
        assertEquals(';', Dialect.csv(formatted).delimiter());
        assertEquals(formatted, this.csv.format(formatted, FormatSettings.defaults()));
        assertEquals("a,b\tc", new TableFormatter(Optional.of(Dialect.TSV)).format("\"a,b\"\tc",
                FormatSettings.defaults()), "TSV needs no such quotes");
    }

    @Test
    void anOpenQuoteStopsFormatting() {
        final var exception = assertThrows(FormatException.class,
                () -> this.csv.format("a,b\n1,\"open", FormatSettings.defaults()));
        assertEquals(6, exception.offset());
    }

    @Test
    void tsvKeepsCommas() throws FormatException {
        assertEquals("a,b\t\"c\td\"",
                new TableFormatter(Optional.of(Dialect.TSV)).format("\"a,b\"\t\"c\td\"", FormatSettings.defaults()));
    }
}
