package name.ulbricht.albedo.lang.markdown;

import java.util.Optional;
import java.util.regex.Pattern;

import name.ulbricht.albedo.spi.Continuer;

/// Continues lists and quotes on Enter: after a list item the next line starts with the next bullet or number (a
/// task gets an empty box), after a quote with `>`. Enter on an item without text moves a nested item one level out
/// and removes the marker of an item at the top, which ends the list; Enter on an empty quote line ends the quote.
final class ListContinuer implements Continuer {

    /// The most digits the number of an ordered item may have.
    private static final int MAX_DIGITS = 9;

    private static final Pattern BREAK = Pattern.compile("[ \\t]*([-*_])(?:[ \\t]*+\\1){2,}+[ \\t]*+");

    private static final Pattern ITEM = Pattern.compile(
            "(?s)([ \\t]*)((?:>[ \\t]?)*+)([ \\t]*)((?:[-+*]|\\d{1,9}[.)])[ \\t]+)(\\[[ xX]\\][ \\t]+)?(.*)");

    private static final Pattern NUMBER = Pattern.compile("(?s)(\\d{1,9})([.)])(.*)");

    private static final Pattern QUOTE = Pattern.compile("(?s)([ \\t]*(?:>[ \\t]?)++)(.*)");

    @Override
    public Optional<Continuation> continueAfter(final String before, final String after) {
        if (BREAK.matcher(before + after).matches()) {
            return Optional.empty();
        }
        final var empty = after.isBlank();
        final var item = ITEM.matcher(before);
        if (item.matches()) {
            final var quoted = !item.group(2).isEmpty();
            final var outer = quoted ? item.group(1) + item.group(2) : "";
            final var indent = quoted ? item.group(3) : item.group(1);
            final var marker = item.group(4);
            if (empty && item.group(6).isBlank()) {
                return Optional.of(Continuation.replace(indent.isEmpty() ? outer
                        : outer + outdent(indent) + marker + (item.group(5) == null ? "" : item.group(5))));
            }
            final var number = NUMBER.matcher(marker);
            final var following = number.matches() ? Long.toString(Long.parseLong(number.group(1)) + 1) : "";
            if (following.length() > MAX_DIGITS) {
                return Optional.empty();
            }
            final var next = number.matches() ? following + number.group(2) + number.group(3) : marker;
            final var task = item.group(5) != null ? "[ ] " : "";
            return Optional.of(Continuation.next(outer + indent + next + task));
        }
        final var quote = QUOTE.matcher(before);
        if (quote.matches()) {
            final var prefix = quote.group(1);
            if (empty && quote.group(2).isBlank()) {
                return Optional.of(Continuation.replace(""));
            }
            return Optional.of(Continuation.next(prefix.endsWith(" ") ? prefix : prefix + " "));
        }
        return Optional.empty();
    }

    /// Returns an indentation one level further out: a tab or two spaces less.
    private static String outdent(final String indent) {
        if (indent.endsWith("\t")) {
            return indent.substring(0, indent.length() - 1);
        }
        return indent.substring(0, Math.max(0, indent.length() - 2));
    }
}
