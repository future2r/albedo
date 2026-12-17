package name.ulbricht.albedo.lang.xml;

/// An element whose end tag has not come yet. The indentation is read from the text only when it is asked for, since
/// most elements are closed before anybody needs it.
///
/// @param name its name
/// @param start the index of the `<` of its start tag
record OpenElement(String name, int start) {

    /// Returns where the line of the start tag begins.
    ///
    /// @param text the text
    /// @return the index of the first character of the line
    int lineStart(final String text) {
        return text.lastIndexOf('\n', this.start - 1) + 1;
    }

    /// Returns the spaces and tabs at the start of the line of the start tag.
    ///
    /// @param text the text
    /// @param lineStart where the line begins, as [#lineStart(String)] returns it
    /// @return the indentation
    String indentation(final String text, final int lineStart) {
        var end = lineStart;
        while (end < this.start && (text.charAt(end) == ' ' || text.charAt(end) == '\t')) {
            end++;
        }
        return text.substring(lineStart, end);
    }
}
