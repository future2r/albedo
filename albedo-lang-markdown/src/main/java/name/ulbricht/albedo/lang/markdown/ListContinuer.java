package name.ulbricht.albedo.lang.markdown;

import java.util.Optional;
import java.util.regex.Matcher;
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
        final var item = ITEM.matcher(before);
        if (item.matches()) {
            return afterItem(item, item.group(6).isBlank() && after.isBlank());
        }
        final var quote = QUOTE.matcher(before);
        if (quote.matches()) {
            return Optional.of(afterQuote(quote.group(1), quote.group(2).isBlank() && after.isBlank()));
        }
        return Optional.empty();
    }

    private static Optional<Continuation> afterItem(final Matcher item, final boolean empty) {
        final var quoted = !item.group(2).isEmpty();
        final var outer = quoted ? item.group(1) + item.group(2) : "";
        final var indent = quoted ? item.group(3) : item.group(1);
        final var marker = item.group(4);
        final var box = item.group(5);
        if (empty && indent.isEmpty()) {
            return Optional.of(Continuation.replace(outer));
        }
        if (empty) {
            return Optional.of(Continuation.replace(outer + outdent(indent) + marker + (box == null ? "" : box)));
        }
        return nextMarker(marker)
                .map(next -> Continuation.next(outer + indent + next + (box == null ? "" : "[ ] ")));
    }

    /// Returns the marker of the next item, or empty if its number would have too many digits.
    private static Optional<String> nextMarker(final String marker) {
        final var number = NUMBER.matcher(marker);
        if (!number.matches()) {
            return Optional.of(marker);
        }
        final var next = Long.toString(Long.parseLong(number.group(1)) + 1);
        return next.length() > MAX_DIGITS ? Optional.empty()
                : Optional.of(next + number.group(2) + number.group(3));
    }

    private static Continuation afterQuote(final String prefix, final boolean empty) {
        if (empty) {
            return Continuation.replace("");
        }
        return Continuation.next(prefix.endsWith(" ") ? prefix : prefix + " ");
    }

    /// Returns an indentation one level further out: a tab or two spaces less.
    private static String outdent(final String indent) {
        if (indent.endsWith("\t")) {
            return indent.substring(0, indent.length() - 1);
        }
        return indent.substring(0, Math.max(0, indent.length() - 2));
    }
}
