package name.ulbricht.albedo.lang.xml;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.stream.Collectors;

import name.ulbricht.albedo.spi.Outline;
import name.ulbricht.albedo.spi.Symbol;
import name.ulbricht.albedo.spi.SymbolKind;

import org.junit.jupiter.api.Test;

final class XmlOutlinerTest {

    private static final String TEXT = """
            <?xml version="1.0"?>
            <!DOCTYPE project>
            <project xmlns:m="urn:m">
              <!-- the build -->
              <build>
                <plugins>
                  <plugin id="first"/>
                  <plugin name="second">text</plugin>
                  <m:other key="k" name="n"/>
                </plugins>
              </build>
            </project>
            """;

    private final XmlOutliner outliner = new XmlOutliner();

    // the names of the parts, those of the parts in them in brackets
    private static String tree(final List<Symbol> symbols) {
        return symbols.stream().map(symbol -> symbol.name() + (symbol.children().isEmpty() ? ""
                : "(" + tree(symbol.children()) + ")")).collect(Collectors.joining(" "));
    }

    @Test
    void everyElementIsAPartWithItsNameAndAnAttributeThatNamesIt() {
        final var outline = this.outliner.outline(TEXT);
        assertTrue(outline.complete());
        assertEquals("project(build(plugins(plugin plugin m:other)))", tree(outline.roots()));
        final var plugins = outline.roots().getFirst().children().getFirst().children().getFirst();
        assertEquals(List.of("first", "second", "n"), plugins.children().stream().map(Symbol::detail).toList(),
                "id, then name, then key");
        final var project = outline.roots().getFirst();
        assertEquals(List.of(SymbolKind.ELEMENT, TEXT.indexOf("<project"), TEXT.indexOf("<project") + 1,
                TEXT.indexOf("</project>") + "</project>".length()),
                List.of(project.kind(), project.start(), project.offset(), project.end()));
    }

    @Test
    void aLongDetailIsShortened() {
        final var detail = this.outliner.outline("<a id=\"" + "x".repeat(100_000) + "\"/>").roots().getFirst().detail();
        assertEquals("x".repeat(XmlOutliner.MAX_DETAIL - 1) + "\u2026", detail);
    }

    @Test
    void thePathCountsOnlyElementsOfTheSameName() {
        final var project = this.outliner.outline(TEXT).roots().getFirst();
        final var build = project.children().getFirst();
        final var plugins = build.children().getFirst();
        assertEquals("/project/build/plugins/plugin[2]",
                this.outliner.path(List.of(project, build, plugins, plugins.children().get(1))));
        assertEquals("/project/build/plugins/m:other",
                this.outliner.path(List.of(project, build, plugins, plugins.children().getLast())));
    }

    @Test
    void anEndTagClosesTheElementsInItThatAreNotClosed() {
        final var outline = this.outliner.outline("<a><b><c></b><d/></a>");
        assertFalse(outline.complete());
        assertEquals("a(b(c) d)", tree(outline.roots()));
    }

    @Test
    void anEndTagWithoutItsElementIsLeftOutAndOpenElementsEndWithTheText() {
        final var text = "<a></x><b>";
        final var outline = this.outliner.outline(text);
        assertFalse(outline.complete());
        assertEquals("a(b)", tree(outline.roots()));
        assertEquals(text.length(), outline.roots().getFirst().end());
    }

    @Test
    void aTagCutOffAtTheEndMakesTheOutlineIncomplete() {
        assertFalse(this.outliner.outline("<a></a><b x=\"1\"").complete());
        assertFalse(this.outliner.outline("<a></a><!-- <b/>").complete(), "the element is in the comment");
        assertFalse(this.outliner.outline("<a><![CDATA[ <b/>").complete());
        assertFalse(this.outliner.outline("<a></a><?pi <b/>").complete());
        assertFalse(this.outliner.outline("<a></a><b x=\"1/>").complete(), "the > is in the value");
        assertFalse(this.outliner.outline("<!DOCTYPE a [<!-- ]>").complete(), "the comment has no end");
        assertTrue(this.outliner.outline("<a><!-- c --><![CDATA[d]]><?e?></a>").complete());
    }

    @Test
    void aTextWithoutElementsHasNoParts() {
        assertEquals(new Outline(List.of(), true), this.outliner.outline(""));
        assertEquals(new Outline(List.of(), true), this.outliner.outline("<!-- only a comment -->"));
    }

    @Test
    void manyElementsInAllAreLeftOut() {
        final var text = "<a>" + ("<b>" + "<c/>".repeat(500) + "</b>").repeat(Outline.MAX_SYMBOLS / 500 + 1) + "</a>";
        final var outline = this.outliner.outline(text);
        assertFalse(outline.complete());
        assertEquals(Outline.MAX_SYMBOLS, count(outline.roots()));
    }

    private static int count(final List<Symbol> symbols) {
        return symbols.stream().mapToInt(symbol -> 1 + count(symbol.children())).sum();
    }

    @Test
    void manyElementsAreLeftOut() {
        final var text = "<a>" + "<b/>".repeat(XmlOutliner.MAX_CHILDREN + 3) + "<c></c></a>";
        final var outline = this.outliner.outline(text);
        assertFalse(outline.complete());
        assertEquals(XmlOutliner.MAX_CHILDREN, outline.roots().getFirst().children().size());
    }
}
