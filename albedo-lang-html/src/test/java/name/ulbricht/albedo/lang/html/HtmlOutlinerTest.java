package name.ulbricht.albedo.lang.html;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.stream.Collectors;

import name.ulbricht.albedo.spi.Outline;
import name.ulbricht.albedo.spi.Symbol;
import name.ulbricht.albedo.spi.SymbolKind;

import org.junit.jupiter.api.Test;

final class HtmlOutlinerTest {

    private static final String PAGE = """
            <!DOCTYPE html>
            <html>
            <body>
            <!-- the title -->
            <h1>Hello
              <em>world</em></h1>
            <div id=main class="a  b"><ul><li>x<li>y</ul></div>
            <svg><circle r="1"/></svg>
            </body>
            </html>
            """;

    private final HtmlOutliner outliner = new HtmlOutliner();

    @Test
    void theElementsAsTheyAreNested() {
        final var outline = this.outliner.outline(PAGE);
        assertTrue(outline.complete());
        assertEquals("html(body(h1 [Hello world](em) div [#main.a.b](ul(li li)) svg(circle)))",
                describe(outline.roots()));
        final var html = outline.roots().getFirst();
        assertEquals(PAGE.indexOf("<html>"), html.start());
        assertEquals(PAGE.indexOf("</html>") + 7, html.end());
        assertEquals(html.start() + 1, html.offset());
        assertEquals(SymbolKind.ELEMENT, html.kind());
        final var list = html.children().getFirst().children().get(1).children().getFirst();
        assertEquals(PAGE.indexOf("<li>y"), list.children().getFirst().end());
    }

    @Test
    void theOutlineOfAMistakeIsNotComplete() {
        final var outline = this.outliner.outline("<div><p>x</span></div>");
        assertFalse(outline.complete());
        assertEquals("div(p)", describe(outline.roots()));
        assertFalse(this.outliner.outline("<div><p x=\"").complete());
        assertTrue(this.outliner.outline("<ul><li>a<li>b</ul><p>c").complete(), "end tags that may be left out");
    }

    @Test
    void manyElementsAreCut() {
        final var text = "<div>" + "<b></b>".repeat(HtmlOutliner.MAX_CHILDREN + 1) + "</div>";
        final var outline = this.outliner.outline(text);
        assertFalse(outline.complete());
        assertEquals(HtmlOutliner.MAX_CHILDREN, outline.roots().getFirst().children().size());
    }

    @Test
    void elementsNestedTooDeeplyAreLeftOut() {
        final var within = this.outliner.outline("<b>".repeat(Tree.MAX_DEPTH) + "</b>".repeat(Tree.MAX_DEPTH));
        assertTrue(within.complete());
        final var outline = this.outliner.outline("<b>".repeat(10_000) + "</b>".repeat(10_000));
        assertFalse(outline.complete());
        var depth = 0;
        for (var symbols = outline.roots(); !symbols.isEmpty(); symbols = symbols.getFirst().children()) {
            depth++;
        }
        assertEquals(Tree.MAX_DEPTH, depth);
        final var heading = this.outliner.outline("<h1>a" + "<b>".repeat(10_000) + "x" + "</b>".repeat(10_000)
                + "</h1>");
        assertEquals("a", heading.roots().getFirst().detail());
    }

    @Test
    void aLongDetailIsShortened() {
        final var classes = this.outliner.outline("<p id=a class=" + "x".repeat(100_000) + ">").roots().getFirst();
        assertEquals("#a." + "x".repeat(HtmlOutliner.MAX_DETAIL - 4) + "\u2026", classes.detail());
        assertEquals("p#a", this.outliner.path(List.of(classes)));
        final var id = this.outliner.outline("<p id=" + "x".repeat(100_000) + ">").roots().getFirst();
        assertEquals(HtmlOutliner.MAX_DETAIL, id.detail().length());
        assertEquals("p", this.outliner.path(List.of(id)), "a part of an id selects nothing");
    }

    @Test
    void thePathIsWrittenAsInCss() {
        final var body = Symbol.leaf("body", "", SymbolKind.ELEMENT, 0, 1, 0);
        final var main = Symbol.leaf("div", "#main.a", SymbolKind.ELEMENT, 0, 1, 0);
        final var list = Symbol.leaf("ul", ".menu", SymbolKind.ELEMENT, 0, 1, 0);
        assertEquals("body > div#main > ul", this.outliner.path(List.of(body, main, list)));
        final var heading = Symbol.leaf("h2", "#1 Results", SymbolKind.ELEMENT, 0, 1, 0);
        assertEquals("body > h2", this.outliner.path(List.of(body, heading)));
        final var dotted = this.outliner.outline("<div id=\"v1.2\" class=\"a#b c\"></div>").roots().getFirst();
        assertEquals("#v1\\.2.a\\#b.c", dotted.detail());
        assertEquals("div#v1\\.2", this.outliner.path(List.of(dotted)));
        assertEquals(Outline.EMPTY.roots(), this.outliner.outline("just text").roots());
    }

    private static String describe(final List<Symbol> symbols) {
        return symbols.stream().map(symbol -> symbol.name() + (symbol.detail().isEmpty() ? "" : " [" + symbol.detail()
                + "]") + (symbol.children().isEmpty() ? "" : "(" + describe(symbol.children()) + ")"))
                .collect(Collectors.joining(" "));
    }
}
