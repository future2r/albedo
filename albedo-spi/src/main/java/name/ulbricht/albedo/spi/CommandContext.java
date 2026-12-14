package name.ulbricht.albedo.spi;

import java.util.Objects;

/// What a [LanguageCommand] sees of a document: its whole text, the caret and the selection.
///
/// @param text the whole text; lines are separated by `\n`
/// @param caret the index of the character before which the caret stands
/// @param selectionStart the index of the first selected character; the caret if nothing is selected
/// @param selectionEnd the index after the last selected character; the caret if nothing is selected
public record CommandContext(String text, int caret, int selectionStart, int selectionEnd) {

    /// Checks the values.
    ///
    /// @param text the whole text
    /// @param caret the index of the caret
    /// @param selectionStart the start of the selection
    /// @param selectionEnd the end of the selection
    /// @throws IllegalArgumentException if an index lies outside of the text or the selection ends before it starts
    public CommandContext {
        Objects.requireNonNull(text, "text");
        if (selectionStart < 0 || selectionStart > selectionEnd || selectionEnd > text.length()) {
            throw new IllegalArgumentException("Invalid selection: " + selectionStart + "-" + selectionEnd);
        }
        if (caret < 0 || caret > text.length()) {
            throw new IllegalArgumentException("Invalid caret: " + caret);
        }
    }

    /// Creates the context of a text without a selection.
    ///
    /// @param text the whole text
    /// @param caret the index of the caret
    /// @return the context
    public static CommandContext at(final String text, final int caret) {
        return new CommandContext(text, caret, caret, caret);
    }
}
