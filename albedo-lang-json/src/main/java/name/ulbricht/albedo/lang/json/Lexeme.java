package name.ulbricht.albedo.lang.json;

/// A piece of a JSON text that the [Lexer] found.
///
/// @param kind what the piece is
/// @param start the index of its first character
/// @param end the index after its last character
record Lexeme(Kind kind, int start, int end) {

    /// What a piece of a JSON text is.
    enum Kind {

        /// `{`
        OPEN_OBJECT,

        /// `}`
        CLOSE_OBJECT,

        /// `[`
        OPEN_ARRAY,

        /// `]`
        CLOSE_ARRAY,

        /// `:`
        COLON,

        /// `,`
        COMMA,

        /// A string in double quotes, also one with a problem.
        STRING,

        /// A number, also one with a problem.
        NUMBER,

        /// `true`, `false` or `null`.
        LITERAL,

        /// A word that JSON does not know, such as `True` or `undefined`.
        WORD,

        /// A comment from `//` to the end of the line.
        LINE_COMMENT,

        /// A comment from `/*` to `*/`.
        BLOCK_COMMENT,

        /// A character that JSON does not allow here.
        UNEXPECTED;

        /// Tells whether the piece is a comment.
        ///
        /// @return `true` for both kinds of comments
        boolean comment() {
            return this == LINE_COMMENT || this == BLOCK_COMMENT;
        }

        /// Tells whether the piece is a value of its own: a string, a number, a literal or something unknown.
        ///
        /// @return `true` for values
        boolean scalar() {
            return this == STRING || this == NUMBER || this == LITERAL || this == WORD || this == UNEXPECTED;
        }
    }

    /// Returns the text of the piece.
    ///
    /// @param text the whole text
    /// @return the characters of the piece
    String text(final String text) {
        return text.substring(this.start, this.end);
    }
}
