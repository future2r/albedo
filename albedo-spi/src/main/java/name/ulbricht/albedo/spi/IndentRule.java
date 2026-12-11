package name.ulbricht.albedo.spi;

import java.util.List;
import java.util.Objects;
import java.util.function.Predicate;

/// How the lines of a language are indented: a new line starts with the indentation of the line before, one level
/// deeper after a line that opens a block.
///
/// @param unit the text of one level, such as four spaces or a tab
/// @param opens tells whether the line after a given line goes one level deeper; it receives the line without the
///     text after the caret
public record IndentRule(String unit, Predicate<String> opens) {

    /// Checks the rule.
    ///
    /// @param unit the text of one level; spaces or tabs only, not empty
    /// @param opens tells whether a line opens a block
    public IndentRule {
        Objects.requireNonNull(opens);
        if (unit.isEmpty() || !unit.isBlank() || unit.contains("\n")) {
            throw new IllegalArgumentException("An indentation unit consists of spaces or tabs");
        }
    }

    /// Returns a rule under which a new line always keeps the indentation of the line before.
    ///
    /// @param unit the text of one level, for indenting lines by hand
    /// @return the rule
    public static IndentRule keep(final String unit) {
        return new IndentRule(unit, _ -> false);
    }

    /// Returns a rule under which the line after a line that ends with an opening bracket goes one level deeper.
    ///
    /// @param unit the text of one level
    /// @param brackets the bracket pairs
    /// @return the rule
    public static IndentRule afterOpening(final String unit, final List<EditingRules.BracketPair> brackets) {
        final var pairs = List.copyOf(brackets);
        return new IndentRule(unit, line -> {
            final var end = line.stripTrailing();
            return !end.isEmpty() && pairs.stream().anyMatch(pair -> pair.open() == end.charAt(end.length() - 1));
        });
    }
}
