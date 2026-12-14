package name.ulbricht.albedo.lang.csv;

import name.ulbricht.albedo.spi.Match;

/// The delimiter of a table text, and how its fields are quoted, as RFC 4180 describes it: a field in double quotes
/// may hold the delimiter, line breaks and quotes, which it doubles. Blanks around a quoted field are padding; in a
/// field without quotes they belong to the value.
///
/// A CSV text separates its fields by a comma, a semicolon or a vertical bar, whichever its first line has most of
/// outside of quotes; TSV always by a tab.
///
/// @param delimiter the character between the fields of a row
record Dialect(char delimiter) {

    /// The quote around a field.
    static final char QUOTE = '"';

    /// Tab-separated values.
    static final Dialect TSV = new Dialect('\t');

    /// The delimiters of CSV, in the order in which they win a tie.
    static final String CSV_DELIMITERS = ",;|";

    // how many lines detection looks at
    private static final int DETECTED_LINES = 5;

    /// Finds the dialect of a CSV text by its first line.
    ///
    /// @param text the text; lines are separated by `\n`
    /// @return the dialect
    static Dialect csv(final CharSequence text) {
        final var end = indexOf(text, '\n', 0);
        return new Dialect(delimiterOf(text.subSequence(0, end < 0 ? text.length() : end)));
    }

    /// Finds the delimiter of a CSV line: the one of [#CSV_DELIMITERS] that it has most of outside of quotes, a comma
    /// if it has none.
    ///
    /// @param line the line
    /// @return the delimiter
    static char delimiterOf(final CharSequence line) {
        var best = CSV_DELIMITERS.charAt(0);
        var most = 0;
        for (final var candidate : CSV_DELIMITERS.toCharArray()) {
            final var count = count(line, candidate);
            if (count > most) {
                best = candidate;
                most = count;
            }
        }
        return best;
    }

    /// Rates how much the start of a text looks like a table: the first lines that are not blank, at least two, have
    /// the same number of a delimiter, at least one, outside of quotes. Lines that all start with a vertical bar are a
    /// drawn table, such as one of Markdown, not values separated by bars. Many formats could look like a table, so it
    /// is never more than possible.
    ///
    /// @param head the first characters of the text
    /// @param delimiters the delimiters to look for
    /// @return [Match#POSSIBLE] or [Match#NONE]
    static Match rate(final CharSequence head, final String delimiters) {
        final var lines = head.toString().lines().filter(line -> !line.isBlank()).limit(DETECTED_LINES + 1L)
                .toList();
        // the last line of the head may be cut off
        final var whole = lines.size() > DETECTED_LINES ? lines.subList(0, DETECTED_LINES) : lines;
        if (whole.size() < 2) {
            return Match.NONE;
        }
        for (final var delimiter : delimiters.toCharArray()) {
            final var count = count(whole.getFirst(), delimiter);
            if (count > 0 && whole.stream().allMatch(line -> count(line, delimiter) == count)
                    && !(delimiter == '|' && whole.stream().allMatch(line -> line.strip().startsWith("|")))) {
                return Match.POSSIBLE;
            }
        }
        return Match.NONE;
    }

    /// Tells whether a quote typed after a text starts a field: the line up to it holds its quotes in pairs, so it
    /// is not inside a quoted field, and it is empty or ends with the delimiter, perhaps followed by spaces. A line
    /// that goes on with a quoted field from the line before cannot be told apart this way.
    ///
    /// @param before the line up to the caret
    /// @param delimiter the delimiter
    /// @return `true` if a quote there opens a field
    static boolean opensField(final String before, final char delimiter) {
        if (before.chars().filter(c -> c == QUOTE).count() % 2 != 0) {
            return false;
        }
        var index = before.length();
        while (index > 0 && before.charAt(index - 1) == ' ') {
            index--;
        }
        return index == 0 || before.charAt(index - 1) == delimiter;
    }

    /// Tells whether a quote typed after a text of a CSV line starts a field: as [#opensField(String, char)] with the
    /// delimiter the line has clearly most of. A line with as many of one delimiter as of another, such as
    /// `Bob;Smith, `, does not tell which one separates, so a quote there gets no partner.
    ///
    /// @param before the line up to the caret
    /// @return `true` if a quote there opens a field
    static boolean opensCsvField(final String before) {
        final var delimiter = delimiterOf(before);
        final var most = count(before, delimiter);
        final var clear = most == 0 || CSV_DELIMITERS.chars()
                .allMatch(other -> other == delimiter || count(before, (char) other) < most);
        return clear && opensField(before, delimiter);
    }

    /// Tells whether a value holds one of some characters.
    ///
    /// @param value the value
    /// @param characters the characters
    /// @return `true` if it holds at least one of them
    static boolean holdsAny(final String value, final String characters) {
        return value.chars().anyMatch(c -> characters.indexOf(c) >= 0);
    }

    /// Tells whether a character is a blank around a field: a space, or a tab unless it is the delimiter.
    ///
    /// @param c the character
    /// @return `true` if it is a blank
    boolean blank(final char c) {
        return c == ' ' || c == '\t' && this.delimiter != '\t';
    }

    /// Tells whether a value needs quotes to stay one value.
    ///
    /// @param value the value
    /// @return `true` if it holds the delimiter, a quote or a line break
    boolean needsQuotes(final String value) {
        for (var index = 0; index < value.length(); index++) {
            final var c = value.charAt(index);
            if (c == this.delimiter || c == QUOTE || c == '\n' || c == '\r') {
                return true;
            }
        }
        return false;
    }

    /// Writes a value in quotes, with its quotes doubled.
    ///
    /// @param value the value
    /// @return the quoted field
    static String quote(final String value) {
        return QUOTE + value.replace("\"", "\"\"") + QUOTE;
    }

    /// Writes a value as a field: in quotes if it needs them or if every field is quoted.
    ///
    /// @param value the value
    /// @param always whether every field is quoted
    /// @return the field
    String field(final String value, final boolean always) {
        return always || needsQuotes(value) ? quote(value) : value;
    }

    // counts a character outside of quotes
    private static int count(final CharSequence line, final char wanted) {
        var count = 0;
        var quoted = false;
        for (var index = 0; index < line.length(); index++) {
            final var c = line.charAt(index);
            if (c == QUOTE) {
                quoted = !quoted;
            } else if (c == wanted && !quoted) {
                count++;
            }
        }
        return count;
    }

    private static int indexOf(final CharSequence text, final char wanted, final int from) {
        for (var index = from; index < text.length(); index++) {
            if (text.charAt(index) == wanted) {
                return index;
            }
        }
        return -1;
    }
}
