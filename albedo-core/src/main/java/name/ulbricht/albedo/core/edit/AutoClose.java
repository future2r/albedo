package name.ulbricht.albedo.core.edit;

import java.util.Optional;
import java.util.function.IntFunction;

import name.ulbricht.albedo.core.language.PluginCalls;
import name.ulbricht.albedo.spi.Completer;
import name.ulbricht.albedo.spi.EditingRules;

/// Closes brackets and quotes as they are typed and completes what a language completes: an opening bracket or a
/// quote gets its partner after the caret, the partner is typed over, Backspace between an empty pair deletes both,
/// and a selection is enclosed.
///
/// The editor keeps the partners it inserted and that still follow the caret as [Closers]: only those are typed
/// over, so a bracket the user typed on purpose stays.
public final class AutoClose {

    // what may follow the caret for a bracket or a quote to be closed, besides white space and closing brackets
    private static final String CLOSES_BEFORE = ",;:.=>/";

    private AutoClose() {
    }

    /// Returns the partner of an opening bracket or a quote.
    ///
    /// @param typed the typed character
    /// @param rules the rules of the language
    /// @return the closing bracket, the quote itself, or empty if the character opens nothing
    public static Optional<Character> partner(final char typed, final EditingRules rules) {
        if (rules.quotes().contains(typed)) {
            return Optional.of(typed);
        }
        return rules.brackets().stream().filter(pair -> pair.open() == typed).findFirst()
                .map(EditingRules.BracketPair::close);
    }

    /// Returns what typing a character does: type over a partner the editor inserted, or insert an opening bracket
    /// or a quote together with its partner. A partner is inserted only where code goes on, not in a string or a
    /// comment, and only before white space, the end of the line, a closing bracket or one of `,;:.=>/`; a quote is
    /// not closed right after a letter or a digit, as in `don't`, nor where the quotes of the language say it is not.
    ///
    /// @param before the line up to the caret
    /// @param after the line after the caret
    /// @param typed the typed character
    /// @param rules the rules of the language
    /// @param code whether the caret is in code, not in a string or a comment
    /// @param closers the partners the editor inserted that follow the caret
    /// @return the edit, or empty if the character is typed as usual
    public static Optional<Edit> typed(final String before, final String after, final char typed,
            final EditingRules rules, final boolean code, final String closers) {
        final var text = String.valueOf(typed);
        if (!closers.isEmpty() && closers.charAt(0) == typed && after.startsWith(text)) {
            return Optional.of(new Edit(1, text, 1, closers.substring(1)));
        }
        final var partner = partner(typed, rules);
        if (partner.isEmpty() || !code || !closesBefore(after, rules)) {
            return Optional.empty();
        }
        if (rules.quotes().contains(typed) && (!before.isEmpty()
                && Character.isLetterOrDigit(before.charAt(before.length() - 1)) || !quoteCloses(before, rules))) {
            return Optional.empty();
        }
        return Optional.of(new Edit(0, text + partner.get(), 1, partner.get() + closers));
    }

    /// Tells whether Backspace deletes a pair: the caret stands between an opening bracket or a quote and the
    /// partner the editor inserted for it.
    ///
    /// @param before the line up to the caret
    /// @param after the line after the caret
    /// @param rules the rules of the language
    /// @param closers the partners the editor inserted that follow the caret
    /// @return `true` if the character after the caret goes, too
    public static boolean deletesPair(final String before, final String after, final EditingRules rules,
            final String closers) {
        if (before.isEmpty() || closers.isEmpty() || !after.startsWith(closers)) {
            return false;
        }
        final var partner = partner(before.charAt(before.length() - 1), rules);
        return partner.isPresent() && partner.get() == closers.charAt(0);
    }

    /// Returns what the language completes after a character was typed, for the first completion whose trigger the
    /// line up to the caret ends with now. A trigger typed on a line that holds only indentation gives the line the
    /// indentation the completion asks for.
    ///
    /// @param lines the lines of the text by their index, without the typed character
    /// @param line the index of the line of the caret
    /// @param before the line up to the caret, without the typed character
    /// @param after the line after the caret
    /// @param typed the typed character
    /// @param rules the rules of the language
    /// @return the new line up to the caret and the completion, or empty if nothing is completed
    public static Optional<Completed> complete(final IntFunction<String> lines, final int line, final String before,
            final String after, final char typed, final EditingRules rules) {
        final var typedBefore = before + typed;
        final IntFunction<String> typedLines = index -> index == line ? typedBefore + after : lines.apply(index);
        for (final var completion : rules.completions()) {
            if (typedBefore.endsWith(completion.trigger())) {
                final var completer = completion.completer();
                final var result = PluginCalls.call(completer, "complete",
                        () -> completer.complete(typedLines, line, typedBefore.length()),
                        Optional.<Completer.Result>empty());
                if (result.filter(found -> !found.text().isEmpty()).isPresent()) {
                    final var start = typedBefore.substring(0, typedBefore.length() - completion.trigger().length());
                    final var lineStart = start.isBlank()
                            ? result.get().indentation().orElse(start) + completion.trigger() : typedBefore;
                    return Optional.of(new Completed(lineStart, result.get().text()));
                }
            }
        }
        return Optional.empty();
    }

    private static boolean quoteCloses(final String before, final EditingRules rules) {
        final var where = rules.quotes().where();
        return PluginCalls.call(where, "quotes", () -> where.test(before), false);
    }

    private static boolean closesBefore(final String after, final EditingRules rules) {
        if (after.isEmpty()) {
            return true;
        }
        final var next = after.charAt(0);
        return Character.isWhitespace(next) || CLOSES_BEFORE.indexOf(next) >= 0
                || rules.brackets().stream().anyMatch(pair -> pair.close() == next);
    }

    /// What a language completed.
    ///
    /// @param lineStart the new line up to the caret, with the typed character: the line moves back when the
    ///     trigger starts it
    /// @param text what is inserted after the caret; the caret goes after it
    public record Completed(String lineStart, String text) {
    }

    /// What typing a character does to the line at the caret.
    ///
    /// @param remove how many characters after the caret are replaced
    /// @param text the text that replaces them, at the caret
    /// @param caret where the caret goes in the text
    /// @param closers the partners the editor inserted that follow the caret afterwards
    public record Edit(int remove, String text, int caret, String closers) {

        /// Returns the partners the editor inserted, as they follow the caret after the edit.
        ///
        /// @param line the index of the line
        /// @param after the line after the caret before the edit
        /// @return the partners
        public Closers closersAfter(final int line, final String after) {
            final var rest = this.text.substring(this.caret) + after.substring(this.remove);
            return new Closers(line, this.closers, rest.length() - this.closers.length());
        }
    }

    /// The partners the editor inserted and that follow the caret. They count only as long as the caret stays in
    /// their line and they still follow it, with the same text after them.
    ///
    /// @param line the index of their line
    /// @param text the partners, the nearest first
    /// @param rest how many characters of the line follow them
    public record Closers(int line, String text, int rest) {

        /// No partners.
        public static final Closers NONE = new Closers(-1, "", 0);

        /// Returns the partners that still follow a caret.
        ///
        /// @param caretLine the index of the line of the caret
        /// @param after the line after the caret
        /// @return the partners, or nothing if the caret left them
        public String at(final int caretLine, final String after) {
            return caretLine == this.line && after.startsWith(this.text)
                    && after.length() - this.text.length() == this.rest ? this.text : "";
        }
    }
}
