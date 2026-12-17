package name.ulbricht.albedo.core.edit;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.Supplier;

import name.ulbricht.albedo.core.language.PluginCalls;
import name.ulbricht.albedo.spi.Continuer.Continuation;
import name.ulbricht.albedo.spi.EditingRules;

/// Indents lines: a new line, lines moved by one level, and a closing bracket that moves its line back.
public final class Indentation {

    private Indentation() {
    }

    /// Returns what Enter inserts: a line break and the indentation of the line, one level deeper after a line that
    /// opens a block. Between two brackets of a pair the closing one goes to a line of its own below. A continuer of
    /// the language comes next, unless the caret stands between such a pair or in a line of literal code: it may begin
    /// the new line with a marker, or replace the line up to the caret. A language that finds the indentation of a new
    /// line itself sees the text up to the caret.
    ///
    /// @param before the line up to the caret
    /// @param after the line after the caret
    /// @param head the text up to the caret, asked for only if the language finds the indentation itself
    /// @param rules the rules of the language
    /// @param literal `true` if the line is literal code, such as a line of a code block within text
    /// @return the text to insert and where the caret goes in it
    public static Insertion newLine(final String before, final String after, final Supplier<String> head,
            final EditingRules rules, final boolean literal) {
        final var indent = before.substring(0, indentation(before));
        final var rule = rules.indent();
        // a language that fails or answers with more than white space leaves it to opens
        final var found = rule.next().flatMap(next -> PluginCalls.call(next, "next",
                () -> Optional.ofNullable(next.apply(head.get(), rule.unit())), Optional.<String>empty()))
                .filter(next -> next.chars().allMatch(character -> character == ' ' || character == '\t'));
        final boolean opening;
        if (found.isPresent()) {
            opening = found.get().length() > indent.length();
        } else {
            final var opens = rule.opens();
            opening = PluginCalls.call(opens, "opens", () -> opens.test(before), false);
        }
        final var inner = found.orElse(indent + rule.unit());
        final var end = before.stripTrailing();
        final var next = after.stripLeading();
        final var closes = opening && !end.isEmpty() && !next.isEmpty() && rules.brackets().stream()
                .anyMatch(pair -> pair.open() == end.charAt(end.length() - 1) && pair.close() == next.charAt(0));
        if (closes) {
            return new Insertion("\n" + inner + "\n" + indent, 1 + inner.length());
        }
        final var continued = literal ? Optional.<Continuation>empty()
                : rules.continuer().flatMap(continuer -> PluginCalls.call(continuer, "continuer",
                        () -> continuer.continueAfter(before, after), Optional.<Continuation>empty()));
        if (continued.isPresent()) {
            final var continuation = continued.get();
            final var text = continuation.replace() ? continuation.start() : "\n" + continuation.start();
            return new Insertion(text, text.length(), continuation.replace() ? before.length() : 0);
        }
        final var text = "\n" + found.orElse(opening ? inner : indent);
        return new Insertion(text, text.length());
    }

    /// Moves lines one level deeper or back; blank lines stay as they are. A line moves back by the text of one level,
    /// by a tab, or by the spaces at its start, at most as many as the level is wide.
    ///
    /// @param lines the lines
    /// @param unit the text of one level
    /// @param tabWidth the columns of a tab
    /// @param back `true` to move them back
    /// @return the new lines
    public static List<String> shift(final List<String> lines, final String unit, final int tabWidth,
            final boolean back) {
        final var result = new ArrayList<String>(lines.size());
        for (final var line : lines) {
            if (line.isBlank()) {
                result.add(line);
            } else if (!back) {
                result.add(unit + line);
            } else {
                result.add(line.substring(outdent(line, unit, tabWidth)));
            }
        }
        return result;
    }

    /// Returns the line start when a closing bracket is typed into a line that holds only indentation so far: it
    /// moves one level back, as [#shift(List, String, int, boolean)] moves it.
    ///
    /// @param before the line up to the caret
    /// @param typed the typed character
    /// @param rules the rules of the language
    /// @param tabWidth the columns of a tab
    /// @return the new line up to the caret without the typed character, empty if nothing moves
    public static Optional<String> closing(final String before, final char typed, final EditingRules rules,
            final int tabWidth) {
        if (before.isEmpty() || !before.isBlank()
                || rules.brackets().stream().noneMatch(pair -> pair.close() == typed)) {
            return Optional.empty();
        }
        return Optional.of(before.substring(outdent(before, rules.indent().unit(), tabWidth)));
    }

    /// Returns how many characters of the indentation make up one level at the start of a line.
    private static int outdent(final String line, final String unit, final int tabWidth) {
        if (line.startsWith(unit)) {
            return unit.length();
        }
        if (line.startsWith("\t")) {
            return 1;
        }
        final var width = unit.chars().map(character -> character == '\t' ? tabWidth : 1).sum();
        var at = 0;
        while (at < width && at < line.length() && line.charAt(at) == ' ') {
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
    /// @param removed how many characters before the caret the text replaces, 0 to only insert it
    public record Insertion(String text, int caret, int removed) {

        /// Creates an insertion that replaces nothing.
        ///
        /// @param text the text
        /// @param caret the place of the caret in the text
        public Insertion(final String text, final int caret) {
            this(text, caret, 0);
        }
    }
}
