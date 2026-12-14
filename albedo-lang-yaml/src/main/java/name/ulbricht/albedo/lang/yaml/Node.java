package name.ulbricht.albedo.lang.yaml;

import java.util.List;

/// A node of a YAML document as the [Parser] reads it: a mapping, a sequence, a scalar or an alias. Every node knows
/// where it is in the text; a node starts with its anchor or tag, if it has one.
sealed interface Node {

    /// Returns the index of its first character.
    ///
    /// @return the start
    int start();

    /// Returns the index after its last character.
    ///
    /// @return the end
    int end();

    /// A document of a stream: the text up to the next `---` or `...`.
    ///
    /// @param start the index of its first character
    /// @param end the index after its last character
    /// @param root the node of the document; `null` for an empty document
    record Document(int start, int end, Node root) {
    }

    /// A mapping: keys with their values.
    ///
    /// @param start the index of its first character
    /// @param end the index after its last character
    /// @param anchor its anchor without `&`; empty for none
    /// @param flow whether it is written in braces
    /// @param entries the entries, in their order
    record Mapping(int start, int end, String anchor, boolean flow, List<Entry> entries) implements Node {

        /// Copies the entries.
        ///
        /// @param start the index of its first character
        /// @param end the index after its last character
        /// @param anchor its anchor
        /// @param flow whether it is written in braces
        /// @param entries the entries
        public Mapping {
            entries = List.copyOf(entries);
        }
    }

    /// A key with its value.
    ///
    /// @param key the key
    /// @param value the value; `null` if it has none
    /// @param start the index of its first character, the one of the key or of its `?`
    /// @param end the index after the end of its value, or of its `:` without a value
    /// @param first whether the entry is the first thing on its line, so its lines can move as a whole
    record Entry(Node key, Node value, int start, int end, boolean first) {
    }

    /// A sequence: values in an order.
    ///
    /// @param start the index of its first character
    /// @param end the index after its last character
    /// @param anchor its anchor without `&`; empty for none
    /// @param flow whether it is written in brackets
    /// @param items the items, in their order
    record Sequence(int start, int end, String anchor, boolean flow, List<Item> items) implements Node {

        /// Copies the items.
        ///
        /// @param start the index of its first character
        /// @param end the index after its last character
        /// @param anchor its anchor
        /// @param flow whether it is written in brackets
        /// @param items the items
        public Sequence {
            items = List.copyOf(items);
        }
    }

    /// An item of a sequence.
    ///
    /// @param value the value; `null` if it has none
    /// @param start the index of its `-`, or of its value in a flow sequence
    /// @param end the index after its value, or after its `-` without a value
    record Item(Node value, int start, int end) {
    }

    /// A scalar.
    ///
    /// @param start the index of its first character
    /// @param end the index after its last character
    /// @param anchor its anchor without `&`; empty for none
    /// @param style how it is written
    /// @param value its value on one line, for names and previews: a plain scalar as written, a quoted one without
    ///     quotes and escapes, the lines of a scalar on more lines joined by spaces, the first line of a block scalar
    record Scalar(int start, int end, String anchor, Style style, String value) implements Node {
    }

    /// An alias of an anchor.
    ///
    /// @param start the index of its `*`
    /// @param end the index after its name
    /// @param name the name without `*`
    record Alias(int start, int end, String name) implements Node {
    }

    /// How a scalar is written.
    enum Style {
        /// Without quotes.
        PLAIN,
        /// In single quotes.
        SINGLE,
        /// In double quotes.
        DOUBLE,
        /// A block scalar with `|`.
        LITERAL,
        /// A block scalar with `>`.
        FOLDED,
        /// Nothing but an anchor or a tag.
        EMPTY
    }
}
