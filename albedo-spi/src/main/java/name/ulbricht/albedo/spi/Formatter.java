package name.ulbricht.albedo.spi;

import java.util.List;

/// Rewrites a whole text in the layout of its format. It runs in the background; the result replaces the
/// text as one change that can be undone.
public interface Formatter {

    /// Returns the choices the user can make about formatting.
    ///
    /// @return the options, in the order they are shown; none by default
    default List<FormatOption<?>> options() {
        return List.of();
    }

    /// Formats a text.
    ///
    /// @param text the text; lines are separated by `\n`
    /// @param settings the values of the options
    /// @return the formatted text, with lines separated by `\n`
    /// @throws FormatException if the text cannot be formatted
    String format(String text, FormatSettings settings) throws FormatException;
}
