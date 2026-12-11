package name.ulbricht.albedo.spi;

import java.util.List;
import java.util.Objects;

/// The tokens of one line and the state in which the next line starts.
///
/// @param tokens the tokens, in the order of the line and without overlaps; characters between them are plain
/// @param next the state at the start of the next line
public record LineResult(List<Token> tokens, Highlighter.State next) {

    /// Copies the tokens.
    ///
    /// @param tokens the tokens, in the order of the line and without overlaps
    /// @param next the state at the start of the next line
    public LineResult {
        tokens = List.copyOf(tokens);
        Objects.requireNonNull(next, "next");
    }
}
