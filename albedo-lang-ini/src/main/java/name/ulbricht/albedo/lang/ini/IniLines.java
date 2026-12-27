package name.ulbricht.albedo.lang.ini;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

import name.ulbricht.albedo.spi.Fix;

/// The lines of an INI text.
///
/// White space around a line does not count. A line that starts with `;` or `#` is a comment, one that starts with
/// `[` heads a section up to the last `]`, and one with a separator before which a key stands is an entry; its key and
/// value are what stands before and after the separator, without the white space around them. Any other line is not
/// valid. A comment after a value is part of the value.
///
/// In INI files, as Python's `configparser` reads them, a line that is indented deeper than the entry above it goes on
/// with the value of that entry; comments and blank lines between them do not end the value, any other line does.
/// Blank lines belong to the value only if such a line follows them. EditorConfig files have no such lines.
final class IniLines {

    /// The state between lines when no value goes on.
    static final int NO_ENTRY = -1;

    private IniLines() {
    }

    /// Parses a text.
    ///
    /// @param text the text; lines are separated by `\n`
    /// @param dialect the dialect
    /// @return the lines, one for each line of the text, so an empty text has one blank line
    static List<Line> parse(final String text, final Dialect dialect) {
        final var lines = new ArrayList<Line>();
        var start = 0;
        var number = 0;
        var indent = NO_ENTRY;
        while (true) {
            final var newline = text.indexOf('\n', start);
            final var end = newline < 0 ? text.length() : newline;
            final var line = parse(text, number, start, end, dialect, indent);
            lines.add(line);
            indent = next(line, indent);
            if (newline < 0) {
                return lines;
            }
            start = newline + 1;
            number++;
        }
    }

    /// Returns the state after a line: the indentation of the entry whose value may go on in the next line.
    ///
    /// @param line the line
    /// @param indent the state before the line
    /// @return the state after it; [#NO_ENTRY] if no value goes on
    static int next(final Line line, final int indent) {
        return switch (line) {
            case Entry entry -> entry.keyStart() - entry.start();
            case Continuation _, Comment _, Blank _ -> indent;
            default -> NO_ENTRY;
        };
    }

    /// Parses one line of a text.
    ///
    /// @param text the text
    /// @param number the index of the line
    /// @param start the offset of its first character
    /// @param end the offset after its last character, without the line separator
    /// @param dialect the dialect
    /// @param indent the indentation of the entry whose value may go on in this line; [#NO_ENTRY] if none
    /// @return the line
    static Line parse(final String text, final int number, final int start, final int end, final Dialect dialect,
            final int indent) {
        final var content = skipSpace(text, start, end);
        final var contentEnd = skipSpaceBack(text, content, end);
        if (content == contentEnd) {
            return new Blank(number, start, end);
        }
        final var first = text.charAt(content);
        if (first == ';' || first == '#') {
            return new Comment(number, start, end, content);
        }
        if (dialect.continues() && indent != NO_ENTRY && content - start > indent) {
            return new Continuation(number, start, end, content, contentEnd);
        }
        if (first == '[') {
            final var close = text.lastIndexOf(']', contentEnd - 1);
            final var closing = close > content ? close : -1;
            final var name = text.substring(content + 1, closing < 0 ? contentEnd : closing);
            return new Section(number, start, end, content, closing, contentEnd, name);
        }
        var separator = content;
        while (separator < contentEnd && !dialect.separates(text.charAt(separator))) {
            separator++;
        }
        if (separator == contentEnd || separator == content) {
            return new Invalid(number, start, end, content, contentEnd);
        }
        final var keyEnd = skipSpaceBack(text, content, separator);
        final var valueStart = skipSpace(text, separator + 1, contentEnd);
        return new Entry(number, start, end, content, keyEnd, separator, valueStart, contentEnd,
                text.substring(content, keyEnd), text.substring(valueStart, contentEnd));
    }

    // the index of the first character between two indexes that is not white space
    private static int skipSpace(final String text, final int from, final int to) {
        var index = from;
        while (index < to && Character.isWhitespace(text.charAt(index))) {
            index++;
        }
        return index;
    }

    // the index after the last character between two indexes that is not white space
    private static int skipSpaceBack(final String text, final int from, final int to) {
        var index = to;
        while (index > from && Character.isWhitespace(text.charAt(index - 1))) {
            index--;
        }
        return index;
    }

    /// Splits lines into the preamble and the sections.
    ///
    /// @param lines the lines of a text
    /// @return the groups: first the lines before the first section, which may be none, then each section
    static List<Group> groups(final List<Line> lines) {
        final var groups = new ArrayList<Group>();
        Section header = null;
        var body = new ArrayList<Line>();
        for (final var line : lines) {
            if (line instanceof final Section section) {
                groups.add(new Group(Optional.ofNullable(header), body));
                header = section;
                body = new ArrayList<>();
            } else {
                body.add(line);
            }
        }
        groups.add(new Group(Optional.ofNullable(header), body));
        return groups;
    }

    /// Returns a fix that removes a line with its line separator, or the separator before it if it is the last one.
    ///
    /// @param title the label of the fix
    /// @param text the text
    /// @param line the line
    /// @return the fix
    static Fix removal(final String title, final String text, final Line line) {
        return removal(title, text, line, line);
    }

    /// Returns a fix that removes lines with their line separator, or the separator before them if they end the text.
    ///
    /// @param title the label of the fix
    /// @param text the text
    /// @param first the first line to remove
    /// @param last the last line to remove; the first one or a later one
    /// @return the fix
    static Fix removal(final String title, final String text, final Line first, final Line last) {
        if (last.end() < text.length()) {
            return Fix.delete(title, first.start(), last.end() + 1 - first.start());
        }
        final var start = Math.max(0, first.start() - 1);
        return Fix.delete(title, start, last.end() - start);
    }

    /// Finds the last line of an entry: the entry itself or the last line its value goes on in.
    ///
    /// @param lines the lines of the text
    /// @param entry an entry of these lines
    /// @return the last line of the entry
    static Line last(final List<Line> lines, final Entry entry) {
        Line last = entry;
        for (var index = entry.number() + 1; index < lines.size(); index++) {
            final var line = lines.get(index);
            if (line instanceof Continuation) {
                last = line;
            } else if (!(line instanceof Comment) && !(line instanceof Blank)) {
                break;
            }
        }
        return last;
    }

    /// Returns a key, a value or a section name as it is compared: in lower case.
    ///
    /// @param name the name
    /// @return the name to compare
    static String normalize(final String name) {
        return name.strip().toLowerCase(Locale.ROOT);
    }

    /// One line of a text.
    sealed interface Line permits Blank, Comment, Section, Entry, Continuation, Invalid {

        /// Returns the index of the line.
        ///
        /// @return the index, from 0
        int number();

        /// Returns the offset of the first character of the line.
        ///
        /// @return the offset
        int start();

        /// Returns the offset after the last character of the line, without its line separator.
        ///
        /// @return the offset
        int end();
    }

    /// A line without anything but white space.
    ///
    /// @param number the index of the line
    /// @param start the offset of its first character
    /// @param end the offset after its last character
    record Blank(int number, int start, int end) implements Line {
    }

    /// A comment.
    ///
    /// @param number the index of the line
    /// @param start the offset of its first character
    /// @param end the offset after its last character
    /// @param content the offset of the `;` or `#`
    record Comment(int number, int start, int end, int content) implements Line {
    }

    /// The head of a section.
    ///
    /// @param number the index of the line
    /// @param start the offset of its first character
    /// @param end the offset after its last character
    /// @param open the offset of the `[`
    /// @param close the offset of the last `]`; -1 if the name is not closed
    /// @param contentEnd the offset after the last character that is not white space
    /// @param name the name between the brackets, as written
    record Section(int number, int start, int end, int open, int close, int contentEnd, String name)
            implements Line {

        /// Tells whether the name is closed by a `]`.
        ///
        /// @return `true` if it is
        boolean closed() {
            return this.close >= 0;
        }

        /// Returns the offset of the first character of the name.
        ///
        /// @return the offset
        int nameStart() {
            return this.open + 1;
        }

        /// Returns the offset after the last character of the name.
        ///
        /// @return the offset
        int nameEnd() {
            return closed() ? this.close : this.contentEnd;
        }
    }

    /// A key with its value.
    ///
    /// @param number the index of the line
    /// @param start the offset of its first character
    /// @param end the offset after its last character
    /// @param keyStart the offset of the first character of the key
    /// @param keyEnd the offset after the last character of the key
    /// @param separator the offset of the separator
    /// @param valueStart the offset of the first character of the value
    /// @param valueEnd the offset after the last character of the value
    /// @param key the key
    /// @param value the value; empty if there is none
    record Entry(int number, int start, int end, int keyStart, int keyEnd, int separator, int valueStart,
            int valueEnd, String key, String value) implements Line {
    }

    /// A line in which the value of the entry above goes on.
    ///
    /// @param number the index of the line
    /// @param start the offset of its first character
    /// @param end the offset after its last character
    /// @param content the offset of the first character that is not white space
    /// @param contentEnd the offset after the last character that is not white space
    record Continuation(int number, int start, int end, int content, int contentEnd) implements Line {
    }

    /// A line that is neither blank nor a comment, a section or an entry.
    ///
    /// @param number the index of the line
    /// @param start the offset of its first character
    /// @param end the offset after its last character
    /// @param content the offset of the first character that is not white space
    /// @param contentEnd the offset after the last character that is not white space
    record Invalid(int number, int start, int end, int content, int contentEnd) implements Line {
    }

    /// The lines before the first section, or a section with the lines up to the next one.
    ///
    /// @param header the head of the section; empty for the lines before the first section
    /// @param body the lines after the head
    record Group(Optional<Section> header, List<Line> body) {

        /// Copies the lines.
        ///
        /// @param header the head of the section
        /// @param body the lines after the head
        Group {
            body = List.copyOf(body);
        }

        /// Returns the entries of the group.
        ///
        /// @return the entries, in order
        List<Entry> entries() {
            return this.body.stream().filter(Entry.class::isInstance).map(Entry.class::cast).toList();
        }
    }
}
