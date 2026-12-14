package name.ulbricht.albedo.lang.html;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

import name.ulbricht.albedo.spi.Outline;
import name.ulbricht.albedo.spi.Outliner;
import name.ulbricht.albedo.spi.Symbol;
import name.ulbricht.albedo.spi.SymbolKind;

/// Finds the elements of an HTML text, as a browser nests them.
///
/// Every element is a part, named as its start tag names it. The detail of a heading is its text; that of any other
/// element its `id` and its classes, written as in CSS, such as `#main.wide`. An element reaches from its start tag
/// to its end, and the caret goes to its name. Text, comments and the document type are no parts.
///
/// The outline is not complete if the structure has a mistake, if a tag or a comment is cut off by the end of the
/// text, or if an element has more than [#MAX_CHILDREN] elements in it or the text more than
/// [Outline#MAX_SYMBOLS] in all; the others are left out.
final class HtmlOutliner implements Outliner {

    /// How many elements in one element are shown at most.
    static final int MAX_CHILDREN = 1000;

    /// How many characters of the text of a heading are shown at most.
    static final int MAX_DETAIL = 80;

    private static final Set<String> HEADINGS = Set.of("h1", "h2", "h3", "h4", "h5", "h6");

    // white space as HTML knows it
    private static final String SPACES = "[ \\t\\n\\f\\r]+";

    @Override
    public Outline outline(final String text) {
        final var tree = Tree.of(text);
        final var count = new int[1];
        final var full = new boolean[] {true};
        final var roots = symbols(text, tree.roots(), count, full);
        final var complete = full[0] && tree.problems().stream()
                .noneMatch(problem -> problem.mistake() != Tree.Mistake.SELF_CLOSING)
                && tree.items().stream().allMatch(Markup.Item::ended);
        return new Outline(roots, complete);
    }

    // the parts of the elements among some nodes; counts the parts and says if some are left out
    private static List<Symbol> symbols(final String text, final List<Tree.Node> nodes, final int[] count,
            final boolean[] full) {
        final var symbols = new ArrayList<Symbol>();
        for (final var node : nodes) {
            if (!(node instanceof final Tree.Element element)) {
                continue;
            }
            if (symbols.size() >= MAX_CHILDREN || count[0] >= Outline.MAX_SYMBOLS) {
                full[0] = false;
                break;
            }
            count[0]++;
            final var start = element.startTag();
            final var children = symbols(text, element.children(), count, full);
            symbols.add(new Symbol(start.name(), detail(text, element), SymbolKind.ELEMENT, element.start(),
                    element.end(), start.nameStart(), children));
        }
        return symbols;
    }

    private static String detail(final String text, final Tree.Element element) {
        if (HEADINGS.contains(element.name())) {
            final var words = new StringBuilder();
            collect(text, element.children(), words);
            final var heading = words.toString().strip().replaceAll(SPACES, " ");
            return heading.length() > MAX_DETAIL ? heading.substring(0, MAX_DETAIL - 1) + "…" : heading;
        }
        final var detail = new StringBuilder();
        var id = false;
        for (final var attribute : element.startTag().attributes()) {
            final var name = Elements.key(attribute.name());
            final var value = attribute.value(text).strip();
            if (name.equals("id") && !value.isEmpty() && !id) {
                detail.insert(0, "#" + escape(value));
                id = true;
            } else if (name.equals("class")) {
                for (final var word : value.split(SPACES)) {
                    if (!word.isEmpty()) {
                        detail.append('.').append(escape(word));
                    }
                }
            }
        }
        return detail.toString();
    }

    // a name as CSS writes it in a selector, with `\` before the characters that would start an id or a class
    private static String escape(final String name) {
        return name.replaceAll("([\\\\.#])", "\\\\$1");
    }

    // the text in some nodes, also inside elements
    private static void collect(final String text, final List<Tree.Node> nodes, final StringBuilder words) {
        for (final var node : nodes) {
            switch (node) {
                case Tree.Element element -> collect(text, element.children(), words);
                case Tree.Leaf leaf when leaf.item().kind() == Markup.Kind.TEXT -> {
                    words.append(text, leaf.start(), leaf.end());
                }
                default -> {
                    // comments and the rest have no words for the heading
                }
            }
        }
    }

    /// Writes the path as CSS selects it, such as `html > body > div#main > p`; the detail of a heading is its text,
    /// not an `id`.
    @Override
    public String path(final List<Symbol> chain) {
        return chain.stream().map(symbol -> symbol.name() + id(symbol)).collect(Collectors.joining(" > "));
    }

    // the id of an element as its detail writes it, up to the first class: the first `.` without a `\` before it
    private static String id(final Symbol symbol) {
        final var detail = symbol.detail();
        if (HEADINGS.contains(Elements.key(symbol.name())) || !detail.startsWith("#")) {
            return "";
        }
        var end = 1;
        while (end < detail.length() && detail.charAt(end) != '.') {
            end += detail.charAt(end) == '\\' ? 2 : 1;
        }
        return detail.substring(0, Math.min(end, detail.length()));
    }
}
