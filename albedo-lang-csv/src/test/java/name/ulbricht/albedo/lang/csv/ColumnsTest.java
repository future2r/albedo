package name.ulbricht.albedo.lang.csv;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;

import java.time.Duration;
import java.util.Optional;

import name.ulbricht.albedo.spi.CommandContext;
import name.ulbricht.albedo.spi.CommandResult;
import name.ulbricht.albedo.spi.FormatException;

import org.junit.jupiter.api.Test;

final class ColumnsTest {

    private static final String PEOPLE = "name,age\nBob,30\nalice,4\nCarl,\n";

    private final Columns csv = new Columns(Optional.empty());

    @Test
    void sortsTextsWithoutRegardToCase() throws FormatException {
        assertEquals(new CommandResult.Replace("name,age\nalice,4\nBob,30\nCarl,\n"),
                this.csv.sort(CommandContext.at(PEOPLE, 1)));
    }

    @Test
    void sortsNumbersAsNumbersWithBlanksFirst() throws FormatException {
        assertEquals(new CommandResult.Replace("name,age\nCarl,\nalice,4\nBob,30\n"),
                this.csv.sort(CommandContext.at(PEOPLE, PEOPLE.indexOf("30"))));
    }

    @Test
    void sortingKeepsMultiLineRowsWhole() throws FormatException {
        final var text = "k,v\n2,\"two\nlines\"\n1,one";
        assertEquals(new CommandResult.Replace("k,v\n1,one\n2,\"two\nlines\""),
                this.csv.sort(CommandContext.at(text, 0)));
    }

    @Test
    void deletesTheColumnWithOneDelimiter() throws FormatException {
        assertEquals(new CommandResult.Replace("age\n30\n4\n\n"), this.csv.delete(CommandContext.at(PEOPLE, 0)));
        assertEquals(new CommandResult.Replace("name\nBob\nalice\nCarl\n"),
                this.csv.delete(CommandContext.at(PEOPLE, 6)));
        assertEquals(new CommandResult.Replace("a,b\n1\n"), this.csv.delete(CommandContext.at("a,b,c\n1\n", 5)),
                "a row without the column stays");
    }

    @Test
    void copiesTheValuesBelowTheHeading() throws FormatException {
        assertEquals(new CommandResult.Copy("30\n4\n"), this.csv.copy(CommandContext.at(PEOPLE, 7)));
        assertEquals(new CommandResult.Copy("x,y"), this.csv.copy(CommandContext.at("v\n\"x,y\"", 0)));
    }

    @Test
    void theCaretMustBeInARow() {
        assertThrows(FormatException.class, () -> this.csv.sort(CommandContext.at(PEOPLE, PEOPLE.length())));
        assertThrows(FormatException.class, () -> this.csv.copy(CommandContext.at("", 0)));
    }

    @Test
    void copiesAMarkdownTable() {
        assertEquals(new CommandResult.Copy("| a | b |\n| --- | --- |\n| 1 | x\\|y |\n| 2 |  |\n"),
                this.csv.markdown(CommandContext.at("a,b\n1,x|y\n\n2", 0)));
        assertEquals(new CommandResult.Copy(""), this.csv.markdown(CommandContext.at("", 0)));
    }

    @Test
    void alignsAndShrinksTheColumns() throws FormatException {
        final var text = "id,name,x\n1,\"Bob, Jr.\",y\n100 , a,\n";
        final var aligned = this.csv.align(text, true);
        assertEquals("id ,name" + " ".repeat(6) + ",x\n1  ,\"Bob, Jr.\",y\n100,a" + " ".repeat(9) + ",\n", aligned);
        assertEquals("id,name,x\n1,\"Bob, Jr.\",y\n100,a,\n", this.csv.align(aligned, false));
        assertEquals(aligned, this.csv.align(aligned, true), "aligning twice changes nothing");
        assertThrows(FormatException.class, () -> this.csv.align("a,\"b", true));
    }

    @Test
    void alignsByTheColumnsTheEditorShows() throws FormatException {
        assertEquals("a ,b\n\"x\ny\",1\n\uD83D\uDE00,2", this.csv.align("a,b\n\"x\ny\",1\n\uD83D\uDE00,2", true),
                "a field over two lines ends in its last line, an emoji takes two columns");
        assertEquals("a\tb,1\nc" + " ".repeat(8) + ",2", this.csv.align("a\tb,1\nc,2", true),
                "a tab reaches the next multiple of eight");
        assertEquals("a       ,b\tc,1\nlong one,d" + " ".repeat(7) + ",2",
                this.csv.align("a,b\tc,1\nlong one,d,2", true), "also in a later column");
    }

    @Test
    void sortsNumbersWithADecimalCommaWhereCommasDoNotSeparate() throws FormatException {
        final var text = "p;v\na;9,50\nb;10,00\nc;2,25\nd;1.234,5";
        assertEquals(new CommandResult.Replace("p;v\nc;2,25\na;9,50\nb;10,00\nd;1.234,5"),
                this.csv.sort(CommandContext.at(text, 2)));
        assertEquals(new CommandResult.Replace("p,v\nb,\"1,5\"\na,\"10,5\""),
                this.csv.sort(CommandContext.at("p,v\na,\"10,5\"\nb,\"1,5\"", 2)), "with commas they are texts");
    }

    @Test
    void pointsSeparateThousandsWhereTheColumnHasDecimalCommas() throws FormatException {
        assertEquals(new CommandResult.Replace("v;w\n2;\n9,50;\n10;\n1.234;"),
                this.csv.sort(CommandContext.at("v;w\n9,50;\n1.234;\n10;\n2;", 0)));
        assertEquals(new CommandResult.Replace("v;w\n-1.500;\n999;\n1.234;\n1.234.567;"),
                this.csv.sort(CommandContext.at("v;w\n1.234.567;\n999;\n-1.500;\n1.234;", 0)), "several points");
        assertEquals(new CommandResult.Replace("v;w\n1.234;\n2;\n10.5;"),
                this.csv.sort(CommandContext.at("v;w\n10.5;\n2;\n1.234;", 0)), "otherwise they are decimal points");
    }

    @Test
    void aColumnOfManyRowsIsDeletedQuickly() {
        final var rows = 200_000;
        final var padding = ";some more text in the row".repeat(2);
        final var text = "a;b;c;d\n" + ("1;2,5" + padding + "\n").repeat(rows);
        assertEquals(new CommandResult.Replace("b;c;d\n" + ("2,5" + padding + "\n").repeat(rows)),
                assertTimeoutPreemptively(Duration.ofSeconds(20), () -> this.csv.delete(CommandContext.at(text, 0))));
        assertEquals(new CommandResult.Replace("b\n" + "\"2,5\"\n".repeat(rows)), assertTimeoutPreemptively(
                Duration.ofSeconds(20),
                () -> this.csv.delete(CommandContext.at("a;b\n" + "1;2,5\n".repeat(rows), 0))));
    }

    @Test
    void deletingAColumnKeepsTheDelimiter() throws FormatException {
        assertEquals(new CommandResult.Replace("b;\"c,d\"\n2;3,5"),
                this.csv.delete(CommandContext.at("a;b;c,d\n1;2;3,5", 0)), "the heading tells the delimiter");
        assertEquals(new CommandResult.Replace("\"b|c\"\n\"2,5\"\n3"),
                this.csv.delete(CommandContext.at("a;b|c\n1;2,5\n1;3", 0)), "a single column has no delimiter");
        assertEquals(new CommandResult.Replace("b\n\"2,5\""), this.csv.delete(CommandContext.at("a;b\n1;2,5", 0)));
        assertEquals(new CommandResult.Replace("b;c\n2;3,5"),
                this.csv.delete(CommandContext.at("a;b;c\n1;2;3,5", 0)), "nothing else is quoted");
    }

    @Test
    void aQuoteWithinTheHeadingKeepsItsDelimiter() throws FormatException {
        assertEquals(new CommandResult.Replace("Price\n199\n"),
                this.csv.delete(CommandContext.at("Monitor 24\";Price\nA;199\n", 0)));
    }

    @Test
    void aHeadingOverSeveralLinesKeepsItsDelimiter() throws FormatException {
        final var text = "\"a\nb\";c;d\n1;2,5;3";
        assertEquals(new CommandResult.Replace("\"a\nb\";d\n1;3"),
                this.csv.delete(CommandContext.at(text, text.indexOf('c'))));
    }

    @Test
    void aTextWithAnOpenQuoteIsNeitherSortedNorLosesAColumn() {
        final var text = "a,b\n2,x\n1,\"y";
        final var sort = assertThrows(FormatException.class, () -> this.csv.sort(CommandContext.at(text, 0)));
        assertEquals(text.indexOf('"'), sort.offset());
        final var delete = assertThrows(FormatException.class, () -> this.csv.delete(CommandContext.at(text, 2)));
        assertEquals(text.indexOf('"'), delete.offset());
    }

    @Test
    void markdownEscapesBackslashes() {
        assertEquals(new CommandResult.Copy("| a |\n| --- |\n| C:\\\\temp\\\\ |\n"),
                this.csv.markdown(CommandContext.at("a\nC:\\temp\\", 0)));
    }
}
