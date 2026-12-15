package name.ulbricht.albedo.core.search;

import java.nio.file.Path;
import java.util.List;
import java.util.Objects;

/// The matches of a search in one file.
///
/// @param file the file, absolute and normalized
/// @param unsaved `true` if the text searched is that of an open document with unsaved changes
/// @param lines the lines with matches, in their order; never empty
public record FileMatches(Path file, boolean unsaved, List<LineMatches> lines) {

    /// Checks the components.
    public FileMatches {
        Objects.requireNonNull(file, "file");
        lines = List.copyOf(lines);
        if (lines.isEmpty()) {
            throw new IllegalArgumentException("No lines");
        }
    }

    /// Counts the matches.
    ///
    /// @return the number of matches in all lines
    public int count() {
        return this.lines.stream().mapToInt(line -> line.matches().size()).sum();
    }
}
