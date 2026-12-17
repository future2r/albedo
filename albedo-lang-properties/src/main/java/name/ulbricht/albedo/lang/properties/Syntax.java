package name.ulbricht.albedo.lang.properties;

/// The characters that have a meaning in a Properties file, as `java.util.Properties.load` reads it.
final class Syntax {

    private Syntax() {
    }

    /// Tells whether a character is white space between a key and its value, or at the start of a line.
    ///
    /// @param c the character
    /// @return `true` for space, tab and form feed
    static boolean isWhitespace(final char c) {
        return c == ' ' || c == '\t' || c == '\f';
    }

    /// Tells whether a character ends a key, unless it is escaped.
    ///
    /// @param c the character
    /// @return `true` for `=`, `:` and white space
    static boolean endsKey(final char c) {
        return c == '=' || c == ':' || isWhitespace(c);
    }

    /// Tells whether a character starts a comment at the start of a line.
    ///
    /// @param c the character
    /// @return `true` for `#` and `!`
    static boolean startsComment(final char c) {
        return c == '#' || c == '!';
    }

    /// Returns the index of the first character that is not white space.
    ///
    /// @param text the text
    /// @param from the index to start at
    /// @return the index, or the length of the text
    static int skipWhitespace(final String text, final int from) {
        var index = from;
        while (index < text.length() && isWhitespace(text.charAt(index))) {
            index++;
        }
        return index;
    }

    /// Tells whether a line goes on in the next one: it ends with an odd number of backslashes.
    ///
    /// @param line the line
    /// @return `true` if the last backslash joins the next line
    static boolean continues(final String line) {
        var count = 0;
        for (var index = line.length() - 1; index >= 0 && line.charAt(index) == '\\'; index--) {
            count++;
        }
        return count % 2 == 1;
    }

    /// Returns how long the escape at an index is: a Unicode escape has 6 characters, every other escape 2, or 3 if
    /// the escaped character is a surrogate pair; a malformed Unicode escape has fewer than 6, a backslash at the
    /// end 1.
    ///
    /// @param text the text
    /// @param index the index of the backslash
    /// @return the number of characters of the escape
    static int escapeLength(final String text, final int index) {
        if (index + 1 >= text.length()) {
            return 1;
        }
        if (text.charAt(index + 1) != 'u') {
            return 1 + Character.charCount(text.codePointAt(index + 1));
        }
        var end = index + 2;
        while (end < text.length() && end < index + 6 && isHex(text.charAt(end))) {
            end++;
        }
        return end - index;
    }

    /// Tells whether the escape at an index is a malformed Unicode escape.
    ///
    /// @param text the text
    /// @param index the index of the backslash
    /// @return `true` if the escape is a backslash and `u` without four hexadecimal digits
    static boolean isMalformed(final String text, final int index) {
        return index + 1 < text.length() && text.charAt(index + 1) == 'u' && escapeLength(text, index) < 6;
    }

    /// Replaces the escapes of a key or value by the characters they stand for, as `Properties.load` does; a
    /// malformed Unicode escape is kept as it is.
    ///
    /// @param raw the key or value as it is written
    /// @return the key or value as a program reads it
    static String unescape(final String raw) {
        final var result = new StringBuilder(raw.length());
        var index = 0;
        while (index < raw.length()) {
            final var c = raw.charAt(index);
            if (c != '\\') {
                result.append(c);
                index++;
                continue;
            }
            final var length = escapeLength(raw, index);
            if (length == 6) {
                result.append((char) Integer.parseInt(raw, index + 2, index + 6, 16));
            } else if (isMalformed(raw, index)) {
                result.append(raw, index, index + length);
            } else if (length > 1) {
                result.append(switch (raw.charAt(index + 1)) {
                    case 't' -> "\t";
                    case 'n' -> "\n";
                    case 'r' -> "\r";
                    case 'f' -> "\f";
                    default -> raw.substring(index + 1, index + length);
                });
            }
            index += length;
        }
        return result.toString();
    }

    private static boolean isHex(final char c) {
        return c >= '0' && c <= '9' || c >= 'a' && c <= 'f' || c >= 'A' && c <= 'F';
    }
}
