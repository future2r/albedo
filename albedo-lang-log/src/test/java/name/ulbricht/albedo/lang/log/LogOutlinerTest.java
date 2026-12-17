package name.ulbricht.albedo.lang.log;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Locale;

import name.ulbricht.albedo.spi.Outline;
import name.ulbricht.albedo.spi.Symbol;
import name.ulbricht.albedo.spi.SymbolKind;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

final class LogOutlinerTest {

    private final LogOutliner outliner = new LogOutliner();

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
    void warningsAndErrorsArePartsWithTheirTime() {
        final var text = """
                10:15:30.123 [main] INFO  com.example.App - Started
                10:15:31.001 [main] ERROR com.example.App - Failed
                java.lang.IllegalStateException: broken
                \tat com.example.App.run(App.java:12)
                10:15:32.000 [main] WARN  com.example.App - Retrying
                """;
        final var outline = this.outliner.outline(text);
        assertTrue(outline.complete());
        assertEquals(List.of("Error: Failed", "Warning: Retrying"),
                outline.roots().stream().map(Symbol::name).toList());
        final var error = outline.roots().getFirst();
        assertEquals(List.of(SymbolKind.ENTRY, "10:15:31.001", text.indexOf("10:15:31"), text.indexOf("10:15:31"),
                text.indexOf("(App.java:12)") + "(App.java:12)".length()),
                List.of(error.kind(), error.detail(), error.start(), error.offset(), error.end()));
    }

    @Test
    void entriesInTheDefaultLayoutOfPythonAreParts() {
        assertEquals(List.of("Warning: old", "Error: failed: now"), this.outliner.outline(
                "INFO:root:started\nWARNING:root:old\nERROR:app.db:failed: now\n").roots().stream()
                .map(Symbol::name).toList());
    }

    @Test
    void longMessagesAreShortened() {
        final var name = this.outliner.outline("ERROR " + "x".repeat(100)).roots().getFirst().name();
        assertEquals(60, name.length());
        assertTrue(name.endsWith("…"));
    }

    @Test
    void tooManyPartsMakeTheOutlineIncomplete() {
        final var text = "WARN x\n".repeat(Outline.MAX_SYMBOLS + 1);
        final var outline = this.outliner.outline(text);
        assertFalse(outline.complete());
        assertEquals(Outline.MAX_SYMBOLS, outline.roots().size());
    }
}
