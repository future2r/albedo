package name.ulbricht.albedo.spi;

import java.util.List;

/// The structure of a text that an [Outliner] found.
///
/// @param roots the parts at the top, ordered by their start
/// @param complete `false` if parts are missing, because the text has an error or is too large
public record Outline(List<Symbol> roots, boolean complete) {

    /// How many parts the application shows at most; an outliner may stop there and say that parts are missing.
    public static final int MAX_SYMBOLS = 20_000;

    /// An outline without any part.
    public static final Outline EMPTY = new Outline(List.of(), true);

    /// Copies the parts.
    ///
    /// @param roots the parts at the top
    /// @param complete whether no part is missing
    public Outline {
        roots = List.copyOf(roots);
    }
}
