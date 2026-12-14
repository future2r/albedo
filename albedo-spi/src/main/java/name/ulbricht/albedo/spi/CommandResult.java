package name.ulbricht.albedo.spi;

import java.util.Objects;

/// What a [LanguageCommand] does with a document when it is done.
public sealed interface CommandResult {

    /// Replaces the text of the document as one change that can be undone; only the lines that differ change.
    ///
    /// @param text the new text; lines are separated by `\n`
    record Replace(String text) implements CommandResult {

        /// Checks the value.
        ///
        /// @param text the new text
        public Replace {
            Objects.requireNonNull(text, "text");
        }
    }

    /// Puts a text on the clipboard and leaves the document as it is.
    ///
    /// @param text the text for the clipboard
    record Copy(String text) implements CommandResult {

        /// Checks the value.
        ///
        /// @param text the text for the clipboard
        public Copy {
            Objects.requireNonNull(text, "text");
        }
    }
}
