package name.ulbricht.albedo.lang.yaml;

import java.util.ArrayList;
import java.util.List;

/// The escapes of scalars in double quotes: `\n`, `\t`, `\"`, `\\`, `\x41`, `\U0001F600`, a small `u` with four
/// digits, and the others YAML 1.2 knows, and a backslash at the end of a line, which joins it with the next one.
final class Escapes {

    private static final long MAX_CODE_POINT = Character.MAX_CODE_POINT;

    private Escapes() {
    }

    /// An escape in a text.
    ///
    /// @param start the index of its backslash
    /// @param end the index after it
    /// @param valid whether YAML knows it
    record Escape(int start, int end, boolean valid) {
    }

    /// Finds the escapes in a piece of a scalar in double quotes.
    ///
    /// @param text the text
    /// @param start the index of the first character of the piece
    /// @param end the index after its last character
    /// @return the escapes, in their order
    static List<Escape> find(final String text, final int start, final int end) {
        final var escapes = new ArrayList<Escape>();
        var index = start;
        while (index < end) {
            if (text.charAt(index) != '\\') {
                index++;
                continue;
            }
            if (index + 1 >= end) {
                escapes.add(new Escape(index, index + 1, true));
                break;
            }
            final var length = length(text.charAt(index + 1));
            if (length == 0) {
                escapes.add(new Escape(index, index + 2, false));
                index += 2;
                continue;
            }
            var digits = 2;
            while (digits < length && index + digits < end && hex(text.charAt(index + digits))) {
                digits++;
            }
            final var complete = digits == length
                    && (length <= 2 || Long.parseLong(text.substring(index + 2, index + digits), 16) <= MAX_CODE_POINT);
            escapes.add(new Escape(index, index + digits, complete));
            index += digits;
        }
        return escapes;
    }

    /// Replaces the escapes of a piece of a scalar in double quotes by the characters they stand for; an escape that
    /// YAML does not know stays as written.
    ///
    /// @param text the text
    /// @param start the index of the first character of the piece, after the quote
    /// @param end the index after its last character, before the quote
    /// @return the characters
    static String decode(final String text, final int start, final int end) {
        final var result = new StringBuilder();
        var index = start;
        for (final var escape : find(text, start, end)) {
            result.append(text, index, escape.start());
            index = escape.end();
            if (!escape.valid() || escape.end() - escape.start() < 2) {
                result.append(text, escape.start(), escape.end());
                continue;
            }
            final var letter = text.charAt(escape.start() + 1);
            switch (letter) {
                case 'x', 'u', 'U' -> result.appendCodePoint(
                        Integer.parseInt(text.substring(escape.start() + 2, escape.end()), 16));
                default -> result.append(character(letter));
            }
        }
        return result.append(text, index, end).toString();
    }

    // the length of an escape from its letter, with the backslash; 0 for an unknown one
    private static int length(final char letter) {
        return switch (letter) {
            case '0', 'a', 'b', 't', '\t', 'n', 'v', 'f', 'r', 'e', ' ', '"', '/', '\\', 'N', '_', 'L', 'P' -> 2;
            case 'x' -> 4;
            case 'u' -> 6;
            case 'U' -> 10;
            default -> 0;
        };
    }

    private static String character(final char letter) {
        return switch (letter) {
            case '0' -> "\0";
            case 'a' -> "\u0007";
            case 'b' -> "\b";
            case 't', '\t' -> "\t";
            case 'n' -> "\n";
            case 'v' -> "\u000B";
            case 'f' -> "\f";
            case 'r' -> "\r";
            case 'e' -> "\u001B";
            case 'N' -> "\u0085";
            case '_' -> "\u00A0";
            case 'L' -> "\u2028";
            case 'P' -> "\u2029";
            default -> String.valueOf(letter);
        };
    }

    private static boolean hex(final char character) {
        return Character.digit(character, 16) >= 0 && character < 128;
    }
}
