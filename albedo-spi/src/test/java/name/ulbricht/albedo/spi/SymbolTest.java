package name.ulbricht.albedo.spi;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;

final class SymbolTest {

    @Test
    void theOffsetLiesInThePart() {
        assertThrows(IllegalArgumentException.class, () -> Symbol.leaf("a", "", SymbolKind.OTHER, 2, 5, 1));
        assertThrows(IllegalArgumentException.class, () -> Symbol.leaf("a", "", SymbolKind.OTHER, 2, 5, 6));
        assertThrows(IllegalArgumentException.class, () -> Symbol.leaf("a", "", SymbolKind.OTHER, -1, 5, 0));
        assertEquals(5, Symbol.leaf("a", "", SymbolKind.OTHER, 2, 5, 5).offset());
    }

    @Test
    void childrenLieInThePartInTheirOrder() {
        final var first = Symbol.leaf("b", "", SymbolKind.OTHER, 2, 4, 2);
        final var second = Symbol.leaf("c", "", SymbolKind.OTHER, 5, 8, 5);
        assertEquals(2, new Symbol("a", "", SymbolKind.OBJECT, 0, 10, 0, List.of(first, second)).children().size());
        assertThrows(IllegalArgumentException.class,
                () -> new Symbol("a", "", SymbolKind.OBJECT, 0, 10, 0, List.of(second, first)));
        assertThrows(IllegalArgumentException.class,
                () -> new Symbol("a", "", SymbolKind.OBJECT, 3, 10, 3, List.of(first)));
        assertThrows(IllegalArgumentException.class,
                () -> new Symbol("a", "", SymbolKind.OBJECT, 0, 7, 0, List.of(second)));
    }

    @Test
    void theChildrenAreCopied() {
        final var children = new ArrayList<Symbol>();
        children.add(Symbol.leaf("b", "", SymbolKind.OTHER, 2, 4, 2));
        final var symbol = new Symbol("a", "", SymbolKind.OBJECT, 0, 10, 0, children);
        children.clear();
        assertEquals(1, symbol.children().size());
    }

    @Test
    void thePathJoinsTheNamesByDefault() {
        final Outliner outliner = _ -> Outline.EMPTY;
        final var a = Symbol.leaf("a", "", SymbolKind.OTHER, 0, 1, 0);
        final var b = Symbol.leaf("b", "", SymbolKind.OTHER, 0, 1, 0);
        assertEquals("a › b", outliner.path(List.of(a, b)));
    }
}
