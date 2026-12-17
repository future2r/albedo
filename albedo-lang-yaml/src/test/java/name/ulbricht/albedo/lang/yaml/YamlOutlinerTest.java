package name.ulbricht.albedo.lang.yaml;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Locale;

import name.ulbricht.albedo.spi.Symbol;
import name.ulbricht.albedo.spi.SymbolKind;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

final class YamlOutlinerTest {

    private final YamlOutliner outliner = new YamlOutliner();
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
    void keysAndItems() {
        final var text = "name: Build\njobs:\n  build:\n    steps:\n      - uses: x\n      - run: |\n          y\n"
                + "list: [1, 'two']\n";
        final var outline = this.outliner.outline(text);
        assertTrue(outline.complete());
        assertEquals(List.of("name", "jobs", "list"), names(outline.roots()));
        final var name = outline.roots().getFirst();
        assertEquals(List.of("Build", SymbolKind.PROPERTY, 0, 11, 0),
                List.of(name.detail(), name.kind(), name.start(), name.end(), name.offset()));
        final var jobs = outline.roots().get(1);
        assertEquals(SymbolKind.OBJECT, jobs.kind());
        final var steps = jobs.children().getFirst().children().getFirst();
        assertEquals(List.of("steps", SymbolKind.ARRAY), List.of(steps.name(), steps.kind()));
        assertEquals(List.of("[0]", "[1]"), names(steps.children()));
        final var second = steps.children().get(1);
        assertEquals(text.indexOf("- run"), second.start());
        assertEquals(text.indexOf("run"), second.offset());
        assertEquals(List.of("run"), names(second.children()));
        assertEquals("y", second.children().getFirst().detail());
        assertEquals(List.of("C: emp", "a"), this.outliner.outline("p: \"C:\\temp\"\nq: |\n  a\n  b\n").roots()
                .stream().map(Symbol::detail).toList(), "a preview on one line");
        final var list = outline.roots().get(2);
        assertEquals(List.of("1", "two"), list.children().stream().map(Symbol::detail).toList());
    }

    @Test
    void anchorsAndAliasesInTheDetail() {
        final var outline = this.outliner.outline("base: &b\n  x: 1\nuse: *b\nval: &v 3");
        assertEquals(List.of("&b", "*b", "&v 3"), outline.roots().stream().map(Symbol::detail).toList());
    }

    @Test
    void aTagInAngleBracketsIsNoPartOfTheValue() {
        final var outline = this.outliner
                .outline("t: !<tag:yaml.org,2002:str> 12\nm: !<tag:yaml.org,2002:map>\n  a: 1\n");
        assertTrue(outline.complete());
        assertEquals(List.of("t", "m"), names(outline.roots()));
        assertEquals("12", outline.roots().getFirst().detail());
        assertEquals(List.of("a"), names(outline.roots().get(1).children()));
    }

    @Test
    void severalDocuments() {
        final var outline = this.outliner.outline("a: 1\n---\n- x\n");
        assertEquals(List.of("Document 1", "Document 2"), names(outline.roots()));
        assertEquals(List.of("a"), names(outline.roots().getFirst().children()));
        assertEquals(List.of("[0]"), names(outline.roots().get(1).children()));
    }

    @Test
    void anErrorMakesItIncomplete() {
        final var outline = this.outliner.outline("a: 1\n  b: 2\nc: 3");
        assertFalse(outline.complete());
        assertEquals(List.of("a", "c"), names(outline.roots()));
    }

    @Test
    void whatIsNestedTooDeeplyIsLeftOut() {
        for (final var open : List.of("[", "- ", "{a: ", "? ")) {
            assertFalse(this.outliner.outline(open.repeat(10_000)).complete(), open);
        }
        assertTrue(this.outliner.outline("- ".repeat(Parser.MAX_DEPTH - 1) + "a").complete());
    }

    @Test
    void pathsAsYqWritesThem() {
        final var outline = this.outliner.outline("jobs:\n  my job:\n    steps:\n      - run: x\n---\nb: 1");
        final var jobs = outline.roots().getFirst().children().getFirst();
        final var job = jobs.children().getFirst();
        final var steps = job.children().getFirst();
        final var item = steps.children().getFirst();
        assertEquals(".jobs.\"my job\".steps[0].run", this.outliner.path(List.of(outline.roots().getFirst(), jobs,
                job, steps, item, item.children().getFirst())));

        final var keys = this.outliner.outline("a:\n  '[0]': x\n  runs-on: y\n").roots().getFirst();
        assertEquals(".a.\"[0]\"", this.outliner.path(List.of(keys, keys.children().getFirst())), "a key, no index");
        assertEquals(".a.\"runs-on\"", this.outliner.path(List.of(keys, keys.children().get(1))));
        final var list = this.outliner.outline("- x\n").roots().getFirst();
        assertEquals("[0]", this.outliner.path(List.of(list)));
    }

    private static List<String> names(final List<Symbol> symbols) {
        return symbols.stream().map(Symbol::name).toList();
    }
}
