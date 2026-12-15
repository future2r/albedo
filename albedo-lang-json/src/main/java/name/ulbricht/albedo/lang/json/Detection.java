package name.ulbricht.albedo.lang.json;

import name.ulbricht.albedo.spi.Match;

/// Rates whether the first characters of a text are JSON: an object or an array in which nothing is wrong but the
/// end, where the characters were cut off.
final class Detection {

    private Detection() {
    }

    /// Rates a text.
    ///
    /// @param head the first characters
    /// @param comments whether the text starts with comments; without them it must not
    /// @return [Match#LIKELY] for JSON that starts with comments as asked, [Match#NONE] otherwise
    static Match rate(final CharSequence head, final boolean comments) {
        final var text = head.toString();
        var index = skip(text, 0);
        var commented = false;
        while (text.startsWith("//", index) || text.startsWith("/*", index)) {
            // the `*` that opens a comment does not close it
            final var end = text.startsWith("//", index) ? text.indexOf('\n', index) : text.indexOf("*/", index + 2);
            if (end < 0) {
                return Match.NONE;
            }
            commented = true;
            index = skip(text, end + (text.charAt(end) == '\n' ? 1 : 2));
        }
        if (commented != comments || index >= text.length()) {
            return Match.NONE;
        }
        final var open = text.charAt(index);
        if (open != '{' && open != '[') {
            return Match.NONE;
        }
        // the head may end anywhere, so only its last piece may be wrong
        return Parser.plausible(text, comments) ? Match.LIKELY : Match.NONE;
    }

    private static int skip(final String text, final int from) {
        var index = from;
        while (index < text.length() && Character.isWhitespace(text.charAt(index))) {
            index++;
        }
        return index;
    }
}
