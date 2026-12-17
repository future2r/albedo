package name.ulbricht.albedo.lang.markdown;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

import name.ulbricht.albedo.lang.markdown.LineScanner.Kind;
import name.ulbricht.albedo.lang.markdown.LineScanner.Line;
import name.ulbricht.albedo.lang.markdown.LineScanner.State;

/// A whole Markdown text, line by line as [LineScanner] sees it, with its headings.
final class Document {

    private static final Pattern LABEL = Pattern.compile("(?s)\\[((?:[^\\]\\\\]|\\\\.){1,999}+)\\]:");

    // the line that ends the front matter
    private static final Pattern FRONT_MATTER_END = Pattern.compile("\n(?:---|\\.\\.\\.)(?=\n|\\z)");

    private final String text;

    private final List<Entry> lines;

    private Document(final String text, final List<Entry> lines) {
        this.text = text;
        this.lines = lines;
    }

    /// Tells whether a text starts with front matter: a first line `---` and a later line `---` or `...`, without
    /// which the first one is a thematic break.
    ///
    /// @param text the text; lines are separated by `\n`
    /// @return `true` if it does
    static boolean hasFrontMatter(final String text) {
        return text.startsWith("---\n") && FRONT_MATTER_END.matcher(text).find();
    }

    /// Reads a text.
    ///
    /// @param text the text; lines are separated by `\n`
    /// @return the document
    static Document parse(final String text) {
        final var lines = new ArrayList<Entry>();
        var state = hasFrontMatter(text) ? LineScanner.START : LineScanner.BODY;
        var offset = 0;
        var index = 0;
        while (offset <= text.length()) {
            final var end = text.indexOf('\n', offset);
            final var line = text.substring(offset, end < 0 ? text.length() : end);
            final var result = LineScanner.scan(line, state);
            lines.add(new Entry(index, offset, line, result.line(), result.next()));
            state = result.next();
            if (end < 0) {
                break;
            }
            offset = end + 1;
            index++;
        }
        return new Document(text, List.copyOf(lines));
    }

    /// Returns the text.
    ///
    /// @return the text; lines are separated by `\n`
    String text() {
        return this.text;
    }

    /// Returns the lines.
    ///
    /// @return the lines, in their order
    List<Entry> lines() {
        return this.lines;
    }

    /// Tells whether a line goes on with the paragraph of the line before it; such a line belongs to the same list
    /// item, however it is indented.
    ///
    /// @param lines the lines of a document
    /// @param index the index of the line
    /// @return `true` if it does
    static boolean continuesParagraph(final List<Entry> lines, final int index) {
        return index > 0 && lines.get(index).line().kind() == Kind.TEXT && lines.get(index - 1).next().open();
    }

    /// Returns the headings, those that start with `#` and those underlined by `=` or `-`.
    ///
    /// @return the headings, in their order
    List<Heading> headings() {
        final var headings = new ArrayList<Heading>();
        for (final var entry : this.lines) {
            final var line = entry.line();
            if (line.kind() == Kind.HEADING) {
                headings.add(new Heading(entry.index(), entry.index(), line.level(),
                        entry.text().substring(line.contentStart(), line.contentEnd()), entry.offset(),
                        entry.offset() + line.contentStart()));
            } else if (line.kind() == Kind.UNDERLINE) {
                var first = entry.index() - 1;
                while (continuesParagraph(this.lines, first)) {
                    first--;
                }
                final var start = this.lines.get(first);
                final var from = start.line().innermost().contentStart();
                final var title = new StringBuilder(start.text().substring(from).strip());
                for (var at = first + 1; at < entry.index(); at++) {
                    title.append(' ').append(this.lines.get(at).text().strip());
                }
                headings.add(new Heading(first, entry.index(), line.level(), title.toString(), start.offset(),
                        start.offset() + from));
            }
        }
        return List.copyOf(headings);
    }

    /// Returns the label of a link reference definition, as links refer to it.
    ///
    /// @param entry a line that is a definition
    /// @return the label, normalized by [#normalize(String)]
    static String label(final Entry entry) {
        final var matcher = LABEL.matcher(entry.text()).region(entry.line().contentStart(), entry.text().length());
        return matcher.lookingAt() ? normalize(matcher.group(1)) : "";
    }

    /// Normalizes a label the way CommonMark compares them: case folded, white space collapsed.
    ///
    /// @param label the label
    /// @return the normalized label
    static String normalize(final String label) {
        return label.strip().replaceAll("\\s+", " ").toLowerCase(Locale.ROOT);
    }

    /// One line of the text.
    ///
    /// @param index the index of the line, from 0
    /// @param offset the index of its first character in the text
    /// @param text the line, without its line separator
    /// @param line what the line is
    /// @param next the state after the line
    record Entry(int index, int offset, String text, Line line, State next) {

        /// Returns the index after the line, before its line separator.
        ///
        /// @return the end of the line in the text
        int end() {
            return this.offset + this.text.length();
        }
    }

    /// A heading.
    ///
    /// @param first the index of its first line
    /// @param last the index of its last line, the underline of an underlined heading
    /// @param level the level, 1 to 6
    /// @param title the title as written, with its inline markup
    /// @param offset the index of the start of its first line in the text
    /// @param titleOffset the index of the first character of the title in the text
    record Heading(int first, int last, int level, String title, int offset, int titleOffset) {
    }
}
