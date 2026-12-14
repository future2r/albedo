package name.ulbricht.albedo.spi;

import java.util.List;

/// Checks a whole text for problems. It runs in the background, while the user may keep typing.
@FunctionalInterface
public interface Validator {

    /// Checks a text.
    ///
    /// @param text the text; lines are separated by `\n`
    /// @return the problems, ordered by their offset; empty if there are none
    List<Diagnostic> validate(String text);

    /// Checks a text that may be compared with other files in its folder, such as the other files of a bundle. The
    /// application calls this method; by default it ignores the context and calls [#validate(String)].
    ///
    /// @param text the text; lines are separated by `\n`
    /// @param context the file of the text and its siblings
    /// @return the problems, ordered by their offset; empty if there are none
    default List<Diagnostic> validate(final String text, final ValidationContext context) {
        return validate(text);
    }
}
