package name.ulbricht.albedo.lang.ini;

/// The two languages of this module: they share their syntax and differ in a few rules.
enum Dialect {

    /// INI files: `=` or `:` separate a key from its value, `;` starts the comments the editor writes, and a section
    /// that appears twice is a warning.
    INI("=:", ";"),

    /// EditorConfig files: only `=` separates a key from its value, `#` starts the comments the editor writes, and a
    /// glob may head more than one section.
    EDITORCONFIG("=", "#");

    private final String separators;
    private final String comment;

    Dialect(final String separators, final String comment) {
        this.separators = separators;
        this.comment = comment;
    }

    /// Tells whether a character separates a key from its value.
    ///
    /// @param c the character
    /// @return `true` if it does
    boolean separates(final char c) {
        return this.separators.indexOf(c) >= 0;
    }

    /// Returns the start of the comments the editor writes; `;` and `#` start a comment in both dialects.
    ///
    /// @return the start of a comment
    String comment() {
        return this.comment;
    }

    /// Tells whether a value goes on in the lines indented deeper than its entry, as Python's `configparser` reads
    /// them.
    ///
    /// @return `true` for INI files
    boolean continues() {
        return this == INI;
    }

    /// Tells whether a section that appears twice is a problem.
    ///
    /// @return `true` for INI files
    boolean uniqueSections() {
        return this == INI;
    }
}
