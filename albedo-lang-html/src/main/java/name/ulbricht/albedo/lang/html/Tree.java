package name.ulbricht.albedo.lang.html;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/// The elements of an HTML text as a tree, built as leniently as a browser builds it, with the mistakes found on the
/// way.
///
/// A start tag opens an element, unless it is a void element such as `<br>` or ends with `/>` inside SVG or MathML,
/// but not in HTML that these hold, as in a `foreignObject`. It ends an open element that may leave out its end tag,
/// as the next `<li>` ends the last one. An end tag closes
/// the element of its name and everything in it; an element in it that needs an end tag is a mistake. An end tag
/// without an open element of its name is a mistake too and closes nothing. Elements still open at the end of the
/// text end there; those that need an end tag are mistakes.
final class Tree {

    /// How deep elements may be nested for what calls itself for every level; browsers stop nesting at about the same
    /// depth.
    static final int MAX_DEPTH = 500;

    private final String text;
    private final List<Markup.Item> items;
    private final List<Node> roots = new ArrayList<>();
    private final List<Problem> problems = new ArrayList<>();
    private final List<Element> open = new ArrayList<>();

    private Tree(final String text) {
        this.text = text;
        this.items = Markup.items(text);
    }

    /// A part of the tree.
    sealed interface Node permits Element, Leaf {

        /// Returns where the part starts.
        ///
        /// @return the index of its first character
        int start();

        /// Returns where the part ends.
        ///
        /// @return the index after its last character
        int end();
    }

    /// An item that is no element: text, a comment, the document type, or an end tag that closes nothing.
    ///
    /// @param item the item
    record Leaf(Markup.Item item) implements Node {

        @Override
        public int start() {
            return this.item.start();
        }

        @Override
        public int end() {
            return this.item.end();
        }
    }

    /// An element with what is in it.
    static final class Element implements Node {

        private final Markup.Item startTag;
        private final String name;
        private final boolean foreign;
        private final List<Node> children = new ArrayList<>();
        private Markup.Item endTag;
        private int end;

        Element(final Markup.Item startTag, final boolean foreign) {
            this.startTag = startTag;
            this.name = Elements.key(startTag.name());
            this.foreign = foreign;
            this.end = startTag.end();
        }

        /// Returns the start tag.
        ///
        /// @return the start tag
        Markup.Item startTag() {
            return this.startTag;
        }

        /// Returns the end tag.
        ///
        /// @return the end tag; empty if the element has none
        Optional<Markup.Item> endTag() {
            return Optional.ofNullable(this.endTag);
        }

        /// Returns the name.
        ///
        /// @return the name in lower case
        String name() {
            return this.name;
        }

        /// Tells whether the element belongs to SVG or MathML.
        ///
        /// @return `true` if it does
        boolean foreign() {
            return this.foreign;
        }

        /// Returns what is in the element.
        ///
        /// @return the parts in it, in the order of the text
        List<Node> children() {
            return this.children;
        }

        @Override
        public int start() {
            return this.startTag.start();
        }

        @Override
        public int end() {
            return this.end;
        }
    }

    /// What is wrong.
    enum Mistake {

        /// An end tag without an open element of its name.
        STRAY_END,

        /// An end tag of a void element, such as `</br>`.
        VOID_END,

        /// An element that needs an end tag, closed by the end tag of an element around it.
        UNCLOSED_BEFORE,

        /// An element that needs an end tag, still open at the end of the text.
        UNCLOSED,

        /// A start tag of an HTML element that ends with `/>`, which HTML ignores.
        SELF_CLOSING
    }

    /// A mistake in the structure.
    ///
    /// @param mistake what is wrong
    /// @param item the tag where it shows: the end tag for [Mistake#STRAY_END], [Mistake#VOID_END] and
    ///     [Mistake#UNCLOSED_BEFORE], the start tag otherwise
    /// @param elements for [Mistake#UNCLOSED_BEFORE] and [Mistake#UNCLOSED] the elements that are not closed, the
    ///     innermost first; for [Mistake#STRAY_END] the innermost open element, if there is one; empty otherwise
    record Problem(Mistake mistake, Markup.Item item, List<Element> elements) {

        /// Copies the elements.
        ///
        /// @param mistake what is wrong
        /// @param item the tag where it shows
        /// @param elements the elements concerned
        Problem {
            elements = List.copyOf(elements);
        }
    }

    /// Builds the tree of a text.
    ///
    /// @param text the text
    /// @return the tree
    static Tree of(final String text) {
        final var tree = new Tree(text);
        tree.build();
        return tree;
    }

    /// Returns the items of the text.
    ///
    /// @return the items, in the order of the text
    List<Markup.Item> items() {
        return this.items;
    }

    /// Returns the parts at the top.
    ///
    /// @return the parts, in the order of the text
    List<Node> roots() {
        return this.roots;
    }

    /// Returns the mistakes in the structure.
    ///
    /// @return the mistakes, in the order they were found
    List<Problem> problems() {
        return this.problems;
    }

    /// Returns the elements still open at the end of the text, whether they need an end tag or not.
    ///
    /// @return the elements, the outermost first
    List<Element> open() {
        return this.open;
    }

    private void build() {
        for (final var item : this.items) {
            switch (item.kind()) {
                case START -> start(item);
                case END -> end(item);
                default -> add(new Leaf(item));
            }
        }
        final var unclosed = new ArrayList<Element>();
        for (var i = this.open.size() - 1; i >= 0; i--) {
            final var element = this.open.get(i);
            element.end = this.text.length();
            if (needsEnd(element)) {
                unclosed.add(element);
            }
        }
        // an unmodifiable list is not copied again, so all the mistakes share this one
        final var shared = List.copyOf(unclosed);
        for (final var element : shared) {
            this.problems.add(new Problem(Mistake.UNCLOSED, element.startTag, shared));
        }
    }

    private void start(final Markup.Item item) {
        final var name = Elements.key(item.name());
        final var foreign = Elements.FOREIGN.contains(name) || !this.open.isEmpty() && this.open.getLast().foreign
                && !Foreign.holdsHtml(this.open.getLast().name);
        if (!foreign) {
            final var closed = Elements.closedBy(this.open.size(), index -> this.open.get(index).name, name);
            if (closed >= 0) {
                while (this.open.size() > closed) {
                    this.open.removeLast().end = item.start();
                }
            }
        }
        final var element = new Element(item, foreign);
        add(element);
        if (foreign && item.selfClosing() || !foreign && Elements.VOID.contains(name)) {
            return;
        }
        if (item.selfClosing()) {
            this.problems.add(new Problem(Mistake.SELF_CLOSING, item, List.of(element)));
        }
        this.open.add(element);
    }

    private void end(final Markup.Item item) {
        final var name = Elements.key(item.name());
        var index = this.open.size() - 1;
        while (index >= 0 && !this.open.get(index).name.equals(name)) {
            index--;
        }
        if (index < 0) {
            final var mistake = Elements.VOID.contains(name) ? Mistake.VOID_END : Mistake.STRAY_END;
            this.problems.add(new Problem(mistake, item,
                    this.open.isEmpty() ? List.of() : List.of(this.open.getLast())));
            add(new Leaf(item));
            return;
        }
        final var unclosed = new ArrayList<Element>();
        while (this.open.size() > index + 1) {
            final var inner = this.open.removeLast();
            inner.end = item.start();
            if (needsEnd(inner)) {
                unclosed.add(inner);
            }
        }
        if (!unclosed.isEmpty()) {
            this.problems.add(new Problem(Mistake.UNCLOSED_BEFORE, item, unclosed));
        }
        final var element = this.open.removeLast();
        element.endTag = item;
        element.end = item.end();
    }

    // whether an element that ends without its end tag is a mistake: not if it may leave the end tag out, nor if it
    // was written as `<name/>`, which is a mistake of its own
    private static boolean needsEnd(final Element element) {
        return !element.startTag.selfClosing() && (element.foreign || !Elements.OPTIONAL_END.contains(element.name));
    }

    private void add(final Node node) {
        if (this.open.isEmpty()) {
            this.roots.add(node);
        } else {
            this.open.getLast().children.add(node);
        }
    }
}
