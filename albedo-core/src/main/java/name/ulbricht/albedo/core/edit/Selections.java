package name.ulbricht.albedo.core.edit;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.function.IntFunction;

import name.ulbricht.albedo.spi.EditingRules.BracketPair;
import name.ulbricht.albedo.spi.Token;

/// Grows a selection along the structure of the text: to the word, to the token, to the content of the enclosing
/// brackets, to the brackets with their content, outward bracket by bracket, to whole lines and to all.
public final class Selections {

    private Selections() {
    }

    /// Returns the next larger selection: the smallest of the ranges above that encloses the selection and is
    /// larger than it.
    ///
    /// @param lines returns a line of the text
    /// @param count the number of lines, at least one
    /// @param selection the selection
    /// @param tokens returns the tokens of a line, as far as they are known; an empty list if they are not
    /// @param pairs the bracket pairs of the language
    /// @param counts tells whether a bracket at a line and column counts; brackets in strings and comments do not
    /// @return the larger selection, empty if the selection holds all of the text already
    public static Optional<Range> expand(final IntFunction<String> lines, final int count, final Range selection,
            final IntFunction<List<Token>> tokens, final List<BracketPair> pairs, final Brackets.Position counts) {
        final var candidates = new ArrayList<Range>();
        word(lines, selection).ifPresent(candidates::add);
        token(tokens, selection).ifPresent(candidates::add);
        brackets(lines, count, selection, pairs, counts).ifPresent(candidates::add);
        candidates.add(new Range(selection.startLine(), 0, selection.endLine(),
                lines.apply(selection.endLine()).length()));
        candidates.add(new Range(0, 0, count - 1, lines.apply(count - 1).length()));
        return candidates.stream().filter(range -> range.encloses(selection) && !range.equals(selection))
                .min(Comparator.comparingInt(Range::startLine).thenComparingInt(Range::startColumn).reversed()
                        .thenComparingInt(Range::endLine).thenComparingInt(Range::endColumn));
    }

    /// The word around an empty selection, or around a selection that holds only characters of a word.
    private static Optional<Range> word(final IntFunction<String> lines, final Range selection) {
        if (selection.startLine() != selection.endLine()) {
            return Optional.empty();
        }
        final var text = lines.apply(selection.startLine());
        for (var at = selection.startColumn(); at < selection.endColumn(); at++) {
            if (!isWordCharacter(text.charAt(at))) {
                return Optional.empty();
            }
        }
        var start = selection.startColumn();
        while (start > 0 && isWordCharacter(text.charAt(start - 1))) {
            start--;
        }
        var end = selection.endColumn();
        while (end < text.length() && isWordCharacter(text.charAt(end))) {
            end++;
        }
        return Optional.of(new Range(selection.startLine(), start, selection.endLine(), end));
    }

    private static boolean isWordCharacter(final char character) {
        return Character.isLetterOrDigit(character) || character == '_';
    }

    /// The token that holds the selection, if it lies in one line; for a caret, the token of the character after it.
    private static Optional<Range> token(final IntFunction<List<Token>> tokens, final Range selection) {
        if (selection.startLine() != selection.endLine()) {
            return Optional.empty();
        }
        final var line = selection.startLine();
        final var caret = selection.startColumn() == selection.endColumn();
        return tokens.apply(line).stream()
                .filter(token -> token.start() <= selection.startColumn() && (caret
                        ? token.end() > selection.endColumn() : token.end() >= selection.endColumn()))
                .findFirst().map(token -> new Range(line, token.start(), line, token.end()));
    }

    /// The content of the innermost brackets that enclose the selection and are larger than it, or else the
    /// brackets with their content.
    private static Optional<Range> brackets(final IntFunction<String> lines, final int count, final Range selection,
            final List<BracketPair> pairs, final Brackets.Position counts) {
        var line = selection.startLine();
        var column = selection.startColumn();
        while (true) {
            final var found = Brackets.enclosing(lines, count, pairs, line, column, counts);
            if (found.isEmpty()) {
                return Optional.empty();
            }
            final var pair = found.get();
            final var inner = new Range(pair.line(), pair.column() + 1, pair.partnerLine(), pair.partnerColumn());
            if (inner.encloses(selection) && !inner.equals(selection)) {
                return Optional.of(inner);
            }
            final var outer = new Range(pair.line(), pair.column(), pair.partnerLine(), pair.partnerColumn() + 1);
            if (outer.encloses(selection) && !outer.equals(selection)) {
                return Optional.of(outer);
            }
            line = pair.line();
            column = pair.column();
        }
    }

    /// A range of the text from a start to an end, the start not after the end.
    ///
    /// @param startLine the line of the start
    /// @param startColumn the column of the start
    /// @param endLine the line of the end
    /// @param endColumn the column of the end, after the last character of the range
    public record Range(int startLine, int startColumn, int endLine, int endColumn) {

        /// Checks that the start is not after the end.
        public Range {
            if (startLine < 0 || startColumn < 0 || endColumn < 0
                    || compare(startLine, startColumn, endLine, endColumn) > 0) {
                throw new IllegalArgumentException("Not a range: " + startLine + ':' + startColumn + '-' + endLine
                        + ':' + endColumn);
            }
        }

        /// Tells whether this range holds another one.
        ///
        /// @param other the other range
        /// @return `true` if it starts not after the other one and ends not before it
        public boolean encloses(final Range other) {
            return compare(this.startLine, this.startColumn, other.startLine, other.startColumn) <= 0
                    && compare(this.endLine, this.endColumn, other.endLine, other.endColumn) >= 0;
        }

        private static int compare(final int line, final int column, final int otherLine, final int otherColumn) {
            return line != otherLine ? Integer.compare(line, otherLine) : Integer.compare(column, otherColumn);
        }
    }
}
