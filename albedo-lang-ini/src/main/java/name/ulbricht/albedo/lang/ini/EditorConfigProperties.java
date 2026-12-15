package name.ulbricht.albedo.lang.ini;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;

/// The properties of the EditorConfig specification and the values they take. Keys and values are compared without
/// regard to case, and `unset` is a value of every property.
final class EditorConfigProperties {

    /// The key that ends the search for EditorConfig files; it counts only before the first section.
    static final String ROOT = "root";

    /// The widest indentation or tab in columns that Albedo follows; the specification knows no limit.
    static final int MAX_WIDTH = 32;

    private static final Pattern POSITIVE = Pattern.compile("[1-9]\\d{0,8}");
    private static final Set<String> WIDTHS = Set.of("indent_size", "tab_width");
    private static final Map<String, Values> KNOWN = known();

    private EditorConfigProperties() {
    }

    /// Returns the values a known property takes.
    ///
    /// @param key the key, in any case
    /// @return the values; empty if the property is not known
    static Optional<Values> values(final String key) {
        return Optional.ofNullable(KNOWN.get(IniLines.normalize(key)));
    }

    /// Tells whether a key is a known property.
    ///
    /// @param key the key, in any case
    /// @return `true` if it is
    static boolean isKnown(final String key) {
        return KNOWN.containsKey(IniLines.normalize(key));
    }

    /// Tells whether a value is a width the specification allows but Albedo does not follow.
    ///
    /// @param key the key, in any case
    /// @param value a value the property takes
    /// @return `true` for an indentation or a tab of more than [#MAX_WIDTH] columns
    static boolean isTooWide(final String key, final String value) {
        return WIDTHS.contains(IniLines.normalize(key)) && POSITIVE.matcher(value).matches()
                && Integer.parseInt(value) > MAX_WIDTH;
    }

    /// Finds the known property that a key of a section probably means, one or two characters away from it; that is
    /// never [#ROOT], which has no meaning in a section.
    ///
    /// @param key a key that is not known
    /// @return the known property closest to it; empty if none is that close or the key is too short to tell
    static Optional<String> closest(final String key) {
        final var normalized = IniLines.normalize(key);
        if (normalized.length() < 4 || KNOWN.containsKey(normalized)) {
            return Optional.empty();
        }
        String best = null;
        var distance = 3;
        for (final var known : KNOWN.keySet()) {
            final var d = distance(normalized, known);
            if (d < distance && !known.equals(ROOT)) {
                best = known;
                distance = d;
            }
        }
        return Optional.ofNullable(best);
    }

    // the Levenshtein distance
    private static int distance(final String a, final String b) {
        var previous = new int[b.length() + 1];
        var current = new int[b.length() + 1];
        for (var j = 0; j <= b.length(); j++) {
            previous[j] = j;
        }
        for (var i = 1; i <= a.length(); i++) {
            current[0] = i;
            for (var j = 1; j <= b.length(); j++) {
                final var cost = a.charAt(i - 1) == b.charAt(j - 1) ? 0 : 1;
                current[j] = Math.min(Math.min(current[j - 1] + 1, previous[j] + 1), previous[j - 1] + cost);
            }
            final var swap = previous;
            previous = current;
            current = swap;
        }
        return previous[b.length()];
    }

    private static Map<String, Values> known() {
        final var known = new LinkedHashMap<String, Values>();
        known.put("indent_style", new Values(List.of("tab", "space"), false));
        known.put("indent_size", new Values(List.of("tab"), true));
        known.put("tab_width", new Values(List.of(), true));
        known.put("end_of_line", new Values(List.of("lf", "crlf", "cr"), false));
        known.put("charset", new Values(List.of("utf-8", "utf-8-bom", "latin1", "utf-16be", "utf-16le"), false));
        known.put("trim_trailing_whitespace", new Values(List.of("true", "false"), false));
        known.put("insert_final_newline", new Values(List.of("true", "false"), false));
        known.put("max_line_length", new Values(List.of("off"), true));
        known.put(ROOT, new Values(List.of("true", "false"), false));
        return known;
    }

    /// The values of a property.
    ///
    /// @param words the words it takes, in lower case
    /// @param number `true` if it also takes a positive whole number
    record Values(List<String> words, boolean number) {

        /// Copies the words.
        ///
        /// @param words the words
        /// @param number whether a positive number is a value
        Values {
            words = List.copyOf(words);
        }

        /// Tells whether a value is one of these.
        ///
        /// @param value the value, in any case
        /// @return `true` if it is, or if it is `unset`
        boolean accepts(final String value) {
            final var normalized = value.toLowerCase(Locale.ROOT);
            return normalized.equals("unset") || this.words.contains(normalized)
                    || this.number && POSITIVE.matcher(value).matches();
        }

        /// Describes the values for a message.
        ///
        /// @return the words and, if numbers are allowed, a description of them, separated by commas
        String describe() {
            final var parts = new ArrayList<String>();
            if (this.number) {
                parts.add(Texts.get("value.number"));
            }
            parts.addAll(this.words);
            return String.join(", ", parts);
        }
    }
}
