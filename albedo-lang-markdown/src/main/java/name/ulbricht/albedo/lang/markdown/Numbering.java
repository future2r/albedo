package name.ulbricht.albedo.lang.markdown;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.regex.Pattern;

import name.ulbricht.albedo.lang.markdown.Document.Entry;
import name.ulbricht.albedo.lang.markdown.LineScanner.Kind;

/// Numbers the items of ordered lists on, from the number of the first item.
///
/// The content of an item stands below its text, so a number that gets wider or narrower, such as `10.` after `9.`,
/// moves the lines that belong to its item as well. Where they cannot move, since a tab indents them or a line after
/// the item would get into it, the item keeps its number, and the next one is numbered as if it had the right one.
final class Numbering {

    private static final Pattern ORDERED = Pattern.compile("(\\d{1,9})([.)])");

    // a number has at most nine digits
    private static final long MAX = 999_999_999;

    private final List<Entry> lines;

    // how many columns each line moves to the right
    private final int[] shifts;

    private Numbering(final List<Entry> lines) {
        this.lines = lines;
        this.shifts = new int[lines.size()];
    }

    /// Numbers the items of a text.
    ///
    /// @param text the text; lines are separated by `\n`
    /// @return the text with the new numbers
    static String apply(final String text) {
        return new Numbering(Document.parse(text).lines()).run();
    }

    private String run() {
        final var out = new ArrayList<String>(this.lines.size());
        // the next numbers of the lists around the current line, the innermost first
        final var numbers = new ArrayDeque<Next>();
        for (final var entry : this.lines) {
            final var line = entry.line();
            var text = entry.text();
            if (line.kind() == Kind.ITEM) {
                text = number(entry, numbers);
            } else if (!text.isBlank() && !Document.continuesParagraph(this.lines, entry.index())) {
                leave(numbers, entry.next().contentBefore(Integer.MAX_VALUE));
            }
            final var shift = this.shifts[entry.index()];
            out.add(shift < 0 ? text.substring(-shift) : " ".repeat(shift) + text);
        }
        return String.join("\n", out);
    }

    /// Gives an item the next number of its list, if it has a number, and returns its line.
    private String number(final Entry entry, final Deque<Next> numbers) {
        final var text = entry.text();
        final var line = entry.line();
        final var start = line.markerStart();
        final var next = leave(numbers, entry.next().contentBefore(line.level()));
        final var ordered = ORDERED.matcher(text.substring(start, line.markerEnd()));
        if (!ordered.matches()) {
            numbers.push(new Next(0, "", line.level()));
            return text;
        }
        final var digits = ordered.group(1).length();
        final var delimiter = ordered.group(2);
        final var own = Long.parseLong(ordered.group(1));
        final var goesOn = next != null && next.delimiter().equals(delimiter) && next.number() <= MAX;
        final var number = goesOn ? next.number() : own;
        numbers.push(new Next(number + 1, delimiter, line.level()));
        if (number == own || !moves(entry, Long.toString(number).length() - digits)) {
            return text;
        }
        return text.substring(0, start) + number + text.substring(start + digits);
    }

    /// Leaves the lists whose content starts further right than a column, that of the item which goes on; returns the
    /// outermost of them, which a new item may go on with, or `null` if there is none.
    private static Next leave(final Deque<Next> numbers, final int column) {
        Next last = null;
        while (!numbers.isEmpty() && numbers.peek().content() > column) {
            last = numbers.pop();
        }
        return last;
    }

    /// Moves the lines that belong to an item, except its first one, by a number of columns.
    ///
    /// @return `false` if they cannot move; then none did
    private boolean moves(final Entry item, final int columns) {
        if (columns == 0) {
            return true;
        }
        final var content = item.line().level();
        if (item.text().substring(0, item.line().contentStart()).indexOf('\t') >= 0) {
            return false;
        }
        final var moved = new ArrayList<Integer>();
        for (final var entry : this.lines.subList(item.index() + 1, this.lines.size())) {
            final var indentation = LineScanner.indentation(entry.text());
            if (entry.text().substring(0, indentation).indexOf('\t') >= 0) {
                return false;
            }
            if (indentation >= content && entry.next().list().contains(content)) {
                moved.add(entry.index());
            } else if (getsInto(entry, indentation >= content + columns)) {
                return false;
            } else if (startsBlock(entry)) {
                // the first line after the item
                break;
            }
        }
        moved.forEach(index -> this.shifts[index] += columns);
        return true;
    }

    /// Tells whether a line that does not belong to an item would get into it, or into a block that the item may
    /// hold, when the content of the item moves.
    ///
    /// @param entry the line
    /// @param inside whether the line would stand in the moved content
    /// @return `true` if it would
    private boolean getsInto(final Entry entry, final boolean inside) {
        return switch (entry.line().kind()) {
            case FENCE_CODE, FENCE_CLOSE, HTML, COMMENT -> !entry.text().isBlank();
            case BLANK -> false;
            // text of a paragraph only matters if it would underline the paragraph of the item
            default -> inside && (!Document.continuesParagraph(this.lines, entry.index())
                    || entry.text().strip().chars().allMatch(c -> c == '='));
        };
    }

    /// Tells whether a line is neither blank nor goes on with the block before it.
    private boolean startsBlock(final Entry entry) {
        return switch (entry.line().kind()) {
            case FENCE_CODE, FENCE_CLOSE, HTML, COMMENT, BLANK -> false;
            default -> !Document.continuesParagraph(this.lines, entry.index());
        };
    }

    /// The number the next item of a list gets.
    ///
    /// @param number the number
    /// @param delimiter what follows the numbers of the list, empty for a list with bullets
    /// @param content the column of the content of the item before
    private record Next(long number, String delimiter, int content) {
    }
}
