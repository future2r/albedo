package name.ulbricht.albedo.lang.json;

/// Escapes inside JSON strings.
final class Strings {

    private Strings() {
    }

    /// Returns the length of the escape that starts with a backslash: 2 for one of `\"`, `\\`, `\/`, `\b`, `\f`,
    /// `\n`, `\r`, `\t`, 6 for a Unicode escape with four hexadecimal digits.
    ///
    /// @param text the text
    /// @param index the index of the backslash
    /// @return the length, or -1 if the escape is malformed
    static int escapeLength(final String text, final int index) {
        if (index + 1 >= text.length()) {
            return -1;
        }
        return switch (text.charAt(index + 1)) {
            case '"', '\\', '/', 'b', 'f', 'n', 'r', 't' -> 2;
            case 'u' -> index + 6 <= text.length() && hex(text, index + 2, index + 6) ? 6 : -1;
            default -> -1;
        };
    }

    /// Returns the characters that a string in double quotes stands for; a malformed escape stays as it is.
    ///
    /// @param quoted the string with its quotes, the closing one may be missing
    /// @return the characters
    static String decode(final String quoted) {
        final var end = contentEnd(quoted);
        final var result = new StringBuilder(end);
        var index = 1;
        while (index < end) {
            final var c = quoted.charAt(index);
            final var length = c == '\\' ? escapeLength(quoted, index) : -1;
            if (length < 0) {
                result.append(c);
                index++;
                continue;
            }
            final var escaped = quoted.charAt(index + 1);
            result.append(switch (escaped) {
                case 'b' -> '\b';
                case 'f' -> '\f';
                case 'n' -> '\n';
                case 'r' -> '\r';
                case 't' -> '\t';
                case 'u' -> (char) Integer.parseInt(quoted, index + 2, index + 6, 16);
                default -> escaped;
            });
            index += length;
        }
        return result.toString();
    }

    /// Tells whether a string has its closing quote; an escaped quote at its end is none.
    ///
    /// @param quoted the string from its opening quote on
    /// @return `true` if the string is closed
    static boolean isClosed(final String quoted) {
        return contentEnd(quoted) < quoted.length();
    }

    // the index of the closing quote, the length if it is missing
    private static int contentEnd(final String quoted) {
        var index = 1;
        while (index < quoted.length() && quoted.charAt(index) != '"') {
            index += quoted.charAt(index) == '\\' ? Math.max(1, escapeLength(quoted, index)) : 1;
        }
        return index;
    }

    private static boolean hex(final String text, final int start, final int end) {
        for (var i = start; i < end; i++) {
            if ("0123456789abcdefABCDEF".indexOf(text.charAt(i)) < 0) {
                return false;
            }
        }
        return true;
    }
}
