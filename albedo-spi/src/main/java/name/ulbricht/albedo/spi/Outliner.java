package name.ulbricht.albedo.spi;

import java.util.List;
import java.util.stream.Collectors;

/// Finds the structure of a text, for the structure view and to go to a part by its name. It runs in the background,
/// while the user may keep typing, so the text may have errors: the outliner should then find as much as it can and
/// say that the outline is not complete.
@FunctionalInterface
public interface Outliner {

    /// Finds the structure of a text.
    ///
    /// @param text the text; lines are separated by `\n`
    /// @return the structure
    Outline outline(String text);

    /// Writes the path of a part the way the format writes it, to tell parts with the same name apart.
    ///
    /// @param chain the part and the parts around it, from the top down to the part itself; not empty
    /// @return the path; by default the names joined with ` › `
    default String path(final List<Symbol> chain) {
        return chain.stream().map(Symbol::name).collect(Collectors.joining(" › "));
    }
}
