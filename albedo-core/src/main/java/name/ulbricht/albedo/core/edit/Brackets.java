package name.ulbricht.albedo.core.edit;

import java.util.List;
import java.util.Optional;
import java.util.function.IntFunction;

import name.ulbricht.albedo.spi.EditingRules.BracketPair;

/// Finds the bracket that belongs to a bracket at the caret, counting the brackets of the same pair in between.
public final class Brackets {

    /// How many lines are searched at most, so a bracket without partner does not make the editor slow.
    public static final int MAX_LINES = 5000;

    private Brackets() {
    }

    /// Finds the partner of the bracket just before the caret, or else of the bracket at the caret.
    ///
    /// @param lines returns a line of the text
    /// @param count the number of lines
    /// @param pairs the bracket pairs of the language
    /// @param line the line of the caret
    /// @param column the column of the caret
    /// @param counts tells whether a bracket at a line and column counts; brackets in strings and comments do not
    /// @return the two brackets, empty if there is no bracket at the caret or it has no partner
    public static Optional<Pair> match(final IntFunction<String> lines, final int count, final List<BracketPair> pairs,
            final int line, final int column, final Position counts) {
        if (pairs.isEmpty() || line < 0 || line >= count) {
            return Optional.empty();
        }
        final var scanner = new Scanner(lines, count, counts);
        final var text = lines.apply(line);
        for (final var at : new int[] {column - 1, column}) {
            if (at >= 0 && at < text.length() && counts.test(line, at)) {
                final var found = scanner.partner(pairs, line, at, text.charAt(at));
                if (found.isPresent()) {
                    return found;
                }
            }
        }
        return Optional.empty();
    }

    /// Finds the innermost pair of brackets that encloses a place: the nearest opening bracket before it that is
    /// not closed before it and has a partner, and that partner.
    ///
    /// @param lines returns a line of the text
    /// @param count the number of lines
    /// @param pairs the bracket pairs of the language
    /// @param line the line of the place
    /// @param column the column of the place, between two characters
    /// @param counts tells whether a bracket at a line and column counts; brackets in strings and comments do not
    /// @return the opening bracket and its partner, empty if no bracket encloses the place
    public static Optional<Pair> enclosing(final IntFunction<String> lines, final int count,
            final List<BracketPair> pairs, final int line, final int column, final Position counts) {
        if (pairs.isEmpty() || line < 0 || line >= count) {
            return Optional.empty();
        }
        final var scanner = new Scanner(lines, count, counts);
        final var depths = new int[pairs.size()];
        for (var index = line; index >= Math.max(0, line - MAX_LINES); index--) {
            final var text = lines.apply(index);
            for (var at = (index == line ? Math.min(column, text.length()) : text.length()) - 1; at >= 0; at--) {
                final var character = text.charAt(at);
                for (var which = 0; which < depths.length; which++) {
                    final var pair = pairs.get(which);
                    if (character == pair.close() && counts.test(index, at)) {
                        depths[which]++;
                    } else if (character == pair.open() && counts.test(index, at)) {
                        if (depths[which] == 0) {
                            final var found = scanner.forwards(pair, index, at);
                            // a bracket without partner yet, while the user types, encloses nothing
                            if (found.isPresent()) {
                                return found;
                            }
                        } else {
                            depths[which]--;
                        }
                    }
                }
            }
        }
        return Optional.empty();
    }

    /// Looks for the partner of a bracket in the lines of a text.
    private record Scanner(IntFunction<String> lines, int count, Position counts) {

        Optional<Pair> partner(final List<BracketPair> pairs, final int line, final int column,
                final char bracket) {
            for (final var pair : pairs) {
                if (bracket == pair.open()) {
                    return forwards(pair, line, column);
                }
                if (bracket == pair.close()) {
                    return scan(pair.close(), pair.open(), -1, line, column);
                }
            }
            return Optional.empty();
        }

        Optional<Pair> forwards(final BracketPair pair, final int line, final int column) {
            return scan(pair.open(), pair.close(), 1, line, column);
        }

        // goes on from a bracket character by character, step 1 forwards or -1 backwards, to the other bracket
        private Optional<Pair> scan(final char same, final char other, final int step, final int line,
                final int column) {
            var depth = 0;
            for (var distance = 0; distance <= MAX_LINES; distance++) {
                final var index = line + step * distance;
                if (index < 0 || index >= this.count) {
                    break;
                }
                final var text = this.lines.apply(index);
                final var firstOfLine = step > 0 ? 0 : text.length() - 1;
                for (var at = index == line ? column + step : firstOfLine; at >= 0 && at < text.length(); at += step) {
                    final var character = text.charAt(at);
                    if (character != same && character != other || !this.counts.test(index, at)) {
                        continue;
                    }
                    if (character == same) {
                        depth++;
                    } else if (depth == 0) {
                        return Optional.of(new Pair(line, column, index, at));
                    } else {
                        depth--;
                    }
                }
            }
            return Optional.empty();
        }
    }

    /// Tells whether a character counts as a bracket.
    @FunctionalInterface
    public interface Position {

        /// Every character counts.
        Position ALL = (_, _) -> true;

        /// Tells whether the character at a position counts as a bracket.
        ///
        /// @param line the index of the line
        /// @param column the index of the character in the line
        /// @return `true` if it counts
        boolean test(int line, int column);
    }

    /// A bracket and its partner.
    ///
    /// @param line the line of the bracket at the caret
    /// @param column its column
    /// @param partnerLine the line of its partner
    /// @param partnerColumn the column of its partner
    public record Pair(int line, int column, int partnerLine, int partnerColumn) {
    }
}
