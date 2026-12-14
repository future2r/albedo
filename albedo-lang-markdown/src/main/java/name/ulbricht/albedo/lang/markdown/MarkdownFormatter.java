package name.ulbricht.albedo.lang.markdown;

import java.util.ArrayList;
import java.util.List;
import java.util.TreeMap;
import java.util.regex.Pattern;

import name.ulbricht.albedo.lang.markdown.Document.Entry;
import name.ulbricht.albedo.lang.markdown.LineScanner.Kind;
import name.ulbricht.albedo.spi.FormatOption;
import name.ulbricht.albedo.spi.FormatSettings;
import name.ulbricht.albedo.spi.Formatter;

/// Lays out a Markdown text without changing what it shows: white space at the end of lines goes (a hard line break
/// keeps its two spaces), several blank lines become one, headings, fences and thematic breaks outside of lists and
/// quotes get a blank line around them, headings that start with `#` get a single space and lose their closing
/// `#`, and ordered lists are numbered on. Options write every bullet as `-`, write underlined headings with `#`
/// and align the columns of tables. Code blocks, HTML and front matter stay as they are.
final class MarkdownFormatter implements Formatter {

    /// Write every bullet as `-`.
    static final FormatOption<Boolean> DASHES = FormatOption.flag("dash-bullets", Texts.get("option.dashes"), true);

    /// Write underlined headings with `#`.
    static final FormatOption<Boolean> ATX = FormatOption.flag("atx-headings", Texts.get("option.atx"), true);

    /// Align the columns of tables.
    static final FormatOption<Boolean> TABLES = FormatOption.flag("align-tables", Texts.get("option.tables"), true);

    private static final Pattern ORDERED = Pattern.compile("(\\d{1,9})([.)])");

    @Override
    public List<FormatOption<?>> options() {
        return List.of(DASHES, ATX, TABLES);
    }

    @Override
    public String format(final String text, final FormatSettings settings) {
        return new Run(Document.parse(text), settings).format();
    }

    /// The work on one text.
    private static final class Run {

        private final Document document;

        private final boolean dashes;

        private final boolean atx;

        private final boolean tables;

        private final List<String> out = new ArrayList<>();

        /// The bullet of the current list at a column: the one written and the one it replaced.
        private final TreeMap<Integer, char[]> bullets = new TreeMap<>();

        /// The next number of the current ordered list at a column, and its delimiter.
        private final TreeMap<Integer, String[]> numbers = new TreeMap<>();

        private boolean blankAfter;

        private int paragraph = -1;

        Run(final Document document, final FormatSettings settings) {
            this.document = document;
            this.dashes = settings.get(DASHES);
            this.atx = settings.get(ATX);
            this.tables = settings.get(TABLES);
        }

        String format() {
            final var lines = this.document.lines();
            var index = 0;
            while (index < lines.size()) {
                index = line(lines, index);
            }
            while (!this.out.isEmpty() && this.out.get(this.out.size() - 1).isEmpty()) {
                this.out.remove(this.out.size() - 1);
            }
            final var result = String.join("\n", this.out);
            return this.document.text().endsWith("\n") && !result.isEmpty() ? result + "\n" : result;
        }

        /// Writes the line at an index and returns the index of the next line to write.
        private int line(final List<Entry> lines, final int index) {
            final var entry = lines.get(index);
            final var line = entry.line();
            final var text = entry.text();
            final var top = line.markerStart() == 0;
            if (line.kind() != Kind.TEXT && line.kind() != Kind.UNDERLINE) {
                this.paragraph = -1;
            }
            switch (line.kind()) {
                case BLANK -> {
                    if (insideCode(lines, index)) {
                        this.out.add(text);
                    } else if (!this.out.isEmpty() && !this.out.get(this.out.size() - 1).isEmpty()) {
                        this.out.add("");
                    }
                    this.blankAfter = false;
                }
                case FRONT_MATTER, FENCE_CODE, INDENTED_CODE, HTML, COMMENT -> add(text);
                case FENCE_OPEN -> {
                    if (top) {
                        blankBefore();
                    }
                    add(text.stripTrailing());
                }
                case FENCE_CLOSE -> {
                    add(text.stripTrailing());
                    this.blankAfter = top;
                }
                case HEADING -> {
                    final var title = text.substring(line.contentStart(), line.contentEnd());
                    heading(text.substring(0, line.markerStart()), line.level(), title, top);
                }
                case UNDERLINE -> underline(entry, top);
                case BREAK -> {
                    if (top) {
                        blankBefore();
                    }
                    add(text.stripTrailing());
                    this.blankAfter = top;
                }
                case ITEM -> add(item(entry));
                case TABLE_DELIMITER -> {
                    return table(lines, index);
                }
                case TEXT -> {
                    if (this.paragraph < 0) {
                        this.paragraph = this.out.size();
                    }
                    add(trailing(lines, index));
                }
                default -> add(trailing(lines, index));
            }
            if (line.kind() != Kind.BLANK && line.kind() != Kind.ITEM) {
                forget(LineScanner.indentation(text));
            }
            return index + 1;
        }

        private void heading(final String indent, final int level, final String title, final boolean top) {
            if (top) {
                blankBefore();
            }
            add(indent + "#".repeat(level) + (title.isEmpty() ? "" : " " + title));
            this.blankAfter = top;
        }

        private void underline(final Entry entry, final boolean top) {
            if (this.atx && top && this.paragraph >= 0) {
                final var title = new StringBuilder();
                for (final var part : this.out.subList(this.paragraph, this.out.size())) {
                    title.append(title.isEmpty() ? "" : " ").append(part.strip());
                }
                if (title.indexOf("  ") < 0 && this.out.subList(this.paragraph, this.out.size()).stream()
                        .allMatch(part -> LineScanner.indentation(part) == 0)) {
                    this.out.subList(this.paragraph, this.out.size()).clear();
                    this.paragraph = -1;
                    this.blankAfter = false;
                    heading("", entry.line().level(), title.toString(), true);
                    return;
                }
            }
            this.paragraph = -1;
            add(entry.text().stripTrailing());
            this.blankAfter = top;
        }

        /// Writes a list item with its bullet or its number.
        private String item(final Entry entry) {
            final var line = entry.line();
            final var text = trailing(this.document.lines(), entry.index());
            final var column = line.markerStart();
            this.bullets.tailMap(column, false).clear();
            this.numbers.tailMap(column, false).clear();
            final var marker = text.substring(line.markerStart(), line.markerEnd());
            final var ordered = ORDERED.matcher(marker);
            if (ordered.matches()) {
                this.bullets.remove(column);
                final var current = this.numbers.get(column);
                final var own = ordered.group(1);
                final var number = current != null && current[1].equals(ordered.group(2)) ? current[0] : own;
                final var written = number.length() == own.length() ? number : own;
                this.numbers.put(column, new String[] {Long.toString(Long.parseLong(written) + 1), ordered.group(2)});
                return text.substring(0, column) + written + text.substring(column + own.length());
            }
            this.numbers.remove(column);
            final var original = marker.charAt(0);
            final var current = this.bullets.get(column);
            final char written;
            if (current != null && current[1] == original) {
                written = current[0];
            } else if (this.dashes && (current == null || current[0] != '-')) {
                written = '-';
            } else {
                written = original;
            }
            this.bullets.put(column, new char[] {written, original});
            return text.substring(0, column) + written + text.substring(column + 1);
        }

        /// Ends the lists whose items a line at an indentation does not continue.
        private void forget(final int indentation) {
            this.bullets.tailMap(indentation, true).clear();
            this.numbers.tailMap(indentation, true).clear();
        }

        /// Writes a table from its header, which was written already, to its last row; returns the next index.
        private int table(final List<Entry> lines, final int index) {
            var end = index + 1;
            while (end < lines.size() && lines.get(end).line().kind() == Kind.TABLE_ROW) {
                end++;
            }
            this.paragraph = -1;
            final var header = this.out.get(this.out.size() - 1);
            if (!this.tables) {
                for (var at = index; at < end; at++) {
                    add(lines.get(at).text().stripTrailing());
                }
                return end;
            }
            final var indent = header.substring(0, LineScanner.indentation(header));
            final var rows = new ArrayList<String>();
            rows.add(header.strip());
            for (var at = index; at < end; at++) {
                rows.add(lines.get(at).text().strip());
            }
            this.out.remove(this.out.size() - 1);
            for (final var row : Tables.align(rows)) {
                add(indent + row);
            }
            return end;
        }

        /// Returns a line without white space at its end, but with two spaces where they break the line.
        private static String trailing(final List<Entry> lines, final int index) {
            final var text = lines.get(index).text();
            final var stripped = text.stripTrailing();
            final var spaces = text.length() - stripped.length() >= 2 && text.endsWith("  ");
            final var next = index + 1 < lines.size() ? lines.get(index + 1).line().kind() : Kind.BLANK;
            final var continued = next == Kind.TEXT
                    || next == Kind.QUOTE && lines.get(index).line().kind() == Kind.QUOTE;
            return spaces && continued && !stripped.isEmpty() ? stripped + "  " : stripped;
        }

        /// Tells whether a blank line lies between two lines of an indented code block, which it belongs to.
        private static boolean insideCode(final List<Entry> lines, final int index) {
            var before = index - 1;
            while (before >= 0 && lines.get(before).line().kind() == Kind.BLANK) {
                before--;
            }
            var after = index + 1;
            while (after < lines.size() && lines.get(after).line().kind() == Kind.BLANK) {
                after++;
            }
            return before >= 0 && after < lines.size() && lines.get(before).line().kind() == Kind.INDENTED_CODE
                    && lines.get(after).line().kind() == Kind.INDENTED_CODE;
        }

        private void blankBefore() {
            if (!this.out.isEmpty() && !this.out.get(this.out.size() - 1).isEmpty()) {
                this.out.add("");
            }
        }

        private void add(final String line) {
            final var after = this.blankAfter && !this.out.isEmpty() && !this.out.get(this.out.size() - 1).isEmpty();
            if (after && !line.isEmpty()) {
                this.out.add("");
            }
            this.blankAfter = false;
            this.out.add(line);
        }
    }
}
