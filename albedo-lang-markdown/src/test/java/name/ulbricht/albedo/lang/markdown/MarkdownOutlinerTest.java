package name.ulbricht.albedo.lang.markdown;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;

import name.ulbricht.albedo.spi.Symbol;
import name.ulbricht.albedo.spi.SymbolKind;

import org.junit.jupiter.api.Test;

final class MarkdownOutlinerTest {

    @Test
    void headingsFormATree() {
        final var text = "# A\ntext\n## B\n### C\n## *D*\nE\n=\n```\n# no\n```\n";
        final var outline = new MarkdownOutliner().outline(text);
        assertTrue(outline.complete());
        assertEquals(List.of("A", "E"), outline.roots().stream().map(Symbol::name).toList());
        final var a = outline.roots().get(0);
        assertEquals(List.of("B", "D"), a.children().stream().map(Symbol::name).toList());
        assertEquals(List.of("C"), a.children().get(0).children().stream().map(Symbol::name).toList());
        assertEquals(0, a.start());
        assertEquals(text.indexOf("E\n="), a.end());
        assertEquals(2, a.offset());
        assertEquals(SymbolKind.OBJECT, a.kind());
        assertEquals(text.length(), outline.roots().get(1).end());
    }
}
