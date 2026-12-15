package name.ulbricht.albedo.core.search;

import java.util.List;
import java.util.Objects;

import name.ulbricht.albedo.core.edit.Search.Match;

/// The matches of a search in one line of a file.
///
/// @param line the index of the line, counted from 0
/// @param text the text of the line
/// @param matches the matches in the line, in their order; never empty, each with this line
public record LineMatches(int line, String text, List<Match> matches) {

    /// Checks the components.
    public LineMatches {
        Objects.requireNonNull(text, "text");
        matches = List.copyOf(matches);
        if (matches.isEmpty()) {
            throw new IllegalArgumentException("No matches");
        }
    }
}
