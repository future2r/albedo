package name.ulbricht.albedo.core.text;

import java.util.EnumMap;

/// The line separators found in a text.
///
/// @param dominant the separator found most often; on a tie the one found first
/// @param mixed `true` if the text has more than one kind of separator
public record LineSeparators(LineSeparator dominant, boolean mixed) {

    /// Counts the separators of a text.
    ///
    /// @param text the text, as read from a file
    /// @param fallback the separator of a text that has only one line
    /// @return the separators
    public static LineSeparators of(final CharSequence text, final LineSeparator fallback) {
        final var counts = new EnumMap<LineSeparator, Integer>(LineSeparator.class);
        for (var i = 0; i < text.length(); i++) {
            final var c = text.charAt(i);
            if (c == '\n') {
                counts.merge(LineSeparator.LF, 1, Integer::sum);
            } else if (c == '\r') {
                if (i + 1 < text.length() && text.charAt(i + 1) == '\n') {
                    counts.merge(LineSeparator.CRLF, 1, Integer::sum);
                    i++;
                } else {
                    counts.merge(LineSeparator.CR, 1, Integer::sum);
                }
            }
        }
        if (counts.isEmpty()) {
            return new LineSeparators(fallback, false);
        }
        // the first separator wins a tie: it is the one detect() finds
        var dominant = LineSeparator.detect(text).orElse(fallback);
        for (final var entry : counts.entrySet()) {
            if (entry.getValue() > counts.getOrDefault(dominant, 0)) {
                dominant = entry.getKey();
            }
        }
        return new LineSeparators(dominant, counts.size() > 1);
    }
}
