package name.ulbricht.albedo.core.edit;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.Supplier;

import name.ulbricht.albedo.core.language.PluginCalls;
import name.ulbricht.albedo.spi.EditingRules;

/// Indents lines: a new line, lines moved by one level, and a closing bracket that moves its line back.
public final class Indentation {

    private Indentation() {
    }

    /// Returns what Enter inserts: a line break and the indentation of the line, one level deeper after a line that
    /// opens a block. Between two brackets of a pair the closing one goes to a line of its own below.
    ///
    /// @param before the line up to the caret
    /// @param after the line after the caret
    /// @param rules the rules of the language
    /// @return the text to insert and where the caret goes in it
    public static Insertion newLine(final String before, final String after, final EditingRules rules) {
        return newLine(before, after, () -> before, rules);
    }

    /// Returns what Enter inserts, as [#newLine(String, String, EditingRules)] does, but lets a language that finds
    /// the indentation of a new line itself see the text up to the caret.
    ///
    /// @param before the line up to the caret
    /// @param after the line after the caret
    /// @param head the text up to the caret, asked for only if the language finds the indentation itself
    /// @param rules the rules of the language
    /// @return the text to insert and where the caret goes in it
    public static Insertion newLine(final String before, final String after, final Supplier<String> head,
            final EditingRules rules) {
        final var indent = before.substring(0, indentation(before));
        final var rule = rules.indent();
        // a language that fails or answers with more than white space leaves it to opens
        final var found = rule.next().flatMap(next -> PluginCalls.call(next, "next",
                () -> Optional.ofNullable(next.apply(head.get(), rule.unit())), Optional.<String>empty()))
                .filter(next -> next.chars().allMatch(character -> character == ' ' || character == '\t'));
        if (found.isEmpty()) {
            final var opens = rule.opens();
            if (!PluginCalls.call(opens, "opens", () -> opens.test(before), false)) {
                final var text = "\n" + indent;
                return new Insertion(text, text.length());
            }
        } else if (found.get().length() <= indent.length()) {
            final var text = "\n" + found.get();
            return new Insertion(text, text.length());
        }
        final var inner = found.orElse(indent + rule.unit());
        final var end = before.stripTrailing();
        final var next = after.stripLeading();
        final var closes = !end.isEmpty() && !next.isEmpty() && rules.brackets().stream()
                .anyMatch(pair -> pair.open() == end.charAt(end.length() - 1) && pair.close() == next.charAt(0));
        if (closes) {
            return new Insertion("\n" + inner + "\n" + indent, 1 + inner.length());
        }
        final var text = "\n" + inner;
        return new Insertion(text, text.length());
    }

    /// Moves lines one level deeper or back; blank lines stay as they are.
    ///
    /// @param lines the lines
    /// @param unit the text of one level
    /// @param back `true` to move them back
    /// @return the new lines
    public static List<String> shift(final List<String> lines, final String unit, final boolean back) {
        final var result = new ArrayList<String>(lines.size());
        for (final var line : lines) {
            if (line.isBlank()) {
                result.add(line);
            } else if (!back) {
                result.add(unit + line);
            } else {
                result.add(line.substring(outdent(line, unit)));
            }
        }
        return result;
    }

    /// Returns the line start when a closing bracket is typed into a line that holds only indentation so far: it
    /// moves one level back.
    ///
    /// @param before the line up to the caret
    /// @param typed the typed character
    /// @param rules the rules of the language
    /// @return the new line up to the caret without the typed character, empty if nothing moves
    public static Optional<String> closing(final String before, final char typed, final EditingRules rules) {
        if (before.isEmpty() || !before.isBlank()
                || rules.brackets().stream().noneMatch(pair -> pair.close() == typed)) {
            return Optional.empty();
        }
        return Optional.of(before.substring(outdent(before, rules.indent().unit())));
    }

    /// Returns how many characters of the indentation make up one level at the start of a line.
    private static int outdent(final String line, final String unit) {
        if (line.startsWith(unit)) {
            return unit.length();
        }
        if (line.startsWith("\t")) {
            return 1;
        }
        var at = 0;
        while (at < unit.length() && at < line.length() && line.charAt(at) == ' ') {
            at++;
        }
        return at;
    }

    /// Returns the length of the indentation of a line.
    ///
    /// @param line the line
    /// @return the number of spaces and tabs at its start
    public static int indentation(final String line) {
        var at = 0;
        while (at < line.length() && (line.charAt(at) == ' ' || line.charAt(at) == '\t')) {
            at++;
        }
        return at;
    }

    /// Text to insert and where the caret goes.
    ///
    /// @param text the text
    /// @param caret the place of the caret in the text
    public record Insertion(String text, int caret) {
    }
}
