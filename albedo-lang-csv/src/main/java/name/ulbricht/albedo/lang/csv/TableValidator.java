package name.ulbricht.albedo.lang.csv;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Optional;

import name.ulbricht.albedo.spi.Diagnostic;
import name.ulbricht.albedo.spi.Fix;
import name.ulbricht.albedo.spi.Severity;
import name.ulbricht.albedo.spi.Validator;

/// Checks a table. Errors are quotes out of place: a quoted field without its closing quote, text after a closing
/// quote and a quote in a field without quotes. Warnings are a row with another number of fields than the heading, a
/// blank line between the rows of a table with more than one column, and a column name that an earlier column has.
/// Every problem but the last one brings a fix.
final class TableValidator implements Validator {

    /// How many problems are reported at most.
    static final int MAX_PROBLEMS = 1000;

    // empty for CSV, whose delimiter comes from the text
    private final Optional<Dialect> dialect;

    /// Creates a validator.
    ///
    /// @param dialect the dialect, or empty to find it in the text
    TableValidator(final Optional<Dialect> dialect) {
        this.dialect = dialect;
    }

    @Override
    public List<Diagnostic> validate(final String text) {
        final var table = Table.read(text, this.dialect.orElseGet(() -> Dialect.csv(text)));
        final var heading = table.heading();
        if (heading == null) {
            return List.of();
        }
        final var problems = new ArrayList<Diagnostic>();
        names(heading, problems);
        final var width = heading.fields().size();
        for (var index = 0; index < table.rows().size() && problems.size() < MAX_PROBLEMS; index++) {
            final var row = table.rows().get(index);
            for (final var field : row.fields()) {
                quotes(text, field, problems);
            }
            if (index == 0) {
                continue;
            }
            if (row.blank()) {
                if (width > 1) {
                    problems.add(blank(text, row));
                }
            } else if (row.fields().size() != width) {
                problems.add(count(text, table.dialect(), row, width));
            }
        }
        problems.sort(Comparator.comparingInt(Diagnostic::offset));
        return problems.size() > MAX_PROBLEMS ? List.copyOf(problems.subList(0, MAX_PROBLEMS)) : problems;
    }

    // a column name that an earlier column has
    private static void names(final Table.Row heading, final List<Diagnostic> problems) {
        final var columns = new HashMap<String, Integer>();
        for (var index = 0; index < heading.fields().size(); index++) {
            final var field = heading.fields().get(index);
            final var name = field.value().strip();
            if (name.isEmpty()) {
                continue;
            }
            final var first = columns.putIfAbsent(name, index);
            if (first != null) {
                problems.add(new Diagnostic(field.start(), field.end() - field.start(), Severity.WARNING,
                        Texts.format("diagnostic.duplicateName", name, String.valueOf(first + 1))));
            }
        }
    }

    // quotes out of place in a field
    private static void quotes(final String text, final Table.Field field, final List<Diagnostic> problems) {
        if (field.quoted() && !field.closed()) {
            final var lineEnd = text.indexOf('\n', field.open());
            problems.add(new Diagnostic(field.open(), 1, Severity.ERROR, Texts.get("diagnostic.unclosed"))
                    .withFixes(Fix.insert(Texts.get("fix.closeQuote"), lineEnd < 0 ? text.length() : lineEnd,
                            String.valueOf(Dialect.QUOTE))));
        } else if (field.quoted()) {
            var rest = field.close() + 1;
            while (rest < field.end() && Character.isWhitespace(text.charAt(rest))) {
                rest++;
            }
            if (rest < field.end()) {
                problems.add(new Diagnostic(rest, field.end() - rest, Severity.ERROR,
                        Texts.get("diagnostic.afterQuote")).withFixes(Fix.replace(Texts.get("fix.moveIntoQuotes"),
                                field.open(), field.end() - field.open(), Dialect.quote(field.value()))));
            }
        } else {
            final var quote = field.value().indexOf(Dialect.QUOTE);
            if (quote >= 0) {
                problems.add(new Diagnostic(field.start() + quote, 1, Severity.ERROR,
                        Texts.get("diagnostic.quoteInField")).withFixes(Fix.replace(Texts.get("fix.quoteField"),
                                field.start(), field.end() - field.start(), Dialect.quote(field.value()))));
            }
        }
    }

    // a blank line between the rows, which a table of one column reads as an empty value
    private static Diagnostic blank(final String text, final Table.Row row) {
        final var fix = row.end() < text.length()
                ? Fix.delete(Texts.get("fix.removeLine"), row.start(), 1)
                : Fix.delete(Texts.get("fix.removeLine"), row.start() - 1, 1);
        return new Diagnostic(row.start(), 0, Severity.WARNING, Texts.get("diagnostic.blank")).withFixes(fix);
    }

    // another number of fields than the heading: marks the fields too many, or the end of a row that lacks some
    private static Diagnostic count(final String text, final Dialect dialect, final Table.Row row, final int width) {
        final var fields = row.fields();
        final var message = Texts.format("diagnostic.fields", String.valueOf(fields.size()), String.valueOf(width));
        if (fields.size() < width) {
            final var missing = String.valueOf(dialect.delimiter()).repeat(width - fields.size());
            return new Diagnostic(row.end(), 0, Severity.WARNING, message)
                    .withFixes(Fix.insert(Texts.get("fix.addFields"), row.end(), missing));
        }
        final var start = fields.get(width).start();
        final var diagnostic = new Diagnostic(start, row.end() - start, Severity.WARNING, message);
        final var cut = fields.get(width - 1).end();
        if (text.substring(cut, row.end()).chars().allMatch(c -> c == dialect.delimiter() || c == ' ')) {
            return diagnostic.withFixes(Fix.delete(Texts.get("fix.removeFields"), cut, row.end() - cut));
        }
        return diagnostic;
    }
}
