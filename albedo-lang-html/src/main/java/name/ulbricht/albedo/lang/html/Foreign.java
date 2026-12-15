package name.ulbricht.albedo.lang.html;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/// Where in SVG or MathML a position of an HTML text is. In these vocabularies `/>` ends an element, as in XML; but
/// some of their elements, such as the `foreignObject` of SVG, hold HTML again.
///
/// @param path the names, in lower case, of the open elements that change the vocabulary, the outermost first
record Foreign(List<String> path) {

    /// A position in HTML outside of SVG and MathML.
    static final Foreign NONE = new Foreign(List.of());

    // the elements of SVG and MathML whose content is HTML
    private static final Set<String> HOLDS_HTML = Set.of("foreignobject", "desc", "mi", "mo", "mn", "ms", "mtext");

    /// Copies the names.
    ///
    /// @param path the names
    Foreign {
        path = List.copyOf(path);
    }

    /// Tells whether an element of SVG or MathML holds HTML.
    ///
    /// @param name its name, in lower case
    /// @return `true` if it does
    static boolean holdsHtml(final String name) {
        return HOLDS_HTML.contains(name);
    }

    /// Tells whether the position is in SVG or MathML, and not in HTML inside of it.
    ///
    /// @return `true` if it is
    boolean inside() {
        return !this.path.isEmpty() && Elements.FOREIGN.contains(this.path.getLast());
    }

    /// Tells whether an element at the position changes the vocabulary of its content.
    ///
    /// @param name its name, in lower case
    /// @return `true` for `svg` and `math`, and in them for an element that holds HTML
    boolean changes(final String name) {
        return Elements.FOREIGN.contains(name) || inside() && holdsHtml(name);
    }

    /// Returns the position after the start tag of an element that is not closed at once.
    ///
    /// @param name its name, in lower case
    /// @return the position in it
    Foreign enter(final String name) {
        if (!changes(name)) {
            return this;
        }
        final var inner = new ArrayList<>(this.path);
        inner.add(name);
        return new Foreign(inner);
    }

    /// Returns the position after an end tag.
    ///
    /// @param name its name, in lower case
    /// @return the position outside of the innermost element of this name; the same if there is none
    Foreign leave(final String name) {
        final var index = this.path.lastIndexOf(name);
        return index < 0 ? this : new Foreign(this.path.subList(0, index));
    }
}
