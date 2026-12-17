package name.ulbricht.albedo.lang.csv;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;

import name.ulbricht.albedo.spi.Highlighter;
import name.ulbricht.albedo.spi.Token;
import name.ulbricht.albedo.spi.TokenType;

import org.junit.jupiter.api.Test;

final class TableHighlighterTest {

    private final TableHighlighter csv = new TableHighlighter((char) 0);

    @Test
    void theHeadingIsBoldAndTheColumnsTakeTurns() {
        final var heading = this.csv.highlight("id,name", this.csv.initialState());
        assertEquals(List.of(new Token(0, 2, TokenType.HEADER_1), new Token(2, 1, TokenType.PUNCTUATION),
                new Token(3, 4, TokenType.HEADER_2)), heading.tokens());
        final var row = this.csv.highlight("1,ab", heading.next());
        assertEquals(List.of(new Token(0, 1, TokenType.COLUMN_1), new Token(1, 1, TokenType.PUNCTUATION),
                new Token(2, 2, TokenType.COLUMN_2)), row.tokens());
        assertEquals(heading.next(), row.next(), "every row ends in the same state");
    }

    @Test
    void theColoursRepeatAfterSixColumns() {
        final var row = this.csv.highlight("a,b,c,d,e,f,g", second());
        assertEquals(new Token(12, 1, TokenType.COLUMN_1), row.tokens().getLast());
    }

    @Test
    void theFirstLineTellsTheDelimiterToTheOthers() {
        final var heading = this.csv.highlight("a;b,c;d", this.csv.initialState());
        assertEquals(new TableHighlighter.Position(';', false, 0, false), heading.next());
        final var row = this.csv.highlight("1,2;3", heading.next());
        assertEquals(List.of(new Token(0, 3, TokenType.COLUMN_1), new Token(3, 1, TokenType.PUNCTUATION),
                new Token(4, 1, TokenType.COLUMN_2)), row.tokens());
    }

    @Test
    void quotedFieldsWithDoubledQuotesAndDelimiters() {
        final var row = this.csv.highlight("\"a,\"\"b\"\"\",c", second());
        assertEquals(List.of(new Token(0, 3, TokenType.COLUMN_1), new Token(3, 2, TokenType.ESCAPE),
                new Token(5, 1, TokenType.COLUMN_1), new Token(6, 2, TokenType.ESCAPE),
                new Token(8, 1, TokenType.COLUMN_1), new Token(9, 1, TokenType.PUNCTUATION),
                new Token(10, 1, TokenType.COLUMN_2)), row.tokens());
    }

    @Test
    void aQuotedFieldGoesOnInTheNextLine() {
        final var first = this.csv.highlight("1,\"two", second());
        assertEquals(new TableHighlighter.Position(',', false, 1, true), first.next());
        final var second = this.csv.highlight("lines\",3", first.next());
        assertEquals(List.of(new Token(0, 6, TokenType.COLUMN_2), new Token(6, 1, TokenType.PUNCTUATION),
                new Token(7, 1, TokenType.COLUMN_3)), second.tokens());
        assertEquals(new TableHighlighter.Position(',', false, 0, false), second.next());
    }

    @Test
    void aQuotedHeadingStaysTheHeadingOnItsNextLine() {
        final var first = this.csv.highlight("\"a", this.csv.initialState());
        final var second = this.csv.highlight("b\",c", first.next());
        assertEquals(TokenType.HEADER_1, second.tokens().getFirst().type());
        assertEquals(TokenType.HEADER_2, second.tokens().getLast().type());
    }

    @Test
    void aHeadingOverSeveralLinesTellsTheDelimiter() {
        final var first = this.csv.highlight("\"Unit", this.csv.initialState());
        final var second = this.csv.highlight("price\";Name", first.next());
        assertEquals(List.of(new Token(0, 6, TokenType.HEADER_1), new Token(6, 1, TokenType.PUNCTUATION),
                new Token(7, 4, TokenType.HEADER_2)), second.tokens());
        final var row = this.csv.highlight("2,5;x", second.next());
        assertEquals(new Token(0, 3, TokenType.COLUMN_1), row.tokens().getFirst());
        assertEquals(first.next(), this.csv.highlight("a, b", first.next()).next(), "a line in quotes tells nothing");
        final var open = this.csv.highlight("a|\"b", this.csv.initialState());
        assertEquals(new TableHighlighter.Position('|', true, 1, true), open.next(), "a line with a delimiter does");
    }

    @Test
    void quotesOutOfPlaceAreErrors() {
        assertEquals(List.of(new Token(0, 1, TokenType.COLUMN_1), new Token(1, 1, TokenType.ERROR),
                new Token(2, 1, TokenType.COLUMN_1)), this.csv.highlight("a\"b", second()).tokens());
        assertEquals(List.of(new Token(0, 3, TokenType.COLUMN_1), new Token(3, 2, TokenType.ERROR)),
                this.csv.highlight("\"a\" x", second()).tokens());
        assertEquals(List.of(new Token(0, 3, TokenType.COLUMN_1)), this.csv.highlight("\"a\"  ", second()).tokens(),
                "blanks after the quote are padding");
    }

    @Test
    void emptyFieldsHaveNoTokens() {
        assertEquals(List.of(new Token(0, 1, TokenType.PUNCTUATION), new Token(1, 1, TokenType.PUNCTUATION)),
                this.csv.highlight(",,", second()).tokens());
        assertEquals(List.of(), this.csv.highlight("", second()).tokens());
    }

    @Test
    void tsvSplitsAtTabsOnly() {
        final var tsv = new TableHighlighter('\t');
        final var heading = tsv.highlight("a,b\tc", tsv.initialState());
        assertEquals(List.of(new Token(0, 3, TokenType.HEADER_1), new Token(3, 1, TokenType.PUNCTUATION),
                new Token(4, 1, TokenType.HEADER_2)), heading.tokens());
    }

    // the state after a heading with commas
    private Highlighter.State second() {
        return this.csv.highlight("h,h", this.csv.initialState()).next();
    }
}
