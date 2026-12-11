package name.ulbricht.albedo.spi;

import java.util.Objects;
import java.util.function.UnaryOperator;

/// A command of a language that changes a whole text, such as converting characters to escapes. It runs in the
/// background; the result replaces the text as one change that can be undone.
///
/// @param id the identifier, stable within the language: lower case letters, digits and hyphens
/// @param displayName the label of the menu item, localized for the default locale
/// @param transform the change, from the whole text to the new one; lines are separated by `\n`
public record LanguageCommand(String id, String displayName, UnaryOperator<String> transform) {

    /// Checks the values.
    ///
    /// @param id the identifier
    /// @param displayName the label of the menu item
    /// @param transform the change
    public LanguageCommand {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(displayName, "displayName");
        Objects.requireNonNull(transform, "transform");
    }
}
