package name.ulbricht.albedo.spi;

import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.function.BiFunction;
import java.util.function.Predicate;

/// How the lines of a language are indented: a new line starts with the indentation of the line before, one level
/// deeper after a line that opens a block. A language whose indentation depends on more than the line before may find
/// the indentation of a new line itself.
///
/// The user, an EditorConfig file or the settings may prescribe another unit, which then comes first; a fixed unit,
/// such as the tab that separates the fields of a table, stays whatever they prescribe.
///
/// @param unit the text of one level, such as four spaces or a tab
/// @param opens tells whether the line after a given line goes one level deeper; it receives the line without the
///     text after the caret
/// @param fixed whether the unit stays when another one is prescribed
/// @param next finds the indentation of the line that Enter starts from the text up to the caret and the unit of one
///     level in use, if the language does that itself; then `opens` is not asked. A result that is not only spaces
///     and tabs is ignored
public record IndentRule(String unit, Predicate<String> opens, boolean fixed,
        Optional<BiFunction<String, String, String>> next) {

    /// Checks the rule.
    ///
    /// @param unit the text of one level; spaces or tabs only, not empty
    /// @param opens tells whether a line opens a block
    /// @param fixed whether the unit stays when another one is prescribed
    /// @param next finds the indentation of a new line, if the language does that itself
    public IndentRule {
        Objects.requireNonNull(opens);
        Objects.requireNonNull(next);
        if (unit.isEmpty() || !unit.isBlank() || unit.contains("\n")) {
            throw new IllegalArgumentException("An indentation unit consists of spaces or tabs");
        }
    }

    /// Creates a rule that does not find the indentation of a new line itself.
    ///
    /// @param unit the text of one level; spaces or tabs only, not empty
    /// @param opens tells whether a line opens a block
    /// @param fixed whether the unit stays when another one is prescribed
    public IndentRule(final String unit, final Predicate<String> opens, final boolean fixed) {
        this(unit, opens, fixed, Optional.empty());
    }

    /// Creates a rule whose unit gives way to a prescribed one, as rules were before they could be fixed.
    ///
    /// @param unit the text of one level; spaces or tabs only, not empty
    /// @param opens tells whether a line opens a block
    public IndentRule(final String unit, final Predicate<String> opens) {
        this(unit, opens, false);
    }

    /// Returns a rule under which a new line always keeps the indentation of the line before.
    ///
    /// @param unit the text of one level, for indenting lines by hand
    /// @return the rule
    public static IndentRule keep(final String unit) {
        return new IndentRule(unit, _ -> false);
    }

    /// Returns a rule under which a new line keeps the indentation of the line before and the unit stays whatever the
    /// user, an EditorConfig file or the settings prescribe, for a format in which the unit is part of the content,
    /// such as the tab between the fields of a table.
    ///
    /// @param unit the text that Tab inserts
    /// @return the rule
    public static IndentRule fixed(final String unit) {
        return new IndentRule(unit, _ -> false, true);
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

    /// Returns this rule with a function that finds the indentation of a new line from the text up to the caret.
    ///
    /// @param next the function; it receives the text up to the caret, lines separated by `\n`, and the unit of one
    ///     level in use, the user's choice if there is one, and returns the indentation of the new line
    /// @return the rule
    public IndentRule withNext(final BiFunction<String, String, String> next) {
        return new IndentRule(this.unit, this.opens, this.fixed, Optional.of(next));
    }
}
