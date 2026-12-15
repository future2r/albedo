package name.ulbricht.albedo.lang.markdown;

import java.util.ArrayList;
import java.util.List;
import java.util.TreeMap;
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
        // the next number of the current ordered list at a column
        final var numbers = new TreeMap<Integer, Next>();
        for (final var entry : this.lines) {
            final var line = entry.line();
            var text = entry.text();
            if (line.kind() == Kind.ITEM) {
                final var column = line.markerStart();
                numbers.tailMap(column, false).clear();
                final var ordered = ORDERED.matcher(text.substring(column, line.markerEnd()));
                if (ordered.matches()) {
                    final var own = Long.parseLong(ordered.group(1));
                    final var next = numbers.get(column);
                    final var number = next != null && next.delimiter().equals(ordered.group(2)) && next.number() <= MAX
                            ? next.number() : own;
                    if (number != own && moves(entry, Long.toString(number).length() - ordered.group(1).length())) {
                        text = text.substring(0, column) + number + text.substring(column + ordered.group(1).length());
                    }
                    numbers.put(column, new Next(number + 1, ordered.group(2)));
                } else {
                    numbers.remove(column);
                }
            } else if (!text.isBlank() && !Document.continuesParagraph(this.lines, entry.index())) {
                numbers.tailMap(LineScanner.indentation(text), true).clear();
            }
            final var shift = this.shifts[entry.index()];
            out.add(shift < 0 ? text.substring(-shift) : " ".repeat(shift) + text);
        }
        return String.join("\n", out);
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
            final var text = entry.text();
            final var kind = entry.line().kind();
            final var indentation = LineScanner.indentation(text);
            if (text.substring(0, indentation).indexOf('\t') >= 0) {
                return false;
            }
            if (indentation >= content) {
                moved.add(entry.index());
            } else if (kind == Kind.FENCE_CODE || kind == Kind.FENCE_CLOSE || kind == Kind.HTML
                    || kind == Kind.COMMENT) {
                // inside a block that the item may hold
                if (!text.isBlank()) {
                    return false;
                }
            } else if (kind != Kind.BLANK && !Document.continuesParagraph(this.lines, entry.index())) {
                // the first line after the item
                if (indentation >= content + columns) {
                    return false;
                }
                break;
            }
        }
        moved.forEach(index -> this.shifts[index] += columns);
        return true;
    }

    /// The number the next item of a list gets.
    ///
    /// @param number the number
    /// @param delimiter what follows the numbers of the list
    private record Next(long number, String delimiter) {
    }
}
