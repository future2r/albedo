package name.ulbricht.albedo.lang.html;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import java.util.Optional;
import java.util.Set;

/// Character references, such as `&amp;`, `&#169;` and `&#x20AC;`, and the names HTML knows for them. The names
/// come from `references.txt` next to this class, which was made from the table of the HTML standard.
final class References {

    private static final String TABLE = "references.txt";

    // loaded when first asked for
    private static final class Table {

        private static final Set<String> NAMES = load();
    }

    private References() {
    }

    /// A reference that ends with a semicolon.
    ///
    /// @param start the index of its `&`
    /// @param end the index after its `;`
    /// @param name the name of a named reference; empty for a numeric one
    record Reference(int start, int end, Optional<String> name) {
    }

    /// Reads the reference that starts at an `&`.
    ///
    /// @param text the text
    /// @param index the index of the `&`
    /// @return the reference; empty if the `&` starts none that ends with a semicolon, such as a lone `&`
    static Optional<Reference> at(final CharSequence text, final int index) {
        var i = index + 1;
        if (i < text.length() && text.charAt(i) == '#') {
            i++;
            final var hex = i < text.length() && (text.charAt(i) == 'x' || text.charAt(i) == 'X');
            if (hex) {
                i++;
            }
            final var digits = i;
            while (i < text.length() && (hex ? Character.digit(text.charAt(i), 16) >= 0 : isDigit(text.charAt(i)))) {
                i++;
            }
            if (i == digits || i >= text.length() || text.charAt(i) != ';') {
                return Optional.empty();
            }
            return Optional.of(new Reference(index, i + 1, Optional.empty()));
        }
        final var nameStart = i;
        while (i < text.length() && isAlphanumeric(text.charAt(i))) {
            i++;
        }
        if (i == nameStart || i >= text.length() || text.charAt(i) != ';') {
            return Optional.empty();
        }
        return Optional.of(new Reference(index, i + 1, Optional.of(text.subSequence(nameStart, i).toString())));
    }

    /// Tells whether HTML knows a named reference.
    ///
    /// @param name the name, without `&` and `;`; upper and lower case count
    /// @return `true` if it does
    static boolean known(final String name) {
        return Table.NAMES.contains(name);
    }

    private static boolean isDigit(final char c) {
        return c >= '0' && c <= '9';
    }

    private static boolean isAlphanumeric(final char c) {
        return isDigit(c) || c >= 'a' && c <= 'z' || c >= 'A' && c <= 'Z';
    }

    private static Set<String> load() {
        final var stream = References.class.getResourceAsStream(TABLE);
        if (stream == null) {
            throw new IllegalStateException("Missing " + TABLE);
        }
        try (var reader = new BufferedReader(new InputStreamReader(stream, StandardCharsets.UTF_8))) {
            final var names = new HashSet<String>();
            reader.lines().filter(line -> !line.isBlank() && !line.startsWith("#")).map(String::strip)
                    .forEach(names::add);
            return Set.copyOf(names);
        } catch (final IOException exception) {
            throw new UncheckedIOException(exception);
        }
    }
}
