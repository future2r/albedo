package name.ulbricht.albedo.spi;

import java.util.Objects;
import java.util.function.UnaryOperator;

/// A command of a language, listed in the Code menu, such as converting characters to escapes. It runs in the
/// background with the text, the caret and the selection of the document; it may replace the text, as one change
/// that can be undone, or put a text on the clipboard.
///
/// @param id the identifier, stable within the language: lower case letters, digits and hyphens
/// @param displayName the label of the menu item, localized for the default locale
/// @param action what the command does
public record LanguageCommand(String id, String displayName, CommandAction action) {

    /// Checks the values.
    ///
    /// @param id the identifier
    /// @param displayName the label of the menu item
    /// @param action what the command does
    public LanguageCommand {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(displayName, "displayName");
        Objects.requireNonNull(action, "action");
    }

    /// Creates a command that changes the whole text and needs neither the caret nor the selection.
    ///
    /// @param id the identifier
    /// @param displayName the label of the menu item
    /// @param transform the change, from the whole text to the new one; lines are separated by `\n`
    /// @return the command
    public static LanguageCommand replacing(final String id, final String displayName,
            final UnaryOperator<String> transform) {
        Objects.requireNonNull(transform, "transform");
        return new LanguageCommand(id, displayName,
                context -> new CommandResult.Replace(transform.apply(context.text())));
    }
}
