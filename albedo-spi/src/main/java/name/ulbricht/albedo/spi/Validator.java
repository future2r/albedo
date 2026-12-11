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
}
