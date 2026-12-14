package name.ulbricht.albedo.core.edit;

import name.ulbricht.albedo.spi.Fix;

/// Applies the corrections that a validator offers.
public final class Fixes {

    private Fixes() {
    }

    /// Applies a correction to the text it was made for.
    ///
    /// @param text the text; lines are separated by `\n`
    /// @param fix the correction
    /// @return the corrected text
    /// @throws IllegalArgumentException if a change lies outside of the text, so the correction is not for it
    public static String apply(final String text, final Fix fix) {
        final var result = new StringBuilder(text);
        // from the end, so the offsets of the changes before stay as they are
        for (final var replacement : fix.replacements().reversed()) {
            final var end = replacement.offset() + replacement.length();
            if (end > text.length()) {
                throw new IllegalArgumentException("The change at " + replacement.offset() + " with length "
                        + replacement.length() + " lies outside of a text of " + text.length() + " characters");
            }
            result.replace(replacement.offset(), end, replacement.text());
        }
        return result.toString();
    }

    /// Returns where the caret goes after a correction: behind the text of its first change.
    ///
    /// @param fix the correction
    /// @return the index in the corrected text
    public static int caretAfter(final Fix fix) {
        final var first = fix.replacements().getFirst();
        return first.offset() + first.text().length();
    }
}
