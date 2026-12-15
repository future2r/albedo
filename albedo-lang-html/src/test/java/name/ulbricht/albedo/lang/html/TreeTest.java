package name.ulbricht.albedo.lang.html;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.stream.Collectors;

import org.junit.jupiter.api.Test;

final class TreeTest {

    @Test
    void elementsThatMayLeaveOutTheirEndTagEndWithTheNextOne() {
        assertTree("ul(li li) p div", "<ul><li>a<li>b</ul><p>x<div>y</div>");
        assertTree("table(tr(td td) tr(td))", "<table><tr><td>1<td>2<tr><td>3</table>");
        assertTree("dl(dt dd dt dd)", "<dl><dt>a<dd>b<dt>c<dd>d</dl>");
        assertTree("select(option option)", "<select><option>a<option>b</select>");
        assertTree("html(head(title) body(p))", "<html><head><title>x</title><body><p>y</body></html>");
    }

    @Test
    void anElementThatNeedsItsEndTagIsNotEnded() {
        final var tree = Tree.of("<li><b>x<li>y");
        assertEquals("li(b(li))", structure(tree.roots()));
        assertEquals(List.of(Tree.Mistake.UNCLOSED), mistakes(tree));
    }

    @Test
    void voidAndForeignElements() {
        assertTree("p(br img)", "<p>a<br>b<img src=x></p>");
        final var svg = Tree.of("<svg><circle r=\"1\"/><g><path/></g></svg>");
        assertEquals("svg(circle g(path))", structure(svg.roots()));
        assertEquals(List.of(), svg.problems());
        assertTrue(((Tree.Element) svg.roots().getFirst()).foreign());
    }

    @Test
    void htmlInForeignContentFollowsTheRulesOfHtml() {
        assertTree("svg(foreignobject(div(br) p p) circle)",
                "<svg><foreignObject><div>a<br>b</div><p>x<p>y</foreignObject><circle r=\"1\"/></svg>");
        assertTree("math(mtext(br) mi)", "<math><mtext>a<br>b</mtext><mi/></math>");
        assertTree("svg(foreignobject(svg(path) br))",
                "<svg><foreignObject><svg><path/></svg><br></foreignObject></svg>");
        assertEquals(List.of(Tree.Mistake.SELF_CLOSING),
                mistakes(Tree.of("<svg><foreignObject><div/></foreignObject></svg>")));
        assertTree("svg(foreignobject) p", "<svg><foreignObject/></svg><p>x");
    }

    @Test
    void mistakesInTheStructure() {
        assertEquals(List.of(Tree.Mistake.UNCLOSED_BEFORE, Tree.Mistake.STRAY_END),
                mistakes(Tree.of("<b><i>x</b></i>")));
        assertEquals(List.of(Tree.Mistake.VOID_END), mistakes(Tree.of("<p>a<br></br>")));
        assertEquals(List.of(Tree.Mistake.SELF_CLOSING), mistakes(Tree.of("<div/>x")));
        final var open = Tree.of("<div><span>x");
        assertEquals(List.of(Tree.Mistake.UNCLOSED, Tree.Mistake.UNCLOSED), mistakes(open));
        assertEquals(List.of("span", "div"), open.problems().getFirst().elements().stream()
                .map(Tree.Element::name).toList());
        assertEquals(List.of("div", "span"), open.open().stream().map(Tree.Element::name).toList());
    }

    @Test
    void anElementReachesToItsEnd() {
        final var text = "<ul><li>a\n<li>b</ul>";
        final var list = (Tree.Element) Tree.of(text).roots().getFirst();
        assertEquals(text.length(), list.end());
        final var first = (Tree.Element) list.children().getFirst();
        assertEquals(text.indexOf("<li>b"), first.end());
        assertTrue(first.endTag().isEmpty());
        assertEquals(text.indexOf("</ul>"), list.endTag().orElseThrow().start());
    }

    @Test
    void scriptsHoldNoElements() {
        assertTree("script p", "<script>if (a<b) document.write('<p>')</script><p>x");
        assertTree("title", "<title>a <b> c</title>");
        final var closing = Tree.of("<script src=\"x.js\"/><p>a</p></script><p>x");
        assertEquals("script p", structure(closing.roots()), "/> does not end a script, so its content goes on");
        assertEquals(List.of(Tree.Mistake.SELF_CLOSING), mistakes(closing));
        assertTree("svg(script circle)", "<svg><script href=\"x.js\"/><circle/></svg>");
        final var inside = Tree.of("<svg><foreignObject><script/><p></script></foreignObject></svg>");
        assertEquals("svg(foreignobject(script))", structure(inside.roots()));
    }

    private static void assertTree(final String expected, final String text) {
        final var tree = Tree.of(text);
        assertEquals(expected, structure(tree.roots()), text);
        assertEquals(List.of(), tree.problems(), text);
    }

    private static List<Tree.Mistake> mistakes(final Tree tree) {
        return tree.problems().stream().map(Tree.Problem::mistake).toList();
    }

    private static String structure(final List<Tree.Node> nodes) {
        return nodes.stream().filter(Tree.Element.class::isInstance).map(Tree.Element.class::cast)
                .map(element -> element.name() + (element.children().stream().anyMatch(Tree.Element.class::isInstance)
                        ? "(" + structure(element.children()) + ")" : ""))
                .collect(Collectors.joining(" "));
    }
}
