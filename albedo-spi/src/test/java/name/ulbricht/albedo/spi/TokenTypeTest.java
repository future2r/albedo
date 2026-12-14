package name.ulbricht.albedo.spi;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.Test;

final class TokenTypeTest {

    @Test
    void columnsTakeTheColoursInTurn() {
        assertEquals(TokenType.COLUMN_1, TokenType.column(0));
        assertEquals(TokenType.COLUMN_6, TokenType.column(5));
        assertEquals(TokenType.COLUMN_1, TokenType.column(TokenType.COLUMN_COLOURS));
        assertEquals(TokenType.COLUMN_3, TokenType.column(14));
    }

    @Test
    void headersHaveTheColoursOfTheirColumns() {
        assertEquals(TokenType.HEADER_1, TokenType.header(0));
        assertEquals(TokenType.HEADER_6, TokenType.header(5));
        assertEquals(TokenType.HEADER_2, TokenType.header(7));
    }

    @Test
    void neighbouringColumnsDiffer() {
        for (var index = 0; index < 20; index++) {
            assertNotEquals(TokenType.column(index), TokenType.column(index + 1));
        }
    }

    @Test
    void aColumnIsNotNegative() {
        assertThrows(IllegalArgumentException.class, () -> TokenType.column(-1));
        assertThrows(IllegalArgumentException.class, () -> TokenType.header(-1));
    }
}
