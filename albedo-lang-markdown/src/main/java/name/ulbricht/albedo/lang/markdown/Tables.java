package name.ulbricht.albedo.lang.markdown;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

/// The rows of tables as GitHub writes them: cells between pipes, the outer pipes optional, and a row of dashes
/// below the header that says how the columns are aligned.
final class Tables {

    private static final Pattern DELIMITER = Pattern.compile(
            "\\s*\\|?\\s*:?-+:?\\s*(?:\\|\\s*:?-+:?\\s*)*+\\|?\\s*");

    private Tables() {
    }

    /// Tells whether a line is the row of dashes below the header of a table.
    ///
    /// @param line the line
    /// @return `true` if it consists of cells of dashes with optional colons and has a pipe
    static boolean delimiter(final String line) {
        return line.indexOf('|') >= 0 && DELIMITER.matcher(line).matches();
    }

    /// Splits a row into its cells; a pipe after a backslash belongs to the cell.
    ///
    /// @param line the row
    /// @return the cells, each without the white space around it; empty for a blank line
    static List<Cell> cells(final String line) {
        var start = 0;
        while (start < line.length() && Character.isWhitespace(line.charAt(start))) {
            start++;
        }
        var end = line.length();
        while (end > start && Character.isWhitespace(line.charAt(end - 1))) {
            end--;
        }
        if (start == end) {
            return List.of();
        }
        if (line.charAt(start) == '|') {
            start++;
        }
        if (end > start && line.charAt(end - 1) == '|' && !escaped(line, end - 1)) {
            end--;
        }
        final var cells = new ArrayList<Cell>();
        var from = start;
        for (var at = start; at <= end; at++) {
            if (at == end || line.charAt(at) == '|' && !escaped(line, at)) {
                cells.add(trimmed(line, from, at));
                from = at + 1;
            }
        }
        return List.copyOf(cells);
    }

    /// Tells whether a line has a pipe that separates cells.
    ///
    /// @param line the line
    /// @return `true` if it has a pipe without a backslash before it
    static boolean hasPipe(final String line) {
        for (var at = line.indexOf('|'); at >= 0; at = line.indexOf('|', at + 1)) {
            if (!escaped(line, at)) {
                return true;
            }
        }
        return false;
    }

    /// Lays out the rows of a table: every cell of a column gets the width of the widest one, the row of dashes
    /// keeps the colons of its alignment, and every row starts and ends with a pipe. Cells beyond the columns of the
    /// header, which are not shown, stay at the end of their row.
    ///
    /// @param rows the header, the row of dashes and the body rows, without indentation
    /// @return the rows laid out
    static List<String> align(final List<String> rows) {
        final var columns = cells(rows.get(0)).size();
        final var texts = new ArrayList<List<String>>();
        for (final var row : rows) {
            final var cells = cells(row);
            final var values = new ArrayList<String>();
            for (var column = 0; column < Math.max(columns, cells.size()); column++) {
                values.add(column < cells.size() ? cells.get(column).text(row) : "");
            }
            texts.add(values);
        }
        final var widths = new int[columns];
        for (var index = 0; index < texts.size(); index++) {
            for (var column = 0; column < columns; column++) {
                final var width = index == 1 ? 3 : texts.get(index).get(column).length();
                widths[column] = Math.max(widths[column], width);
            }
        }
        final var result = new ArrayList<String>();
        for (var index = 0; index < texts.size(); index++) {
            final var line = new StringBuilder("|");
            for (var column = 0; column < columns; column++) {
                final var text = texts.get(index).get(column);
                line.append(' ').append(index == 1 ? dashes(text, widths[column])
                        : pad(text, widths[column], texts.get(1).get(column))).append(" |");
            }
            for (final var surplus : texts.get(index).subList(columns, texts.get(index).size())) {
                line.append(' ').append(surplus).append(" |");
            }
            result.add(line.toString());
        }
        return List.copyOf(result);
    }

    /// Pads the text of a cell to the width of its column, on the side its alignment leaves free.
    private static String pad(final String text, final int width, final String dashes) {
        final var free = width - text.length();
        final var right = dashes.length() > 1 && dashes.endsWith(":");
        if (right && dashes.startsWith(":")) {
            return " ".repeat(free / 2) + text + " ".repeat(free - free / 2);
        }
        return right ? " ".repeat(free) + text : text + " ".repeat(free);
    }

    /// Writes the cell of dashes of a column in its width, keeping the colons.
    private static String dashes(final String cell, final int width) {
        final var left = cell.startsWith(":");
        final var right = cell.length() > 1 && cell.endsWith(":") || cell.equals(":");
        final var count = width - (left ? 1 : 0) - (right ? 1 : 0);
        return (left ? ":" : "") + "-".repeat(Math.max(1, count)) + (right ? ":" : "");
    }

    /// Tells whether the character at an index follows an odd number of backslashes.
    ///
    /// @param line the line
    /// @param index the index of the character, or the length of the line
    /// @return `true` if it does
    static boolean escaped(final String line, final int index) {
        var count = 0;
        for (var at = index - 1; at >= 0 && line.charAt(at) == '\\'; at--) {
            count++;
        }
        return count % 2 == 1;
    }

    private static Cell trimmed(final String line, final int from, final int to) {
        var start = from;
        var end = to;
        while (start < end && Character.isWhitespace(line.charAt(start))) {
            start++;
        }
        while (end > start && Character.isWhitespace(line.charAt(end - 1))) {
            end--;
        }
        return new Cell(start, end, from, to);
    }

    /// A cell of a row.
    ///
    /// @param start the index of its first character, after white space
    /// @param end the index after its last character, before white space
    /// @param from the index after the pipe before it, or the start of the row
    /// @param to the index of the pipe after it, or the end of the row
    record Cell(int start, int end, int from, int to) {

        /// Returns the text of the cell.
        ///
        /// @param line the row
        /// @return the text without the white space around it
        String text(final String line) {
            return line.substring(this.start, this.end);
        }
    }
}
