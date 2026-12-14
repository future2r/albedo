package name.ulbricht.albedo.spi;

import java.util.List;
import java.util.Objects;

/// A part of the structure of a text, such as a member, an element or an entry, with the parts inside it.
///
/// @param name the name shown in the structure view
/// @param detail a short addition shown after the name, such as a value; empty for none
/// @param kind what the part is
/// @param start the index of the first character of the part in the text; lines are separated by `\n`
/// @param end the index after the last character of the part
/// @param offset where the caret goes to show the part, such as the start of its name
/// @param children the parts inside it, ordered by their start
public record Symbol(String name, String detail, SymbolKind kind, int start, int end, int offset,
        List<Symbol> children) {

    /// Checks the values and copies the children.
    ///
    /// @param name the name
    /// @param detail the addition
    /// @param kind what the part is
    /// @param start the index of its first character
    /// @param end the index after its last character
    /// @param offset where the caret goes
    /// @param children the parts inside it
    /// @throws IllegalArgumentException if the offset is not within the part, or a child lies outside of it or
    ///     before the child in front of it
    public Symbol {
        Objects.requireNonNull(name, "name");
        Objects.requireNonNull(detail, "detail");
        Objects.requireNonNull(kind, "kind");
        if (start < 0 || offset < start || end < offset) {
            throw new IllegalArgumentException("Invalid symbol " + name + " at " + start + "-" + end + ", " + offset);
        }
        children = List.copyOf(children);
        var previous = start;
        for (final var child : children) {
            if (child.start() < previous || child.end() > end) {
                throw new IllegalArgumentException("Child " + child.name() + " out of place in " + name);
            }
            previous = child.start();
        }
    }

    /// Creates a part without children.
    ///
    /// @param name the name
    /// @param detail the addition
    /// @param kind what the part is
    /// @param start the index of its first character
    /// @param end the index after its last character
    /// @param offset where the caret goes
    /// @return the part
    public static Symbol leaf(final String name, final String detail, final SymbolKind kind, final int start,
            final int end, final int offset) {
        return new Symbol(name, detail, kind, start, end, offset, List.of());
    }
}
