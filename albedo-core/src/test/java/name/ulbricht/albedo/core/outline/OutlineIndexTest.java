package name.ulbricht.albedo.core.outline;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;

import name.ulbricht.albedo.core.testing.TestLanguage;
import name.ulbricht.albedo.spi.Outline;
import name.ulbricht.albedo.spi.Outliner;
import name.ulbricht.albedo.spi.Symbol;
import name.ulbricht.albedo.spi.SymbolKind;

final class OutlineIndexTest {

    private static final Outliner OUTLINER = TestLanguage.of("test").outliner().orElseThrow();

    private static OutlineIndex index(final String text) {
        return OutlineIndex.of(OUTLINER.outline(text), OUTLINER, text.lines().toList());
    }

    private static List<String> names(final List<OutlineIndex.Node> nodes) {
        return nodes.stream().map(node -> node.symbol().name()).toList();
    }

    @Test
    void theNodesHaveTheirPathsAndPlaces() {
        final var index = index("top=1\n[one]\na=x\nb=y\n[two]\nc=z");
        assertTrue(index.available());
        assertTrue(index.complete());
        assertEquals(List.of("top", "one", "two"), names(index.roots()));
        assertEquals(List.of("top", "one", "a", "b", "two", "c"), names(index.nodes()));
        final var b = index.nodes().get(3);
        assertEquals("one › b", b.path());
        assertEquals(3, b.line());
        assertEquals(0, b.column());
        assertEquals(1, b.depth());
        final var one = index.roots().get(1);
        assertEquals(1, one.line());
        assertEquals(1, one.column());
        assertEquals("y", b.symbol().detail());
    }

    @Test
    void theChainLeadsToTheInnermostPart() {
        final var index = index("[one]\na=x\nb=y\n[two]\nc=z");
        assertEquals(List.of("one", "b"), names(index.chainAt(2, 1)));
        assertEquals(List.of("one", "b"), names(index.chainAt(2, 3)));
        assertEquals(List.of("one"), names(index.chainAt(0, 2)));
        assertEquals(List.of("two", "c"), names(index.chainAt(4, 3)));
        assertEquals(List.of(), index("a=1\n\nb=2").chainAt(1, 0));
    }

    @Test
    void aPositionBetweenTwoPartsBelongsToTheNextOne() {
        final var outline = new Outline(List.of(Symbol.leaf("a", "", SymbolKind.OTHER, 0, 2, 0),
                Symbol.leaf("b", "", SymbolKind.OTHER, 2, 4, 2)), true);
        final var index = OutlineIndex.of(outline, OUTLINER, List.of("aabb"));
        assertEquals(List.of("b"), names(index.chainAt(0, 2)));
        assertEquals(List.of("a"), names(index.chainAt(0, 1)));
    }

    @Test
    void anErrorMakesTheIndexNotComplete() {
        final var index = index("[one]\na=1\n[broken\nb=2");
        assertFalse(index.complete());
        assertEquals(List.of("one", "a", "b"), names(index.nodes()));
    }

    @Test
    void theIndexHoldsAtMostItsLimit() {
        final var children = new ArrayList<Symbol>();
        for (var i = 0; i < OutlineIndex.MAX + 10; i++) {
            children.add(Symbol.leaf("e" + i, "", SymbolKind.ENTRY, i, i + 1, i));
        }
        final var outline = new Outline(List.of(new Symbol("all", "", SymbolKind.ARRAY, 0, children.size(), 0,
                children)), true);
        final var index = OutlineIndex.of(outline, OUTLINER, List.of("x".repeat(children.size())));
        assertEquals(OutlineIndex.MAX, index.nodes().size());
        assertEquals(OutlineIndex.MAX - 1, index.roots().getFirst().children().size());
        assertFalse(index.complete());
    }

    @Test
    void theIndexHoldsOnlySoManyLevels() {
        var symbol = new Symbol("in", "", SymbolKind.ENTRY, 0, 1, 0, List.of());
        for (var i = 0; i < 10 * OutlineIndex.MAX_DEPTH; i++) {
            symbol = new Symbol("out", "", SymbolKind.ENTRY, 0, 1, 0, List.of(symbol));
        }
        final var index = OutlineIndex.of(new Outline(List.of(symbol), true), OUTLINER, List.of("x"));
        assertEquals(OutlineIndex.MAX_DEPTH, index.nodes().size());
        assertFalse(index.complete());
    }

    @Test
    void theEmptyIndexIsNotAvailable() {
        assertFalse(OutlineIndex.EMPTY.available());
        assertTrue(OutlineIndex.PENDING.available() && OutlineIndex.PENDING.pending());
        assertFalse(OutlineIndex.EMPTY.pending() || index("no structure").pending());
        assertEquals(List.of(), OutlineIndex.EMPTY.chainAt(3, 4));
        assertTrue(index("no structure").available());
        assertEquals(List.of(), index("no structure").nodes());
    }

    @Test
    void theOutlinerMayFail() {
        assertThrows(IllegalStateException.class, () -> index("[!]"));
    }
}
