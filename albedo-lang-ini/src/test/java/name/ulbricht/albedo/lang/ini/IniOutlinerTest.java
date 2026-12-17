package name.ulbricht.albedo.lang.ini;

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

final class IniOutlinerTest {

    private final IniOutliner outliner = new IniOutliner(Dialect.INI);

    @Test
    void sectionsHoldTheirKeys() {
        final var text = "top = 1\n; note\n[s1]\na = x\nbad line\nb=y\n\n[ s2 ]\n";
        final var outline = this.outliner.outline(text);
        assertTrue(outline.complete());
        assertEquals(List.of("top", "s1", "s2"), outline.roots().stream().map(Symbol::name).toList());
        assertEquals(List.of(SymbolKind.ENTRY, SymbolKind.OBJECT, SymbolKind.OBJECT),
                outline.roots().stream().map(Symbol::kind).toList());
        final var s1 = outline.roots().get(1);
        assertEquals(List.of(text.indexOf("[s1]"), text.indexOf("s1"), text.indexOf("b=y") + 3),
                List.of(s1.start(), s1.offset(), s1.end()));
        assertEquals(List.of("a", "b"), s1.children().stream().map(Symbol::name).toList());
        assertEquals(List.of("x", "y"), s1.children().stream().map(Symbol::detail).toList());
        assertEquals("s1 › b", this.outliner.path(List.of(s1, s1.children().get(1))));
        final var s2 = outline.roots().get(2);
        assertEquals(List.of(text.indexOf("[ s2 ]"), text.indexOf("[ s2 ]") + 6), List.of(s2.start(), s2.end()));
        assertTrue(s2.children().isEmpty());
    }

    @Test
    void aKeyReachesOverTheLinesItsValueGoesOnIn() {
        final var text = "[testenv]\ncommands =\n    pytest\n; note\n    flake8\ndeps = x";
        final var keys = this.outliner.outline(text).roots().getFirst().children();
        assertEquals(List.of("commands", "deps"), keys.stream().map(Symbol::name).toList());
        assertEquals("pytest flake8", keys.getFirst().detail());
        assertEquals(text.indexOf("flake8") + 6, keys.getFirst().end());

        final var spaced = "[o]\nhelp = first\n\n    second: 2\n\nb = 1";
        final var spacedKeys = this.outliner.outline(spaced).roots().getFirst().children();
        assertEquals(List.of("help", "b"), spacedKeys.stream().map(Symbol::name).toList());
        assertEquals("first second: 2", spacedKeys.getFirst().detail());
        assertEquals(spaced.indexOf("second: 2") + 9, spacedKeys.getFirst().end());
    }

    @Test
    void aSectionWithoutANameIsShownWithItsBrackets() {
        assertEquals(List.of("[]", "[]"), this.outliner.outline("[]\nk=1\n[").roots().stream().map(Symbol::name)
                .toList());
    }

    @Test
    void longValuesAreShortened() {
        final var detail = this.outliner.outline("key=" + "x".repeat(60)).roots().getFirst().detail();
        assertEquals(40, detail.length());
        assertTrue(detail.endsWith("…"));
    }

    @Test
    void manyPartsAreLeftOut() {
        final var keys = IntStream.range(0, Outline.MAX_SYMBOLS + 3).mapToObj(i -> "k" + i + "=v\n")
                .collect(Collectors.joining());
        final var flat = this.outliner.outline(keys);
        assertFalse(flat.complete());
        assertEquals(Outline.MAX_SYMBOLS, flat.roots().size());

        final var sections = this.outliner.outline("[s]\n" + keys + "[t]\nx=1");
        assertFalse(sections.complete());
        assertEquals(1, sections.roots().size());
        assertEquals(Outline.MAX_SYMBOLS - 1, sections.roots().getFirst().children().size());
    }

    @Test
    void aTextWithoutSectionsOrKeysHasNoParts() {
        assertTrue(this.outliner.outline("; only\n# comments\n").roots().isEmpty());
    }
}
