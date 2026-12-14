package name.ulbricht.albedo.core.edit;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/// Cleans up white space before a text is saved: white space at the end of lines, and the line separator at the end
/// of the text.
public final class Whitespace {

    private Whitespace() {
    }

    /// Returns the lines as they are saved.
    ///
    /// @param lines the lines of the text; a text that ends with a line separator has an empty last line
    /// @param trim `true` to remove white space at the end of every line
    /// @param finalNewline `true` to end a text that is not empty with a line separator, `false` to remove the line
    ///     separators at its end, empty to leave the end as it is
    /// @return the cleaned lines; equal to the given ones if nothing changes
    public static List<String> cleanUp(final List<String> lines, final boolean trim,
            final Optional<Boolean> finalNewline) {
        final var result = new ArrayList<String>(lines.size() + 1);
        for (final var line : lines) {
            result.add(trim ? line.stripTrailing() : line);
        }
        if (finalNewline.orElse(false) && !result.isEmpty() && !result.getLast().isEmpty()) {
            result.add("");
        }
        if (!finalNewline.orElse(true)) {
            while (result.size() > 1 && result.getLast().isEmpty()) {
                result.removeLast();
            }
        }
        return result;
    }
}
