package name.ulbricht.albedo.spi;

import java.util.Objects;
import java.util.Optional;
import java.util.function.IntFunction;

/// Completes what the user just typed, such as the end tag after `</`. The editor calls it on the JavaFX thread
/// while the user types, so it must be quick: it should look back only a limited number of lines.
@FunctionalInterface
public interface Completer {

    /// Returns what to insert after the caret.
    ///
    /// @param lines the lines of the text by their index, with what was typed already in them
    /// @param line the index of the line of the caret
    /// @param column the column of the caret, just after what triggered the completion
    /// @return what to insert; empty to insert nothing
    Optional<Result> complete(IntFunction<String> lines, int line, int column);

    /// What a completer inserts.
    ///
    /// @param text the text to insert after the caret; the caret goes after it
    /// @param indentation the indentation the line gets if only indentation comes before the trigger, such as the
    ///     one of the line of the start tag that an end tag closes; empty to keep the indentation
    record Result(String text, Optional<String> indentation) {

        /// Checks the result.
        ///
        /// @param text the text to insert
        /// @param indentation the indentation; only spaces and tabs
        public Result {
            Objects.requireNonNull(text);
            if (indentation.filter(value -> !value.chars().allMatch(c -> c == ' ' || c == '\t')).isPresent()) {
                throw new IllegalArgumentException("Not an indentation: " + indentation.get());
            }
        }

        /// Returns a result that keeps the indentation.
        ///
        /// @param text the text to insert
        /// @return the result
        public static Result of(final String text) {
            return new Result(text, Optional.empty());
        }
    }
}
