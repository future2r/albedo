package name.ulbricht.albedo.spi;

import java.util.List;
import java.util.Objects;

/// A correction of a problem that a [Validator] offers with its [Diagnostic]: a title for the menu and the changes
/// of the text. The changes refer to exactly the text that was checked; Albedo applies them as one edit that can be
/// undone.
///
/// @param title the label of the menu item, localized for the default locale
/// @param replacements the changes, ordered by their offset and without overlaps; at least one
public record Fix(String title, List<Replacement> replacements) {

    /// Checks the values.
    ///
    /// @param title the label of the menu item
    /// @param replacements the changes
    /// @throws IllegalArgumentException if there is no change, or the changes are not ordered or overlap
    public Fix {
        Objects.requireNonNull(title, "title");
        replacements = List.copyOf(replacements);
        if (replacements.isEmpty()) {
            throw new IllegalArgumentException("A fix needs a change");
        }
        var end = 0;
        for (final var replacement : replacements) {
            if (replacement.offset() < end) {
                throw new IllegalArgumentException("Changes overlap or are not ordered at " + replacement.offset());
            }
            end = replacement.offset() + replacement.length();
        }
    }

    /// Creates a fix that inserts a text.
    ///
    /// @param title the label of the menu item
    /// @param offset the index before which the text is inserted
    /// @param text the text; lines are separated by `\n`
    /// @return the fix
    public static Fix insert(final String title, final int offset, final String text) {
        return new Fix(title, List.of(new Replacement(offset, 0, text)));
    }

    /// Creates a fix that deletes characters.
    ///
    /// @param title the label of the menu item
    /// @param offset the index of the first character
    /// @param length the number of characters
    /// @return the fix
    public static Fix delete(final String title, final int offset, final int length) {
        return new Fix(title, List.of(new Replacement(offset, length, "")));
    }

    /// Creates a fix that replaces characters by a text.
    ///
    /// @param title the label of the menu item
    /// @param offset the index of the first character
    /// @param length the number of characters
    /// @param text the new text; lines are separated by `\n`
    /// @return the fix
    public static Fix replace(final String title, final int offset, final int length, final String text) {
        return new Fix(title, List.of(new Replacement(offset, length, text)));
    }

    /// One change of a text: characters replaced by a new text.
    ///
    /// @param offset the index of the first replaced character; lines are separated by `\n`
    /// @param length the number of replaced characters, 0 to insert
    /// @param text the new text, empty to delete; lines are separated by `\n`
    public record Replacement(int offset, int length, String text) {

        /// Checks the values.
        ///
        /// @param offset the index of the first replaced character
        /// @param length the number of replaced characters
        /// @param text the new text
        /// @throws IllegalArgumentException if the offset or the length is negative
        public Replacement {
            if (offset < 0 || length < 0) {
                throw new IllegalArgumentException("Invalid replacement at " + offset + " with length " + length);
            }
            Objects.requireNonNull(text, "text");
        }
    }
}
