package name.ulbricht.albedo.lang.csv;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Locale;
import java.util.Optional;

import name.ulbricht.albedo.spi.Outline;
import name.ulbricht.albedo.spi.Symbol;
import name.ulbricht.albedo.spi.SymbolKind;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

final class TableOutlinerTest {

    private final TableOutliner csv = new TableOutliner(Optional.empty());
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
    void theColumnsOfTheHeadingAreTheParts() {
        final var outline = this.csv.outline("id; \"full name\" ;\n1;2;3");
        assertTrue(outline.complete());
        assertEquals(List.of(Symbol.leaf("id", "column 1", SymbolKind.PROPERTY, 0, 2, 0),
                Symbol.leaf("full name", "column 2", SymbolKind.PROPERTY, 3, 16, 4),
                Symbol.leaf("(column 3)", "column 3", SymbolKind.PROPERTY, 17, 17, 17)), outline.roots());
    }

    @Test
    void aLongHeadingIsShortened() {
        final var name = new TableOutliner(Optional.empty()).outline("a," + "x".repeat(100_000) + "\n1,2").roots()
                .getLast().name();
        assertEquals("x".repeat(TableOutliner.MAX_NAME - 1) + "\u2026", name);
    }

    @Test
    void anEmptyTextHasNoColumns() {
        assertEquals(Outline.EMPTY, this.csv.outline(""));
        assertEquals(Outline.EMPTY, this.csv.outline("\na,b"));
    }

    @Test
    void anOpenQuoteInTheHeadingLeavesItIncomplete() {
        final var outline = this.csv.outline("a,\"b\nc");
        assertFalse(outline.complete());
        assertEquals("b c", outline.roots().getLast().name());
    }
}
