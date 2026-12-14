package name.ulbricht.albedo.lang.properties;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

import name.ulbricht.albedo.spi.Outline;
import name.ulbricht.albedo.spi.Symbol;
import name.ulbricht.albedo.spi.SymbolKind;

import org.junit.jupiter.api.Test;

final class PropertiesOutlinerTest {

    private final PropertiesOutliner outliner = new PropertiesOutliner();

    @Test
    void everyKeyIsAPartWithTheStartOfItsValue() {
        final var text = "# settings\n\nname = Albedo\n  long\\ key: first \\\n      second\nlines\\nin=a\\tb\n";
        final var outline = this.outliner.outline(text);
        assertTrue(outline.complete());
        assertEquals(List.of("name", "long key", "lines\nin"), outline.roots().stream().map(Symbol::name).toList());
        assertEquals(List.of("Albedo", "first second", "a\tb"), outline.roots().stream().map(Symbol::detail).toList());
        final var multiline = outline.roots().get(1);
        assertEquals(List.of(SymbolKind.ENTRY, text.indexOf("long"), text.indexOf("long"),
                text.indexOf("second") + "second".length()),
                List.of(multiline.kind(), multiline.start(), multiline.offset(), multiline.end()));
        assertEquals("long key", this.outliner.path(List.of(multiline)));
    }

    @Test
    void longValuesAreShortened() {
        final var detail = this.outliner.outline("key=" + "x".repeat(60)).roots().getFirst().detail();
        assertEquals(40, detail.length());
        assertTrue(detail.endsWith("…"));
    }

    @Test
    void manyKeysAreLeftOut() {
        final var text = IntStream.range(0, Outline.MAX_SYMBOLS + 3).mapToObj(i -> "k" + i + "=v\n")
                .collect(Collectors.joining());
        final var outline = this.outliner.outline(text);
        assertFalse(outline.complete());
        assertEquals(Outline.MAX_SYMBOLS, outline.roots().size());
    }

    @Test
    void aTextWithoutPropertiesHasNoParts() {
        assertTrue(this.outliner.outline("! only\n# comments\n").roots().isEmpty());
    }
}
