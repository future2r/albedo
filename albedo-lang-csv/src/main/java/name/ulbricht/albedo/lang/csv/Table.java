package name.ulbricht.albedo.lang.csv;

import java.util.ArrayList;
import java.util.List;

/// The rows of a table text with their fields and where they stand. It reads every text: a quote without its partner
/// runs to the end of the text, a quote in a field without quotes is part of the value, and text after a closing quote
/// is added to the value; the validator marks these places.
///
/// @param dialect the dialect the text was read with
/// @param rows the rows, in the order of the text; a final line break starts no row
record Table(Dialect dialect, List<Row> rows) {

    /// Copies the rows.
    ///
    /// @param dialect the dialect
    /// @param rows the rows
    Table {
        rows = List.copyOf(rows);
    }

    /// Reads a text.
    ///
    /// @param text the text; lines are separated by `\n`
    /// @param dialect the dialect
    /// @return the table
    static Table read(final String text, final Dialect dialect) {
        final var rows = new ArrayList<Row>();
        final var length = text.length();
        var index = 0;
        while (index < length) {
            final var start = index;
            final var fields = new ArrayList<Field>();
            while (true) {
                final var field = field(text, index, dialect);
                fields.add(field);
                index = field.end();
                if (index < length && text.charAt(index) == dialect.delimiter()) {
                    index++;
                } else {
                    break;
                }
            }
            rows.add(new Row(start, index, fields));
            // the line break after the row
            index++;
        }
        return new Table(dialect, rows);
    }

    /// Returns the heading: the first row.
    ///
    /// @return the first row, or `null` for an empty text
    Row heading() {
        return this.rows.isEmpty() ? null : this.rows.getFirst();
    }

    /// Tells whether a quote has no partner.
    ///
    /// @return the first quoted field without its closing quote, or `null` if there is none
    Field unclosed() {
        for (final var row : this.rows) {
            for (final var field : row.fields()) {
                if (field.quoted() && !field.closed()) {
                    return field;
                }
            }
        }
        return null;
    }

    private static Field field(final String text, final int start, final Dialect dialect) {
        final var length = text.length();
        var open = start;
        while (open < length && dialect.blank(text.charAt(open))) {
            open++;
        }
        if (open < length && text.charAt(open) == Dialect.QUOTE) {
            return quoted(text, start, open, dialect);
        }
        final var end = endOfField(text, start, dialect);
        return new Field(start, end, -1, -1, text.substring(start, end));
    }

    private static Field quoted(final String text, final int start, final int open, final Dialect dialect) {
        final var length = text.length();
        final var value = new StringBuilder();
        var index = open + 1;
        while (index < length) {
            final var c = text.charAt(index);
            if (c == Dialect.QUOTE) {
                if (index + 1 < length && text.charAt(index + 1) == Dialect.QUOTE) {
                    value.append(c);
                    index += 2;
                    continue;
                }
                final var end = endOfField(text, index + 1, dialect);
                final var rest = text.substring(index + 1, end);
                if (!rest.isBlank()) {
                    value.append(rest);
                }
                return new Field(start, end, open, index, value.toString());
            }
            value.append(c);
            index++;
        }
        return new Field(start, length, open, -1, value.toString());
    }

    private static int endOfField(final String text, final int from, final Dialect dialect) {
        var index = from;
        while (index < text.length() && text.charAt(index) != dialect.delimiter() && text.charAt(index) != '\n') {
            index++;
        }
        return index;
    }

    /// A row of the table.
    ///
    /// @param start the index of its first character
    /// @param end the index after its last character, before the line break
    /// @param fields its fields, at least one
    record Row(int start, int end, List<Field> fields) {

        /// Copies the fields.
        ///
        /// @param start the index of its first character
        /// @param end the index after its last character
        /// @param fields its fields
        Row {
            fields = List.copyOf(fields);
        }

        /// Tells whether the row is a blank line.
        ///
        /// @return `true` if it has no character
        boolean blank() {
            return this.start == this.end;
        }

        /// Returns the field around a place in the row.
        ///
        /// @param offset the index in the text
        /// @return the index of the field, or -1 if the place lies outside of the row
        int fieldAt(final int offset) {
            for (var index = 0; index < this.fields.size(); index++) {
                final var field = this.fields.get(index);
                if (field.start() <= offset && offset <= field.end()) {
                    return index;
                }
            }
            return -1;
        }
    }

    /// A field of a row.
    ///
    /// @param start the index of its first character, perhaps a blank before its opening quote
    /// @param end the index after its last character, before the delimiter or the line break
    /// @param open the index of its opening quote, or -1 if it has no quotes
    /// @param close the index of its closing quote, or -1 if it has none
    /// @param value its value, without quotes and with quotes no longer doubled
    record Field(int start, int end, int open, int close, String value) {

        /// Tells whether the field is in quotes.
        ///
        /// @return `true` if it starts with a quote
        boolean quoted() {
            return this.open >= 0;
        }

        /// Tells whether the quotes of the field are closed.
        ///
        /// @return `true` if it has a closing quote
        boolean closed() {
            return this.close >= 0;
        }

        /// Tells whether the field is in quotes with nothing but blanks around them.
        ///
        /// @param text the text of the table
        /// @return `true` if its value is what stands between the quotes
        boolean wellQuoted(final String text) {
            return quoted() && closed() && text.substring(this.close + 1, this.end).isBlank();
        }

        /// Returns the field without blanks around it: a quoted field from quote to quote, if nothing but blanks
        /// follows its closing quote, otherwise its text stripped of blanks.
        ///
        /// @param text the text of the table
        /// @return the trimmed text of the field
        String trimmed(final String text) {
            if (wellQuoted(text)) {
                return text.substring(this.open, this.close + 1);
            }
            return text.substring(this.start, this.end).strip();
        }
    }
}
