package name.ulbricht.albedo.spi;

import java.util.Objects;
import java.util.Optional;

/// Continues a line on the next one when the user presses Enter, such as the marker of a list item or of a quote.
/// The editor calls it on the JavaFX thread, so it must be quick and look at the given line only. It does not ask
/// it on a line of literal code (whose first character is [TokenType#CODE]), nor between two brackets of a pair
/// that the indentation splits.
@FunctionalInterface
public interface Continuer {

    /// Decides how the line at the caret goes on.
    ///
    /// @param before the line up to the caret
    /// @param after the line after the caret
    /// @return how the line goes on; empty to only keep the indentation
    Optional<Continuation> continueAfter(String before, String after);

    /// How a line goes on.
    ///
    /// @param start the start of the new line, with its indentation, such as `  - `
    /// @param replace `false` to break the line and begin the new line with the start; `true` to break nothing and
    ///     put the start in place of the line up to the caret instead, such as when Enter on an empty item ends
    ///     the list
    record Continuation(String start, boolean replace) {

        /// Checks the value.
        ///
        /// @param start the start of the new line; no line break in it
        /// @param replace whether the line up to the caret is replaced
        public Continuation {
            Objects.requireNonNull(start, "start");
            if (start.indexOf('\n') >= 0) {
                throw new IllegalArgumentException("A start holds no line break");
            }
        }

        /// Returns a continuation that begins the next line.
        ///
        /// @param start the start of the new line
        /// @return the continuation
        public static Continuation next(final String start) {
            return new Continuation(start, false);
        }

        /// Returns a continuation that replaces the line up to the caret and breaks nothing.
        ///
        /// @param start what the line up to the caret becomes
        /// @return the continuation
        public static Continuation replace(final String start) {
            return new Continuation(start, true);
        }
    }
}
