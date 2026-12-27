package name.ulbricht.albedo.lang.csv;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import name.ulbricht.albedo.spi.CommandContext;
import name.ulbricht.albedo.spi.CommandResult;
import name.ulbricht.albedo.spi.FormatException;
import name.ulbricht.albedo.spi.LanguageCommand;

/// The commands of a table: most of them work on the column of the caret. The heading stays the first row; the
/// rows keep their text as it is, only aligning changes the blanks around the fields.
final class Columns {

    // the columns of a tab when aligning, the tab width the editor starts with
    private static final int TAB_WIDTH = 8;

    // a number with points between the thousands, such as 1.234, and one with more than one point
    private static final Pattern GROUPED = Pattern.compile("[-+]?\\d{1,3}(\\.\\d{3})+");
    private static final Pattern GROUPED_TWICE = Pattern.compile("[-+]?\\d{1,3}(\\.\\d{3}){2,}");

    // the first and the last character of the ranges that take two columns: East Asian scripts, full-width forms and
    // emoji
    private static final int[][] WIDE = {
        {0x1100, 0x115F}, {0x2E80, 0xA4CF}, {0xAC00, 0xD7A3}, {0xF900, 0xFAFF}, {0xFE30, 0xFE4F},
        {0xFF00, 0xFF60}, {0xFFE0, 0xFFE6}, {0x1F300, 0x1FAFF}, {0x20000, 0x3FFFD},
    };

    // empty for CSV, whose delimiter comes from the text
    private final Optional<Dialect> dialect;

    /// Creates the commands.
    ///
    /// @param dialect the dialect, or empty to find it in the text
    Columns(final Optional<Dialect> dialect) {
        this.dialect = dialect;
    }

    /// Returns the commands.
    ///
    /// @param alignment whether aligning the columns with spaces is offered, which only fits a delimiter that is not
    ///     a tab
    /// @return the commands, in the order of the menu
    List<LanguageCommand> commands(final boolean alignment) {
        final var commands = new ArrayList<LanguageCommand>();
        commands.add(new LanguageCommand("sort-by-column", Texts.get("command.sort"), this::sort));
        commands.add(new LanguageCommand("delete-column", Texts.get("command.deleteColumn"), this::delete));
        commands.add(new LanguageCommand("copy-column", Texts.get("command.copyColumn"), this::copy));
        commands.add(new LanguageCommand("copy-markdown", Texts.get("command.copyMarkdown"), this::markdown));
        if (alignment) {
            commands.add(new LanguageCommand("align-columns", Texts.get("command.align"),
                    context -> new CommandResult.Replace(align(context.text(), true))));
            commands.add(new LanguageCommand("shrink-columns", Texts.get("command.shrink"),
                    context -> new CommandResult.Replace(align(context.text(), false))));
        }
        return commands;
    }

    private Table read(final String text) {
        return Table.read(text, this.dialect.orElseGet(() -> Dialect.csv(text)));
    }

    // the table of a text that is changed: an open quote would take in other rows than before
    private Table readClosed(final String text) throws FormatException {
        final var table = read(text);
        final var unclosed = table.unclosed();
        if (unclosed != null) {
            throw new FormatException(Texts.get("format.unclosed"), unclosed.open());
        }
        return table;
    }

    /// Sorts the rows below the heading by the values of the column of the caret: as numbers if every value that is
    /// not blank is one, otherwise as texts without regard to case. A table that is not separated by commas may write
    /// numbers with a decimal comma and points between the thousands: where a value of the column has a comma or
    /// several points, `1.234` is read as 1234, otherwise as a number with three decimals. Rows with the same value
    /// keep their order.
    ///
    /// @param context the text and the caret
    /// @return the sorted text
    /// @throws FormatException if the caret is in no row or a quote has no partner
    CommandResult sort(final CommandContext context) throws FormatException {
        final var text = context.text();
        final var table = readClosed(text);
        final var column = columnAt(table, context.caret());
        final var rows = table.rows();
        if (rows.size() < 3) {
            return new CommandResult.Replace(text);
        }
        final var body = new ArrayList<>(rows.subList(1, rows.size()));
        // a table that does not separate by commas may write numbers with a decimal comma
        final var decimalComma = table.dialect().delimiter() != ',' && body.stream().map(row -> value(row, column))
                .anyMatch(value -> value.indexOf(',') >= 0 || GROUPED_TWICE.matcher(value.strip()).matches());
        final var numeric = body.stream().map(row -> value(row, column).strip())
                .allMatch(value -> value.isEmpty() || number(value, decimalComma).isPresent());
        final Comparator<Table.Row> order = numeric
                ? Comparator.comparing(row -> number(value(row, column).strip(), decimalComma).orElse(null),
                        Comparator.nullsFirst(Comparator.naturalOrder()))
                : Comparator.comparing(row -> value(row, column), String.CASE_INSENSITIVE_ORDER);
        body.sort(order);
        final var sorted = new StringBuilder(text.substring(0, rows.getFirst().end()));
        for (final var row : body) {
            sorted.append('\n').append(text, row.start(), row.end());
        }
        return new CommandResult.Replace(sorted.append(text.substring(rows.getLast().end())).toString());
    }

    /// Deletes the column of the caret from every row that has it, with one delimiter next to it. If the heading of a
    /// CSV text would then tell another delimiter, the values that hold one are put in quotes.
    ///
    /// @param context the text and the caret
    /// @return the text without the column
    /// @throws FormatException if the caret is in no row or a quote has no partner
    CommandResult delete(final CommandContext context) throws FormatException {
        final var text = context.text();
        final var table = readClosed(text);
        final var column = columnAt(table, context.caret());
        final var result = new StringBuilder(text.length());
        var position = 0;
        for (final var row : table.rows()) {
            final var fields = row.fields();
            if (column >= fields.size() || row.blank()) {
                continue;
            }
            final int start;
            final int end;
            if (fields.size() == 1) {
                start = row.start();
                end = row.end();
            } else if (column == 0) {
                start = fields.getFirst().start();
                end = fields.get(1).start();
            } else {
                start = fields.get(column - 1).end();
                end = fields.get(column).end();
            }
            result.append(text, position, start);
            position = end;
        }
        result.append(text, position, text.length());
        return new CommandResult.Replace(keepDelimiter(result.toString(), table.dialect()));
    }

    // the text so that its heading tells the delimiter it was read with: delimiters within the values of the
    // heading get quotes, and those of every row if the heading is left with one column and so tells none
    private String keepDelimiter(final String text, final Dialect used) {
        if (this.dialect.isPresent() || Dialect.csv(text).equals(used)) {
            return text;
        }
        final var rows = Table.read(text, used).rows();
        final var single = !rows.isEmpty() && rows.getFirst().fields().size() == 1;
        final var result = new StringBuilder(text.length());
        var position = 0;
        for (final var row : single ? rows : rows.subList(0, Math.min(1, rows.size()))) {
            for (final var field : row.fields()) {
                if (Dialect.holdsAny(field.value(), Dialect.CSV_DELIMITERS) && !field.wellQuoted(text)) {
                    result.append(text, position, field.start()).append(Dialect.quote(field.value()));
                    position = field.end();
                }
            }
        }
        return result.append(text, position, text.length()).toString();
    }

    /// Copies the values of the column of the caret below the heading, one per line.
    ///
    /// @param context the text and the caret
    /// @return the values for the clipboard
    /// @throws FormatException if the caret is in no row
    CommandResult copy(final CommandContext context) throws FormatException {
        final var table = read(context.text());
        final var column = columnAt(table, context.caret());
        return new CommandResult.Copy(table.rows().stream().skip(1).filter(row -> !row.blank())
                .map(row -> value(row, column)).collect(Collectors.joining("\n")));
    }

    /// Copies the table as a table of Markdown, with the heading as its head; a row with fewer fields gets empty
    /// cells.
    ///
    /// @param context the text
    /// @return the table for the clipboard
    CommandResult markdown(final CommandContext context) {
        final var table = read(context.text());
        final var rows = table.rows().stream().filter(row -> !row.blank()).toList();
        if (rows.isEmpty()) {
            return new CommandResult.Copy("");
        }
        final var width = rows.stream().mapToInt(row -> row.fields().size()).max().orElse(1);
        final var lines = new ArrayList<String>();
        lines.add(cells(rows.getFirst(), width));
        lines.add("|" + " --- |".repeat(width));
        rows.stream().skip(1).map(row -> cells(row, width)).forEach(lines::add);
        return new CommandResult.Copy(String.join("\n", lines) + "\n");
    }

    private static String cells(final Table.Row row, final int width) {
        final var line = new StringBuilder("|");
        for (var index = 0; index < width; index++) {
            final var value = value(row, index).replace("\\", "\\\\").replace("|", "\\|").replace("\r", "")
                    .replace('\n', ' ');
            line.append(' ').append(value).append(" |");
        }
        return line.toString();
    }

    /// Aligns the columns with spaces after the fields, so the delimiters of a column stand one below the other, or
    /// takes the spaces away. Both remove the blanks around every field first; in a field without quotes they belong
    /// to its value. Widths are counted as the editor shows them: a tab reaches the next multiple of eight, the tab
    /// width the editor starts with, a character of East Asian scripts or an emoji takes two columns, and a field
    /// over several lines ends in its last line, where the delimiter after it stands.
    ///
    /// @param text the text
    /// @param pad whether to align, or only to remove the blanks
    /// @return the new text
    /// @throws FormatException if a quote has no partner
    String align(final String text, final boolean pad) throws FormatException {
        final var table = readClosed(text);
        final var trimmed = table.rows().stream()
                .map(row -> row.fields().stream().map(field -> field.trimmed(text)).toList()).toList();
        final var lines = trimmed.stream().map(_ -> new StringBuilder()).toList();
        // the column where each line ends so far
        final var ends = new int[trimmed.size()];
        final var columns = trimmed.stream().mapToInt(List::size).max().orElse(0);
        final var delimiter = table.dialect().delimiter();
        for (var index = 0; index < columns; index++) {
            var target = 0;
            for (var row = 0; row < trimmed.size(); row++) {
                final var fields = trimmed.get(row);
                if (index < fields.size()) {
                    lines.get(row).append(fields.get(index));
                    ends[row] = advance(ends[row], fields.get(index));
                    if (index < fields.size() - 1) {
                        target = Math.max(target, ends[row]);
                    }
                }
            }
            for (var row = 0; row < trimmed.size(); row++) {
                // the last field of a row needs neither padding nor a delimiter
                if (index < trimmed.get(row).size() - 1) {
                    final var line = lines.get(row);
                    if (pad) {
                        line.append(" ".repeat(target - ends[row]));
                        ends[row] = target;
                    }
                    line.append(delimiter);
                    ends[row] = advance(ends[row], String.valueOf(delimiter));
                }
            }
        }
        final var result = String.join("\n", lines);
        return text.endsWith("\n") ? result + "\n" : result;
    }

    // the column in the editor where a text ends that starts at a column
    private static int advance(final int start, final String text) {
        var column = start;
        for (final var c : text.codePoints().toArray()) {
            if (c == '\n') {
                column = 0;
            } else if (c == '\t') {
                column = (column / TAB_WIDTH + 1) * TAB_WIDTH;
            } else {
                column += wide(c) ? 2 : 1;
            }
        }
        return column;
    }

    private static boolean wide(final int c) {
        for (final var range : WIDE) {
            if (c >= range[0] && c <= range[1]) {
                return true;
            }
        }
        return false;
    }

    // the index of the column of the caret
    private static int columnAt(final Table table, final int caret) throws FormatException {
        for (final var row : table.rows()) {
            if (row.start() <= caret && caret <= row.end() && !row.blank()) {
                return row.fieldAt(caret);
            }
        }
        throw new FormatException(Texts.get("command.noColumn"), -1);
    }

    private static String value(final Table.Row row, final int column) {
        return column < row.fields().size() ? row.fields().get(column).value() : "";
    }

    // a number, with a decimal comma and points between the thousands if the column writes them, such as 1.234,5
    private static Optional<BigDecimal> number(final String value, final boolean decimalComma) {
        final var plain = decimalComma && (value.indexOf(',') >= 0 || GROUPED.matcher(value).matches())
                ? value.replace(".", "").replace(',', '.') : value;
        try {
            return Optional.of(new BigDecimal(plain));
        } catch (NumberFormatException _) {
            return Optional.empty();
        }
    }
}
