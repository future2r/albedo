package name.ulbricht.albedo.lang.xml;

/// Names and references of XML.
final class Names {

    private Names() {
    }

    /// Tells whether a character can start a name.
    ///
    /// @param c the character
    /// @return `true` for letters, `_`, `:` and every character above ASCII
    static boolean isStart(final char c) {
        return c >= 'a' && c <= 'z' || c >= 'A' && c <= 'Z' || c == '_' || c == ':' || c > 0x7F;
    }

    /// Tells whether a character can be part of a name.
    ///
    /// @param c the character
    /// @return `true` for the characters that start a name, digits, `-` and `.`
    static boolean isPart(final char c) {
        return isStart(c) || c >= '0' && c <= '9' || c == '-' || c == '.';
    }

    /// Returns the end of the name that starts at an index.
    ///
    /// @param text the text
    /// @param index the index of the first character
    /// @return the index after the name; the index itself if no name starts there
    static int end(final String text, final int index) {
        if (index >= text.length() || !isStart(text.charAt(index))) {
            return index;
        }
        var end = index + 1;
        while (end < text.length() && isPart(text.charAt(end))) {
            end++;
        }
        return end;
    }

    /// Returns the length of the reference that starts with `&` or `%`: `&name;`, `&#123;` or `&#x7B;`.
    ///
    /// @param text the text
    /// @param index the index of the `&` or `%`
    /// @return the length, or -1 if the reference is malformed
    static int referenceLength(final String text, final int index) {
        var end = index + 1;
        if (text.charAt(index) == '&' && text.startsWith("#x", end)) {
            end = digits(text, end + 2, "0123456789abcdefABCDEF");
        } else if (text.charAt(index) == '&' && text.startsWith("#", end)) {
            end = digits(text, end + 1, "0123456789");
        } else {
            final var name = Names.end(text, end);
            end = name > end ? name : -1;
        }
        return end > 0 && end < text.length() && text.charAt(end) == ';' ? end + 1 - index : -1;
    }

    private static int digits(final String text, final int from, final String allowed) {
        var end = from;
        while (end < text.length() && allowed.indexOf(text.charAt(end)) >= 0) {
            end++;
        }
        return end > from ? end : -1;
    }
}
