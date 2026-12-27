package name.ulbricht.albedo.lang.markdown;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.regex.Pattern;

import name.ulbricht.albedo.lang.markdown.Document.Entry;
import name.ulbricht.albedo.lang.markdown.LineScanner.Kind;
import name.ulbricht.albedo.spi.FormatOption;
import name.ulbricht.albedo.spi.FormatSettings;
import name.ulbricht.albedo.spi.Formatter;

/// Lays out a Markdown text without changing what it shows: white space at the end of lines goes (a hard line break
/// keeps its two spaces), several blank lines become one, headings, fences and thematic breaks outside of lists and
/// quotes get a blank line around them, headings that start with `#` get a single space and lose their closing
/// `#`, and ordered lists are numbered on ([Numbering]). Options write every bullet as `-`, unless that makes an
/// item something else, write underlined headings with `#` and align the columns of tables. Code blocks, HTML and front
/// matter stay as they are.
final class MarkdownFormatter implements Formatter {

    /// Write every bullet as `-`.
    static final FormatOption<Boolean> DASHES = FormatOption.flag("dash-bullets", Texts.get("option.dashes"), true);

    /// Write underlined headings with `#`.
    static final FormatOption<Boolean> ATX = FormatOption.flag("atx-headings", Texts.get("option.atx"), true);

    /// Align the columns of tables.
    static final FormatOption<Boolean> TABLES = FormatOption.flag("align-tables", Texts.get("option.tables"), true);

    // what would be read as the closing `#` of a heading
    private static final Pattern CLOSING = Pattern.compile("(?<![^ \\t])#+\\z");

    @Override
    public List<FormatOption<?>> options() {
        return List.of(DASHES, ATX, TABLES);
    }

    @Override
    public String format(final String text, final FormatSettings settings) {
        return Numbering.apply(new Run(Document.parse(text), settings).format());
    }

    /// The work on one text.
    private static final class Run {

        private final Document document;

        private final boolean dashes;

        private final boolean atx;

        private final boolean tables;

        private final List<String> out = new ArrayList<>();

        /// The last items of the lists around the current line, the innermost first.
        private final Deque<Item> items = new ArrayDeque<>();

        private boolean blankAfter;

        private int paragraph = -1;

        // the index after the blank lines looked at last, and whether they lie in an indented code block
        private int blankEnd;

        private boolean blankCode;

        Run(final Document document, final FormatSettings settings) {
            this.document = document;
            this.dashes = settings.get(DASHES) && document.lines().stream().noneMatch(Run::changesWithDash);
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
            if (!this.out.isEmpty() && this.out.get(0).equals("---") && startsFrontMatter()) {
                this.out.add(0, "");
            }
            final var result = String.join("\n", this.out);
            return this.document.text().endsWith("\n") && !result.isEmpty() ? result + "\n" : result;
        }

        /// Tells whether the thematic break that the written text starts with needs a blank line before it, so that
        /// it does not become the start of front matter.
        private boolean startsFrontMatter() {
            final var first = this.document.lines().get(0);
            return first.line().kind() != Kind.FRONT_MATTER && (!first.text().equals("---")
                    || Document.hasFrontMatter(String.join("\n", this.out)));
        }

        /// Tells whether a line is an item that would be something else with `-` as its bullet, or with the `*` that
        /// keeps two lists apart: a thematic break, such as `* ---`, or the row of dashes of a table, such as `* |`.
        private static boolean changesWithDash(final Entry entry) {
            final var written = new StringBuilder(entry.text());
            // the first bullet that only bullets follow
            var start = -1;
            for (var line = entry.line(); line != null && line.kind() == Kind.ITEM; line = line.inner()) {
                if (Character.isDigit(written.charAt(line.markerStart()))) {
                    start = -1;
                } else {
                    start = start < 0 ? line.markerStart() : start;
                    written.setCharAt(line.markerStart(), '-');
                }
            }
            if (start < 0) {
                return false;
            }
            final var dash = written.substring(start);
            return LineScanner.isBreak(dash) || Tables.delimiter(dash) || LineScanner.isBreak("*" + dash.substring(1));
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
                    add(stripped(text));
                }
                case FENCE_CLOSE -> {
                    add(stripped(text));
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
                    add(stripped(text));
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
            if (!text.isBlank() && line.kind() != Kind.ITEM && !Document.continuesParagraph(lines, index)) {
                leave(entry.next().contentBefore(Integer.MAX_VALUE));
            }
            return index + 1;
        }

        private void heading(final String indent, final int level, final String title, final boolean top) {
            if (top) {
                blankBefore();
            }
            add(indent + "#".repeat(level) + (title.isEmpty() ? "" : " " + CLOSING.matcher(title)
                    .replaceFirst("\\\\$0")));
            this.blankAfter = top;
        }

        private void underline(final Entry entry, final boolean top) {
            if (this.atx && top && this.paragraph >= 0) {
                final var title = new StringBuilder();
                for (final var part : this.out.subList(this.paragraph, this.out.size())) {
                    title.append(title.isEmpty() ? "" : " ").append(part.strip());
                }
                // a hard line break has no place in a heading of one line
                if (title.indexOf("  ") < 0 && this.out.subList(this.paragraph, this.out.size()).stream()
                        .allMatch(part -> LineScanner.indentation(part) == 0 && !part.endsWith("  ")
                                && !part.endsWith("\\"))) {
                    this.out.subList(this.paragraph, this.out.size()).clear();
                    this.paragraph = -1;
                    this.blankAfter = false;
                    heading("", entry.line().level(), title.toString(), true);
                    return;
                }
            }
            this.paragraph = -1;
            add(stripped(entry.text()));
            this.blankAfter = top;
        }

        /// Writes the list items that start on a line with their bullets; the numbers follow at the end.
        private String item(final Entry entry) {
            final var text = new StringBuilder(trailing(this.document.lines(), entry.index()));
            var column = entry.next().contentBefore(entry.line().level());
            for (var line = entry.line(); line != null && line.kind() == Kind.ITEM; line = line.inner()) {
                final var before = leave(column);
                final var original = text.charAt(line.markerStart());
                final var written = this.dashes && !Character.isDigit(original) ? bullet(original, before) : original;
                text.setCharAt(line.markerStart(), written);
                this.items.push(new Item(line.level(), written, original));
                column = line.level();
            }
            return text.toString();
        }

        /// Returns the bullet to write: `-`, or another one if the list before, which ends here, is written with it.
        private static char bullet(final char original, final Item before) {
            if (before == null || before.written() != '-' && before.original() != original) {
                return '-';
            }
            if (before.original() == original) {
                return before.written();
            }
            return original == '-' ? '*' : original;
        }

        /// Leaves the items whose content starts further right than a column, that of the item which goes on; returns
        /// the outermost of them, which a new item follows, or `null` if there is none.
        private Item leave(final int column) {
            Item last = null;
            while (!this.items.isEmpty() && this.items.peek().content() > column) {
                last = this.items.pop();
            }
            return last;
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
                    add(stripped(lines.get(at).text()));
                }
                return end;
            }
            final var dashes = lines.get(index).text();
            // the header may stand further right, as text of a paragraph
            final var indent = dashes.substring(0, LineScanner.indentation(dashes));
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

        /// Returns a line without white space at its end, but with two spaces where they break the line, and with one
        /// after a backslash, which would break the line without it.
        private static String trailing(final List<Entry> lines, final int index) {
            final var text = lines.get(index).text();
            final var kind = lines.get(index).line().innermost().kind();
            if (kind == Kind.HTML || kind == Kind.COMMENT) {
                return text;
            }
            final var stripped = stripped(text);
            final var next = index + 1 < lines.size() ? lines.get(index + 1).line().kind() : Kind.BLANK;
            final var state = lines.get(index).next();
            if (!(next == Kind.TEXT && state.open() || next == Kind.QUOTE && state.lazy())) {
                return stripped;
            }
            if (text.length() - stripped.length() >= 2 && text.endsWith("  ")) {
                return stripped + "  ";
            }
            final var backslash = text.length() > stripped.length() && Tables.escaped(text, stripped.length());
            return backslash ? stripped + " " : stripped;
        }

        private static String stripped(final String text) {
            return text.substring(0, LineScanner.end(text));
        }

        /// Tells whether a blank line lies between two lines of an indented code block, which it belongs to.
        private boolean insideCode(final List<Entry> lines, final int index) {
            if (index >= this.blankEnd) {
                this.blankEnd = index + 1;
                while (this.blankEnd < lines.size() && lines.get(this.blankEnd).line().kind() == Kind.BLANK) {
                    this.blankEnd++;
                }
                this.blankCode = index > 0 && this.blankEnd < lines.size()
                        && lines.get(index - 1).line().kind() == Kind.INDENTED_CODE
                        && lines.get(this.blankEnd).line().kind() == Kind.INDENTED_CODE;
            }
            return this.blankCode;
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

    /// The last item of a list.
    ///
    /// @param content the column of its content
    /// @param written the bullet written
    /// @param original the bullet it replaced, or the first digit of its number
    private record Item(int content, char written, char original) {
    }
}
