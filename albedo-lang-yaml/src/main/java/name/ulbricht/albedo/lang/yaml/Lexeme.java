package name.ulbricht.albedo.lang.yaml;

/// A piece of one line of a YAML text, as the [Lexer] finds it.
///
/// @param kind what the piece is
/// @param start the index of its first character in the text
/// @param end the index after its last character
/// @param key whether a scalar or an alias is the key of an entry, that is a `:` follows it on its line
/// @param open whether a quoted scalar goes on in the next line, as its closing quote is missing in this one
record Lexeme(Kind kind, int start, int end, boolean key, boolean open) {

    /// Creates a piece that is neither a key nor open.
    ///
    /// @param kind what the piece is
    /// @param start the index of its first character
    /// @param end the index after its last character
    Lexeme(final Kind kind, final int start, final int end) {
        this(kind, start, end, false, false);
    }

    /// Returns this piece as the key of an entry.
    ///
    /// @return the piece with [#key()] set
    Lexeme asKey() {
        return new Lexeme(this.kind, this.start, this.end, true, this.open);
    }

    /// Returns the number of characters.
    ///
    /// @return the length
    int length() {
        return this.end - this.start;
    }

    /// What a piece is.
    enum Kind {
        /// A comment, from `#` to the end of the line.
        COMMENT,
        /// A directive such as `%YAML 1.2`.
        DIRECTIVE,
        /// The marker `---` that starts a document.
        DOCUMENT_START,
        /// The marker `...` that ends a document.
        DOCUMENT_END,
        /// The `-` of an entry of a sequence.
        ENTRY,
        /// The `?` of an explicit key.
        KEY,
        /// The `:` between a key and its value.
        VALUE,
        /// `[` or `{`, which opens a flow collection.
        OPEN,
        /// `]` or `}`, which closes a flow collection.
        CLOSE,
        /// The `,` between the entries of a flow collection.
        COMMA,
        /// An anchor such as `&name`.
        ANCHOR,
        /// An alias such as `*name`.
        ALIAS,
        /// A tag such as `!!str`.
        TAG,
        /// A scalar without quotes.
        PLAIN,
        /// A scalar in single quotes, or its first line.
        SINGLE,
        /// A further line of a scalar in single quotes.
        SINGLE_MORE,
        /// A scalar in double quotes, or its first line.
        DOUBLE,
        /// A further line of a scalar in double quotes.
        DOUBLE_MORE,
        /// The header `|` or `>` of a block scalar, with its indicators.
        HEADER,
        /// A line of the content of a block scalar, from its indentation on.
        BLOCK,
        /// Tabs in the indentation, which YAML does not allow.
        TAB,
        /// A plain scalar that starts with a character reserved for indicators, such as `@`.
        RESERVED,
        /// Text after the header of a block scalar.
        JUNK;

        /// Tells whether a piece of this kind is the start or a line of a quoted scalar.
        ///
        /// @return `true` for quoted scalars
        boolean quoted() {
            return this == SINGLE || this == SINGLE_MORE || this == DOUBLE || this == DOUBLE_MORE;
        }

        /// Tells whether a piece of this kind marks the start or the end of a document.
        ///
        /// @return `true` for `---` and `...`
        boolean marker() {
            return this == DOCUMENT_START || this == DOCUMENT_END;
        }
    }
}
