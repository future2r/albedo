package name.ulbricht.albedo.lang.markdown;

import java.util.Collection;
import java.util.Optional;

/// The edit distance of Levenshtein: how many characters must be added, removed or replaced to get from one text to
/// another.
final class EditDistance {

    private EditDistance() {
    }

    /// Returns the text with the smallest distance to another one, the first one of several.
    ///
    /// @param text the text
    /// @param others the texts to choose from
    /// @return the closest of them, empty if there are none
    static Optional<String> closest(final String text, final Collection<String> others) {
        var limit = Integer.MAX_VALUE / 2;
        String closest = null;
        for (final var other : others) {
            final var distance = distance(text, other, limit);
            if (distance < limit) {
                limit = distance;
                closest = other;
            }
        }
        return Optional.ofNullable(closest);
    }

    /// Returns the distance between two texts, or the limit if it is not smaller. The rows of the
    /// calculation end where the distance reaches the limit, and no row follows one that is there everywhere.
    private static int distance(final String a, final String b, final int limit) {
        if (Math.abs(a.length() - b.length()) >= limit) {
            return limit;
        }
        var previous = new int[b.length() + 1];
        var current = new int[b.length() + 1];
        for (var j = 0; j <= b.length(); j++) {
            previous[j] = j;
        }
        for (var i = 1; i <= a.length(); i++) {
            final var from = Math.max(1, i - limit + 1);
            final var to = Math.min(b.length(), i + limit - 1);
            current[from - 1] = from == 1 ? i : limit;
            var smallest = limit;
            for (var j = from; j <= to; j++) {
                final var cost = a.charAt(i - 1) == b.charAt(j - 1) ? 0 : 1;
                current[j] = Math.min(Math.min(current[j - 1] + 1, previous[j] + 1), previous[j - 1] + cost);
                // what is left of the texts differs at least by the difference of its lengths
                smallest = Math.min(smallest, current[j] + Math.abs(a.length() - i - b.length() + j));
            }
            if (to < b.length()) {
                current[to + 1] = limit;
            }
            if (smallest >= limit) {
                return limit;
            }
            final var swap = previous;
            previous = current;
            current = swap;
        }
        return Math.min(limit, previous[b.length()]);
    }
}
