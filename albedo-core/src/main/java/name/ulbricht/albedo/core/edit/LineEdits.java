package name.ulbricht.albedo.core.edit;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

/// Changes whole lines: duplicates, moves and deletes the lines of a selection. Each change replaces a range of
/// lines by others, so the editor applies it as one edit that can be undone.
public final class LineEdits {

    private LineEdits() {
    }

    /// Duplicates lines: their copy goes below them, and the selection moves to the copy.
    ///
    /// @param lines the lines of the text
    /// @param first the index of the first selected line
    /// @param last the index of the last selected line
    /// @return the change
    public static Change duplicate(final List<String> lines, final int first, final int last) {
        check(lines, first, last);
        final var block = lines.subList(first, last + 1);
        final var replacement = new ArrayList<String>(block);
        replacement.addAll(block);
        return new Change(first, last, replacement, block.size());
    }

    /// Moves lines one line up or down, past the line next to them.
    ///
    /// @param lines the lines of the text
    /// @param first the index of the first selected line
    /// @param last the index of the last selected line
    /// @param up `true` to move them up
    /// @return the change, empty if there is no line above or below them
    public static Optional<Change> move(final List<String> lines, final int first, final int last,
            final boolean up) {
        check(lines, first, last);
        if (up ? first == 0 : last == lines.size() - 1) {
            return Optional.empty();
        }
        final var block = lines.subList(first, last + 1);
        final var replacement = new ArrayList<String>(block.size() + 1);
        if (up) {
            replacement.addAll(block);
            replacement.add(lines.get(first - 1));
            return Optional.of(new Change(first - 1, last, replacement, -1));
        }
        replacement.add(lines.get(last + 1));
        replacement.addAll(block);
        return Optional.of(new Change(first, last + 1, replacement, 1));
    }

    /// Deletes lines with their line separator. The line below them takes their place, or the line above when
    /// they are the last ones; deleting every line leaves one empty line.
    ///
    /// @param lines the lines of the text
    /// @param first the index of the first selected line
    /// @param last the index of the last selected line
    /// @return the change; its [Change#shift()] is 0, and the caret goes to the line `first` or the last line,
    ///     whichever is smaller
    public static Change delete(final List<String> lines, final int first, final int last) {
        check(lines, first, last);
        if (last < lines.size() - 1) {
            return new Change(first, last + 1, List.of(lines.get(last + 1)), 0);
        }
        if (first > 0) {
            return new Change(first - 1, last, List.of(lines.get(first - 1)), 0);
        }
        return new Change(first, last, List.of(""), 0);
    }

    private static void check(final List<String> lines, final int first, final int last) {
        Objects.checkIndex(first, lines.size());
        Objects.checkIndex(last, lines.size());
        if (first > last) {
            throw new IllegalArgumentException("First line " + first + " after last line " + last);
        }
    }

    /// A change of whole lines.
    ///
    /// @param first the index of the first line that is replaced
    /// @param last the index of the last line that is replaced
    /// @param lines the lines that replace them
    /// @param shift how many lines the selection moves down; negative moves it up
    public record Change(int first, int last, List<String> lines, int shift) {

        /// Checks the change.
        ///
        /// @param first the index of the first replaced line; not negative
        /// @param last the index of the last replaced line; not before `first`
        /// @param lines the new lines; at least one
        /// @param shift how many lines the selection moves down
        public Change {
            if (first < 0 || last < first) {
                throw new IllegalArgumentException("Invalid lines " + first + " to " + last);
            }
            lines = List.copyOf(lines);
            if (lines.isEmpty()) {
                throw new IllegalArgumentException("A change keeps at least one line");
            }
        }
    }
}
