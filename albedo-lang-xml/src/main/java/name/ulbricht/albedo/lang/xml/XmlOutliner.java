package name.ulbricht.albedo.lang.xml;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Set;

import name.ulbricht.albedo.spi.Outline;
import name.ulbricht.albedo.spi.Outliner;
import name.ulbricht.albedo.spi.Symbol;
import name.ulbricht.albedo.spi.SymbolKind;

/// Finds the elements of an XML text.
///
/// Every element is a part, named as its tag names it, with its prefix; the value of its attribute `id`, `name` or
/// `key` is its detail. It reaches from its start tag to its end tag, and the caret goes to its name. Comments,
/// processing instructions and the document type are no parts.
///
/// An error does not stop the search: an end tag closes the element of its name and every element in it that is not
/// closed, an end tag without such an element is left out, and an element that is not closed ends with the text. The
/// outline is then not complete, nor is it if a tag, comment, CDATA section or processing instruction is cut off by
/// the end of the text, or if an element has more than [#MAX_CHILDREN] elements in it or the text more than
/// [Outline#MAX_SYMBOLS] in all; the others are left out.
final class XmlOutliner implements Outliner {

    /// How many elements in one element are shown at most.
    static final int MAX_CHILDREN = 1000;

    private static final List<String> DETAILS = List.of("id", "name", "key");
    private static final Set<Markup.Kind> TAGS = Set.of(Markup.Kind.START, Markup.Kind.EMPTY, Markup.Kind.END);

    /// An element whose end tag has not come yet, or the text around the outermost element.
    private static final class Open {

        private final String name;
        private final String detail;
        private final int start;
        // false for the text around the outermost element and for the elements that are left out
        private final boolean shown;
        private final List<Symbol> children = new ArrayList<>();

        Open(final String name, final String detail, final int start, final boolean shown) {
            this.name = name;
            this.detail = detail;
            this.start = start;
            this.shown = shown;
        }
    }

    @Override
    public Outline outline(final String text) {
        final Deque<Open> open = new ArrayDeque<>();
        final var top = new Open("", "", 0, false);
        open.addLast(top);
        final var items = Markup.items(text);
        // a tag, comment or section that is cut off at the end of the text hides what follows
        var complete = items.stream().allMatch(item -> ended(text, item));
        // how many elements are shown
        var count = 0;
        for (final var item : items) {
            if (!TAGS.contains(item.kind())) {
                continue;
            }
            final var nameStart = item.start() + (item.kind() == Markup.Kind.END ? 2 : 1);
            final var name = text.substring(nameStart, Names.end(text, nameStart));
            final var outer = open.peekLast();
            switch (item.kind()) {
                case START -> {
                    final var room = room(outer, count);
                    final var shown = (outer.shown || outer == top) && room;
                    open.addLast(new Open(name, detail(text, item), item.start(), shown));
                    count += shown ? 1 : 0;
                    complete &= room;
                }
                case EMPTY -> {
                    final var room = room(outer, count);
                    if (room && (outer.shown || outer == top)) {
                        count++;
                        outer.children.add(Symbol.leaf(name, detail(text, item), SymbolKind.ELEMENT, item.start(),
                                item.end(), nameStart));
                    }
                    complete &= room;
                }
                default -> {
                    if (open.stream().skip(1).anyMatch(element -> element.name.equals(name))) {
                        while (!open.peekLast().name.equals(name)) {
                            close(open, item.start());
                            complete = false;
                        }
                        close(open, item.end());
                    } else {
                        complete = false;
                    }
                }
            }
        }
        while (open.size() > 1) {
            close(open, text.length());
            complete = false;
        }
        return new Outline(top.children, complete);
    }

    // whether the element shows another element in it, with so many shown in all
    private static boolean room(final Open element, final int count) {
        return element.children.size() < MAX_CHILDREN && count < Outline.MAX_SYMBOLS;
    }

    // whether an item has its end: a tag its `>`, a comment, a section or an instruction its closing characters
    private static boolean ended(final String text, final Markup.Item item) {
        final var opening = switch (item.kind()) {
            case COMMENT -> 4;
            case CDATA -> 9;
            case INSTRUCTION -> 2;
            default -> 1;
        };
        final var closing = switch (item.kind()) {
            case COMMENT -> "-->";
            case CDATA -> "]]>";
            case INSTRUCTION -> "?>";
            case TEXT -> "";
            default -> ">";
        };
        return item.kind() == Markup.Kind.TEXT || item.end() - item.start() >= opening + closing.length()
                && text.startsWith(closing, item.end() - closing.length());
    }

    // ends the innermost open element and adds it to the one around if it is shown
    private static void close(final Deque<Open> open, final int end) {
        final var element = open.removeLast();
        if (element.shown) {
            open.peekLast().children.add(new Symbol(element.name, element.detail, SymbolKind.ELEMENT, element.start,
                    end, element.start + 1, element.children));
        }
    }

    // the value of the first of the attributes that name an element
    private static String detail(final String text, final Markup.Item tag) {
        final var attributes = Markup.attributes(text, tag);
        return DETAILS.stream().flatMap(name -> attributes.stream().filter(attribute -> attribute.name().equals(name)))
                .map(Markup.Attribute::value).findFirst().orElse("");
    }

    /// Writes the path like XPath, such as `/project/build/plugins/plugin[2]`: an element whose element around it has
    /// more elements of its name gets its number among them, from 1.
    @Override
    public String path(final List<Symbol> chain) {
        final var path = new StringBuilder();
        for (var i = 0; i < chain.size(); i++) {
            final var symbol = chain.get(i);
            path.append('/').append(symbol.name());
            if (i > 0) {
                final var same = chain.get(i - 1).children().stream()
                        .filter(sibling -> sibling.name().equals(symbol.name())).toList();
                if (same.size() > 1) {
                    path.append('[').append(position(same, symbol)).append(']');
                }
            }
        }
        return path.toString();
    }

    // the number of a part among those of its name, from 1, the same part rather than an equal one
    private static int position(final List<Symbol> same, final Symbol symbol) {
        for (var i = 0; i < same.size(); i++) {
            if (same.get(i) == symbol) {
                return i + 1;
            }
        }
        return same.indexOf(symbol) + 1;
    }
}
