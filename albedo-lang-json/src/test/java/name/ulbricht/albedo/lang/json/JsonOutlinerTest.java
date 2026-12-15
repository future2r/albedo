package name.ulbricht.albedo.lang.json;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

import name.ulbricht.albedo.spi.FormatException;
import name.ulbricht.albedo.spi.Outline;
import name.ulbricht.albedo.spi.Symbol;
import name.ulbricht.albedo.spi.SymbolKind;

import org.junit.jupiter.api.Test;

final class JsonOutlinerTest {

    private static final String TEXT = """
            {
              "servers": [
                {"name": "one", "ports": [80, 443]},
                {"two words": true, "it's": null}
              ],
              "empty": {}
            }
            """;

    private final JsonOutliner outliner = new JsonOutliner();

    // the names of the parts, those of the parts in them in brackets
    private static String tree(final List<Symbol> symbols) {
        return symbols.stream().map(symbol -> symbol.name() + (symbol.children().isEmpty() ? ""
                : "(" + tree(symbol.children()) + ")")).collect(Collectors.joining(" "));
    }

    @Test
    void theMembersAndElementsOfTheOutermostObjectAreTheParts() {
        final var outline = this.outliner.outline(TEXT);
        assertTrue(outline.complete());
        assertEquals("servers([0](name ports([0] [1])) [1](two words it's)) empty", tree(outline.roots()));
        final var servers = outline.roots().getFirst();
        assertEquals(SymbolKind.ARRAY, servers.kind());
        assertEquals(TEXT.indexOf("\"servers\""), servers.start());
        assertEquals(servers.start() + 1, servers.offset(), "the caret goes into the name");
        assertEquals(TEXT.indexOf(']', TEXT.indexOf("null")) + 1, servers.end());
        final var name = servers.children().getFirst().children().getFirst();
        assertEquals(List.of(SymbolKind.PROPERTY, "\"one\""), List.of(name.kind(), name.detail()));
        assertEquals(SymbolKind.OBJECT, outline.roots().getLast().kind());
    }

    @Test
    void anOutermostArrayHasItsElementsAsParts() {
        final var text = "[1, {\"a\": [true]}]";
        final var outline = this.outliner.outline(text);
        assertEquals("[0] [1](a([0]))", tree(outline.roots()));
        final var chain = List.of(outline.roots().getLast(), outline.roots().getLast().children().getFirst());
        assertEquals("$[1].a", this.outliner.path(chain));
    }

    @Test
    void thePathOfEveryPartIsThePathAtItsPlace() throws FormatException {
        for (final var text : List.of(TEXT, "[1, {\"a\": [true, {\"[0]\": 2}]}]")) {
            final var outline = this.outliner.outline(text);
            for (final var chain : chains(outline.roots(), List.of())) {
                final var symbol = chain.getLast();
                assertEquals(JsonPath.at(text, false, symbol.offset()), this.outliner.path(chain), symbol.name());
            }
        }
    }

    private static List<List<Symbol>> chains(final List<Symbol> symbols, final List<Symbol> outer) {
        final var chains = new ArrayList<List<Symbol>>();
        for (final var symbol : symbols) {
            final var chain = new ArrayList<>(outer);
            chain.add(symbol);
            chains.add(chain);
            chains.addAll(chains(symbol.children(), chain));
        }
        return chains;
    }

    @Test
    void anErrorKeepsWhatComesBeforeIt() {
        final var outline = this.outliner.outline("{\"a\": 1, \"b\": [1, 2, \"c\": {\"d\": ");
        assertFalse(outline.complete());
        assertEquals("a b([0] [1] [2])", tree(outline.roots()), "the name in the array is its third element");
        final var broken = this.outliner.outline("{\"x\": {\"a\": [1, 2}, \"b\": 3}");
        assertFalse(broken.complete());
        assertEquals("x(a([0] [1])) b", tree(broken.roots()), "a bracket that is not closed ends before the brace");
    }

    @Test
    void commentsAreSkippedAndAnErrorThatLosesNoPartKeepsTheOutlineComplete() {
        final var text = "{\n  // the port\n  \"port\": 80 /* default */,\n  \"list\": [1, 2,],\n}";
        final var outline = this.outliner.outline(text);
        assertEquals("port list([0] [1])", tree(outline.roots()));
        assertTrue(outline.complete());
    }

    @Test
    void whatMayHideAPartMakesTheOutlineIncomplete() {
        for (final var text : List.of("{\"a\": 1 \"b\": 2}", "{1}", "[True]", "{\"a\": \"open", "{\"a\": 1} {}",
                "{\"a\": 1]")) {
            assertFalse(this.outliner.outline(text).complete(), text);
        }
        assertFalse(this.outliner.outline("{\"a\": \"x\\\"\n}").complete(), "an escaped quote closes no string");
        assertTrue(this.outliner.outline("{\"a\": \"x\\\\\"\n}").complete(), "an escaped backslash before the quote");
        assertTrue(this.outliner.outline("{\"a\": \"\"}").complete());
    }

    @Test
    void manyPartsInAllAreLeftOut() {
        final var row = IntStream.range(0, 500).mapToObj(Integer::toString).collect(Collectors.joining(",", "[", "]"));
        final var text = IntStream.range(0, Outline.MAX_SYMBOLS / 500 + 1).mapToObj(_ -> row)
                .collect(Collectors.joining(",", "[", "]"));
        final var outline = this.outliner.outline(text);
        assertFalse(outline.complete());
        assertEquals(Outline.MAX_SYMBOLS, count(outline.roots()));
    }

    private static int count(final List<Symbol> symbols) {
        return symbols.stream().mapToInt(symbol -> 1 + count(symbol.children())).sum();
    }

    @Test
    void aTextWithoutObjectsHasNoParts() {
        assertEquals(new Outline(List.of(), true), this.outliner.outline(""));
        assertEquals(new Outline(List.of(), true), this.outliner.outline("\"just a string\""));
        assertEquals(new Outline(List.of(), true), this.outliner.outline("{}"));
    }

    @Test
    void longValuesAreShortenedAndManyElementsLeftOut() {
        final var text = IntStream.range(0, JsonOutliner.MAX_CHILDREN + 5).mapToObj(Integer::toString)
                .collect(Collectors.joining(",", "{\"long\": \"" + "x".repeat(60) + "\", \"many\": [", "]}"));
        final var outline = this.outliner.outline(text);
        assertFalse(outline.complete());
        assertEquals(40, outline.roots().getFirst().detail().length());
        assertTrue(outline.roots().getFirst().detail().endsWith("…"));
        assertEquals(JsonOutliner.MAX_CHILDREN, outline.roots().getLast().children().size());
    }

    @Test
    void namesThatAreNoIdentifiersStandInBrackets() {
        final var outline = this.outliner.outline("{\"two words\": {\"[0]\": 1}}");
        final var outer = outline.roots().getFirst();
        assertEquals("$['two words']['[0]']", this.outliner.path(List.of(outer, outer.children().getFirst())));
        final var root = this.outliner.outline("{\"[3]\": [5]}").roots().getFirst();
        assertEquals("$['[3]']", this.outliner.path(List.of(root)), "a name like an index is still a name");
        assertEquals("$['[3]'][0]", this.outliner.path(List.of(root, root.children().getFirst())));
    }
}
