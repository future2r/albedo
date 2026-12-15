package name.ulbricht.albedo.lang.log;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.Predicate;

/// Splits a log into its entries. An entry starts with a header line (see [LogLines]) and takes every following line
/// that is no header, such as the lines of a stack trace; blank lines at its end do not count. Lines before the first
/// header belong to no entry.
///
/// `java.util.logging` writes the time stamp and the logger in one line and the level with the message in the next
/// one; such a pair is one entry.
final class Entries {

    private Entries() {
    }

    /// Finds the entries of a text.
    ///
    /// @param text the text; lines are separated by `\n`
    /// @param limit the most entries to find
    /// @return the entries, ordered by their start
    static List<Entry> parse(final String text, final int limit) {
        final var entries = new ArrayList<Entry>();
        forEach(text, entry -> {
            entries.add(entry);
            return entries.size() < limit;
        });
        return entries;
    }

    /// Hands the entries of a text to an action one by one, without keeping them, until the action wants no more.
    ///
    /// @param text the text; lines are separated by `\n`
    /// @param action receives each entry, ordered by their start; returns `false` to stop
    static void forEach(final String text, final Predicate<Entry> action) {
        Builder current = null;
        var start = 0;
        while (start <= text.length()) {
            final var newline = text.indexOf('\n', start);
            final var end = newline < 0 ? text.length() : newline;
            final var line = text.substring(start, end);
            final var header = LogLines.header(line);
            if (header.isPresent()) {
                if (current != null && current.takesLevelOf(header.get())) {
                    current.levelLine(start, header.get());
                } else {
                    if (current != null && !action.test(current.build())) {
                        return;
                    }
                    current = new Builder(text, start, header.get());
                }
            }
            if (current != null) {
                if (!line.isBlank()) {
                    current.end = end;
                }
                current.lines++;
            }
            if (newline < 0) {
                break;
            }
            start = newline + 1;
        }
        if (current != null) {
            action.test(current.build());
        }
    }

    /// Finds the entries that a range of a text touches, or the entry at a position.
    ///
    /// @param text the text; lines are separated by `\n`
    /// @param from the index of the first character of the range
    /// @param to the index after the last character of the range; `from` for a position
    /// @return the entries, ordered by their start
    static List<Entry> touching(final String text, final int from, final int to) {
        final var touched = new ArrayList<Entry>();
        forEach(text, entry -> {
            if (from == to ? entry.start() <= from && from <= entry.end() : entry.start() < to && from < entry.end()) {
                touched.add(entry);
            }
            return entry.start() <= to;
        });
        return touched;
    }

    /// One entry of a log.
    ///
    /// @param start the index of its first character
    /// @param end the index after its last character, at the end of its last line that is not blank
    /// @param timestamp the time stamp as written; empty if it has none
    /// @param level the level; empty if it names none
    /// @param message the message in the line of the level, or in its first line
    record Entry(int start, int end, String timestamp, Optional<Level> level, String message) {
    }

    private static final class Builder {

        private final String text;

        private final int start;

        private int end;

        private int lines;

        private final String timestamp;

        private final boolean jul;

        private Optional<Level> level;

        private String message;

        Builder(final String text, final int start, final LogLines.Header header) {
            this.text = text;
            this.start = start;
            this.timestamp = header.timestamp();
            this.jul = header.jul();
            this.level = header.level();
            this.message = message(start, header);
        }

        /// Tells whether a header right below the first line of `java.util.logging` is its level line, such as
        /// `SEVERE: Disk full`.
        boolean takesLevelOf(final LogLines.Header header) {
            return this.jul && this.lines == 1 && this.level.isEmpty()
                    && header.timestamp().isEmpty() && header.level().isPresent();
        }

        void levelLine(final int lineStart, final LogLines.Header header) {
            this.level = header.level();
            this.message = message(lineStart, header);
        }

        private String message(final int lineStart, final LogLines.Header header) {
            final var newline = this.text.indexOf('\n', lineStart);
            final var lineEnd = newline < 0 ? this.text.length() : newline;
            return this.text.substring(lineStart + header.messageStart(), lineEnd).strip();
        }

        Entry build() {
            return new Entry(this.start, this.end, this.timestamp, this.level, this.message);
        }
    }
}
