package name.ulbricht.albedo.lang.csv;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.stream.Collectors;

import name.ulbricht.albedo.spi.FormatException;
import name.ulbricht.albedo.spi.FormatOption;
import name.ulbricht.albedo.spi.FormatSettings;
import name.ulbricht.albedo.spi.Formatter;

/// Writes every row of a table anew: a field gets quotes only if its value needs them, blanks around quoted fields go,
/// a quote out of place is quoted, and the rows are separated by one line break each. A row with nothing but `""`
/// keeps these quotes, as it would be a blank line without them. Blank lines stay, and so does a line break at the end.
/// A text with a quote that has no partner is not formatted. In the heading of a CSV text a value that holds a comma, a
/// semicolon or a vertical bar stays in quotes, so the heading keeps its delimiter.
final class TableFormatter implements Formatter {

    /// Quotes every field, whether it needs quotes or not.
    static final FormatOption<Boolean> QUOTE_ALL = FormatOption.flag("quote-all", Texts.get("option.quoteAll"), false);

    /// Removes the blanks at the start and the end of every value.
    static final FormatOption<Boolean> TRIM = FormatOption.flag("trim", Texts.get("option.trim"), false);

    // empty for CSV, whose delimiter comes from the text
    private final Optional<Dialect> dialect;

    /// Creates a formatter.
    ///
    /// @param dialect the dialect, or empty to find it in the text
    TableFormatter(final Optional<Dialect> dialect) {
        this.dialect = dialect;
    }

    @Override
    public List<FormatOption<?>> options() {
        return List.of(QUOTE_ALL, TRIM);
    }

    @Override
    public String format(final String text, final FormatSettings settings) throws FormatException {
        final var table = Table.read(text, this.dialect.orElseGet(() -> Dialect.csv(text)));
        final var unclosed = table.unclosed();
        if (unclosed != null) {
            throw new FormatException(Texts.get("format.unclosed"), unclosed.open());
        }
        final var always = settings.get(QUOTE_ALL);
        final var trim = settings.get(TRIM);
        final var dialect = table.dialect();
        final var delimiter = String.valueOf(dialect.delimiter());
        final var lines = new ArrayList<String>();
        for (final var row : table.rows()) {
            // the heading tells the delimiter of CSV: a delimiter it may count must stay in quotes there
            final var heading = lines.isEmpty() && this.dialect.isEmpty();
            lines.add(row.blank() ? "" : row.fields().stream().map(field -> {
                final var value = trim ? field.value().strip() : field.value();
                final var alone = row.fields().size() == 1 && field.quoted() && value.isEmpty();
                return dialect.field(value, always || alone
                        || heading && Dialect.holdsAny(value, Dialect.CSV_DELIMITERS));
            }).collect(Collectors.joining(delimiter)));
        }
        final var formatted = String.join("\n", lines);
        return text.endsWith("\n") ? formatted + "\n" : formatted;
    }
}
