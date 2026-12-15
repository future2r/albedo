package name.ulbricht.albedo.lang.markdown;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

import name.ulbricht.albedo.spi.Highlighter;

/// Finds the block of each line of a Markdown text, one line after another, from the state the line before left:
/// headings, code, quotes, list items, tables, link reference definitions, HTML and paragraphs. It follows the
/// block rules of CommonMark and the tables of GitHub as far as one line and a small state allow; the highlighter,
/// the outliner, the validator and the formatter all see the text through it.
final class LineScanner {

    /// The state at the start of the text.
    static final State START = new State(true, '\0', 0, false, 0, false, 0, 0, List.of());

    private static final Pattern FENCE = Pattern.compile("(`{3,}|~{3,})(.*)");

    private static final Pattern ATX = Pattern.compile("(#{1,6})(?:[ \\t]+(.*?))?");

    private static final Pattern CLOSING = Pattern.compile("(?:^|[ \\t]+)#+[ \\t]*$");

    private static final Pattern BREAK = Pattern.compile("([-*_])(?:[ \\t]*\\1){2,}[ \\t]*");

    private static final Pattern ITEM = Pattern.compile("([-+*]|(\\d{1,9})[.)])([ \\t]+|$)");

    private static final Pattern DEFINITION = Pattern.compile("\\[(?:[^\\]\\\\]|\\\\.)+\\]:(?:[ \\t]+.*|[ \\t]*)");

    private static final Pattern TAG = Pattern.compile("</?([A-Za-z][A-Za-z0-9-]*)(?=[\\s/>]|$)");

    private static final Pattern COMPLETE_TAG = Pattern.compile(
            "</?[A-Za-z][A-Za-z0-9-]*(?:\\s+[A-Za-z_:][\\w.:-]*(?:\\s*=\\s*(?:\"[^\"]*\"|'[^']*'|[^\\s\"'=<>`]+))?)*"
                    + "\\s*/?>\\s*");

    /// The start tags of a block of HTML that runs to the line with their end tag, blank lines included.
    private static final Pattern RAW_START = Pattern.compile("(?i)<(?:pre|script|style|textarea)(?=[\\s>]|$)");

    private static final Pattern RAW_END = Pattern.compile("(?i)</(?:pre|script|style|textarea)>");

    /// The tags that start a block of HTML that runs to the next blank line.
    private static final Set<String> BLOCK_TAGS = Set.of("address", "article", "aside", "base", "blockquote",
            "body", "caption", "center", "col", "colgroup", "dd", "details", "dialog", "div", "dl", "dt", "fieldset",
            "figcaption", "figure", "footer", "form", "h1", "h2", "h3", "h4", "h5", "h6", "head", "header", "hr",
            "html", "iframe", "legend", "li", "link", "main", "menu", "nav", "ol", "p", "param", "picture", "pre",
            "script", "section", "source", "style", "summary", "table", "tbody", "td", "textarea", "tfoot", "th",
            "thead", "title", "tr", "ul");

    private LineScanner() {
    }

    /// Finds the block of a line.
    ///
    /// @param text the line, without its line separator
    /// @param state the state at the start of the line
    /// @return what the line is and the state at the start of the next line
    static Result scan(final String text, final State state) {
        if (state.frontMatter()) {
            final var end = text.equals("---") || text.equals("...");
            return result(Kind.FRONT_MATTER, 0, 0, 0, text.length(), 0, state.with(false, !end, List.of()));
        }
        if (state.start() && text.equals("---")) {
            return result(Kind.FRONT_MATTER, 0, 3, 3, 3, 0, state.with(false, true, List.of()));
        }
        if (state.fence() != '\0') {
            return inFence(text, state);
        }
        if (state.html() == 1) {
            final var next = text.contains("-->") ? 0 : 1;
            return result(Kind.COMMENT, 0, 0, 0, text.length(), 0, block(state, next, state.list()));
        }
        if (state.html() == 3) {
            return result(Kind.HTML, 0, 0, 0, text.length(), 0, block(state, raw(text), state.list()));
        }
        if (text.isBlank()) {
            return result(Kind.BLANK, 0, 0, 0, 0, 0, block(state, 0, state.list()));
        }
        if (state.html() == 2) {
            return result(Kind.HTML, 0, 0, 0, text.length(), 0, block(state, 2, state.list()));
        }
        final var at = indentation(text);
        final var indent = columns(text, at);
        // the items whose content the line stands in
        final var list = around(state, indent);
        final var own = list.isEmpty() ? indent : indent - list.getLast();
        if (state.table() > 0 && own < 4 && !startsBlock(text.substring(at))) {
            return result(Kind.TABLE_ROW, at, at, at, end(text), state.table(), new State(false, '\0', 0, false, 0,
                    false, 0, state.table(), list));
        }
        if (own >= 4 && !state.paragraph()) {
            return result(Kind.INDENTED_CODE, 0, 0, at, text.length(), 0, block(state, 0, list));
        }
        return block(text, at, own, list, state);
    }

    /// Finds a block that starts with at most three spaces.
    private static Result block(final String text, final int at, final int own, final List<Integer> list,
            final State state) {
        final var rest = text.substring(at);
        if (own < 4) {
            final var fence = FENCE.matcher(rest);
            if (fence.matches() && (fence.group(1).charAt(0) == '~' || fence.group(2).indexOf('`') < 0)) {
                final var length = fence.group(1).length();
                final var info = at + length + indentation(fence.group(2));
                return result(Kind.FENCE_OPEN, at, at + length, info, end(text), 0, new State(false,
                        fence.group(1).charAt(0), length, false, 0, false, 0, 0, list));
            }
            if (rest.startsWith("<!--")) {
                final var next = rest.indexOf("-->", 4) >= 0 ? 0 : 1;
                return result(Kind.COMMENT, at, at, at, text.length(), 0, block(state, next, list));
            }
            if (RAW_START.matcher(rest).lookingAt()) {
                return result(Kind.HTML, at, at, at, text.length(), 0, block(state, raw(rest), list));
            }
            if (startsHtml(rest, state.paragraph())) {
                return result(Kind.HTML, at, at, at, text.length(), 0, block(state, 2, list));
            }
            final var heading = ATX.matcher(rest);
            if (heading.matches()) {
                return heading(text, at, heading.group(1).length(), list, state);
            }
            if (state.paragraph() && (rest.strip().chars().allMatch(c -> c == '=')
                    || rest.strip().chars().allMatch(c -> c == '-'))) {
                final var level = rest.charAt(0) == '=' ? 1 : 2;
                return result(Kind.UNDERLINE, at, end(text), end(text), end(text), level, block(state, 0, list));
            }
            if (BREAK.matcher(rest).matches()) {
                return result(Kind.BREAK, at, end(text), end(text), end(text), 0, block(state, 0, list));
            }
            if (state.paragraph() && state.cells() > 0 && Tables.delimiter(rest)
                    && Tables.cells(rest).size() == state.cells()) {
                return result(Kind.TABLE_DELIMITER, at, end(text), end(text), end(text), state.cells(),
                        new State(false, '\0', 0, false, 0, false, 0, state.cells(), list));
            }
            final var item = item(text, at, list, state);
            if (item != null) {
                return item;
            }
            if (rest.startsWith(">")) {
                return quote(text, at, state, list);
            }
            if (!state.paragraph() && DEFINITION.matcher(rest).matches()) {
                return result(Kind.DEFINITION, at, at, at, end(text), 0, block(state, 0, list));
            }
        }
        final var cells = Tables.hasPipe(rest) ? Tables.cells(rest).size() : 0;
        // text that goes on with a paragraph belongs to its item, however it is indented
        return result(Kind.TEXT, at, at, at, end(text), 0, new State(false, '\0', 0, false, 0, true, cells, 0,
                state.paragraph() || state.item() ? state.list() : list));
    }

    private static Result inFence(final String text, final State state) {
        final var at = indentation(text);
        final var indent = columns(text, at);
        final var list = around(state, indent);
        final var own = list.isEmpty() ? indent : indent - list.getLast();
        var run = at;
        while (run < text.length() && text.charAt(run) == state.fence()) {
            run++;
        }
        if (own < 4 && run - at >= state.fenceLength() && text.substring(run).isBlank()) {
            return result(Kind.FENCE_CLOSE, at, run, run, run, 0, block(state, 0, state.list()));
        }
        return result(Kind.FENCE_CODE, 0, 0, 0, text.length(), 0, state);
    }

    private static Result heading(final String text, final int at, final int level, final List<Integer> list,
            final State state) {
        final var marker = at + level;
        var start = marker;
        while (start < text.length() && (text.charAt(start) == ' ' || text.charAt(start) == '\t')) {
            start++;
        }
        var title = text.substring(start);
        final var closing = CLOSING.matcher(title);
        if (closing.find()) {
            title = title.substring(0, closing.start());
        }
        final var end = start + title.stripTrailing().length();
        return result(Kind.HEADING, at, marker, start, Math.max(start, end), level, block(state, 0, list));
    }

    private static Result item(final String text, final int at, final List<Integer> list, final State state) {
        final var rest = text.substring(at);
        if (BREAK.matcher(rest).matches()) {
            return null;
        }
        final var matcher = ITEM.matcher(rest);
        if (!matcher.lookingAt()) {
            return null;
        }
        final var number = matcher.group(2);
        final var empty = matcher.end() == rest.length() || rest.substring(matcher.end()).isBlank();
        // a paragraph goes on with such a line, but not one in an item before, whose content stands further right
        final var sibling = list.size() < state.list().size();
        if (state.paragraph() && !sibling && (empty || number != null && !number.equals("1"))) {
            return null;
        }
        final var marker = at + matcher.group(1).length();
        final var spaces = matcher.group(3).length();
        final var content = spaces > 4 ? marker + 1 : marker + spaces;
        final var column = columns(text, marker) + (spaces > 4 || spaces == 0 ? 1 : spaces);
        final var inner = new ArrayList<>(list);
        inner.add(column);
        return result(Kind.ITEM, at, marker, Math.min(content, text.length()), end(text), column,
                new State(false, '\0', 0, false, 0, false, 0, 0, inner, !empty));
    }

    /// Returns the columns of the list items in whose content a column is.
    private static List<Integer> around(final State state, final int column) {
        return state.list().stream().takeWhile(content -> content <= column).toList();
    }

    private static Result quote(final String text, final int at, final State state, final List<Integer> list) {
        var content = at;
        while (content < text.length() && text.charAt(content) == '>') {
            content++;
            if (content < text.length() && text.charAt(content) == ' ') {
                content++;
            }
            while (content < text.length() && text.charAt(content) == ' '
                    && content + 1 < text.length() && text.charAt(content + 1) == '>') {
                content++;
            }
        }
        return result(Kind.QUOTE, at, content, content, end(text), 0, block(state, 0, list));
    }

    /// Tells whether a line starts a block of its own, which ends a table.
    private static boolean startsBlock(final String rest) {
        return rest.startsWith(">") || rest.startsWith("#") || rest.startsWith("```") || rest.startsWith("~~~")
                || BREAK.matcher(rest).matches() || ITEM.matcher(rest).lookingAt() || rest.startsWith("<!--")
                || startsHtml(rest, false);
    }

    /// Returns the state of HTML after a line of a block that runs to an end tag.
    private static int raw(final String text) {
        return RAW_END.matcher(text).find() ? 0 : 3;
    }


    private static boolean startsHtml(final String rest, final boolean paragraph) {
        final var tag = TAG.matcher(rest);
        if (!tag.lookingAt()) {
            return false;
        }
        if (BLOCK_TAGS.contains(tag.group(1).toLowerCase(Locale.ROOT))) {
            return true;
        }
        return !paragraph && COMPLETE_TAG.matcher(rest).matches();
    }

    /// Returns the state after a line that leaves no paragraph open.
    private static State block(final State state, final int html, final List<Integer> list) {
        return new State(false, '\0', 0, false, html, false, 0, 0, list);
    }

    private static Result result(final Kind kind, final int markerStart, final int markerEnd, final int contentStart,
            final int contentEnd, final int level, final State next) {
        return new Result(new Line(kind, markerStart, markerEnd, contentStart, contentEnd, level), next);
    }

    /// Returns the index of the first character that is neither a space nor a tab.
    ///
    /// @param text the line
    /// @return the index; the length of the line if it is blank
    static int indentation(final String text) {
        var at = 0;
        while (at < text.length() && (text.charAt(at) == ' ' || text.charAt(at) == '\t')) {
            at++;
        }
        return at;
    }

    /// Returns the column of an index, with tab stops every four columns.
    private static int columns(final String text, final int index) {
        var column = 0;
        for (var at = 0; at < index; at++) {
            column = text.charAt(at) == '\t' ? column + 4 - column % 4 : column + 1;
        }
        return column;
    }

    /// Returns the index after the last character that is not white space.
    private static int end(final String text) {
        var end = text.length();
        while (end > 0 && Character.isWhitespace(text.charAt(end - 1))) {
            end--;
        }
        return end;
    }

    /// What a line is.
    enum Kind {

        /// An empty line or one of white space only.
        BLANK,

        /// A line of the YAML front matter at the start of the text, with the lines `---` around it.
        FRONT_MATTER,

        /// The line that opens a fenced code block, with its info string.
        FENCE_OPEN,

        /// A line inside a fenced code block.
        FENCE_CODE,

        /// The line that closes a fenced code block.
        FENCE_CLOSE,

        /// A line of a code block indented by four spaces.
        INDENTED_CODE,

        /// A line of a block of HTML.
        HTML,

        /// A line of an HTML comment.
        COMMENT,

        /// A heading that starts with `#`.
        HEADING,

        /// The line of `=` or `-` below the text of a heading.
        UNDERLINE,

        /// A thematic break.
        BREAK,

        /// The first line of a list item.
        ITEM,

        /// A line of a block quote.
        QUOTE,

        /// The row of dashes below the header of a table.
        TABLE_DELIMITER,

        /// A body row of a table.
        TABLE_ROW,

        /// A link reference definition.
        DEFINITION,

        /// A line of a paragraph.
        TEXT
    }

    /// Where a line starts: in front matter, a fenced code block, an HTML block or comment, after a paragraph, in a
    /// table or in a list item.
    ///
    /// @param start whether the line is the first one of the text
    /// @param fence the character of the open fence, `\0` outside of a fenced code block
    /// @param fenceLength the number of characters of the open fence
    /// @param frontMatter whether the line is inside front matter
    /// @param html 1 inside an HTML comment, 2 inside a block of HTML that ends at a blank line, 3 inside one that
    ///     ends with an end tag, such as `</pre>`, 0 otherwise
    /// @param paragraph whether the line before is a line of a paragraph
    /// @param cells the number of cells of the line before, if it is a line of a paragraph with pipes
    /// @param table the number of columns of the table the line may continue, 0 outside of a table
    /// @param list the columns of the contents of the list items around the line, the innermost last
    /// @param item whether the line before is the first one of a list item and has text
    record State(boolean start, char fence, int fenceLength, boolean frontMatter, int html, boolean paragraph,
            int cells, int table, List<Integer> list, boolean item) implements Highlighter.State {

        /// Copies the columns.
        State {
            list = List.copyOf(list);
        }

        /// Creates the state after any line but the first one of a list item.
        State(final boolean start, final char fence, final int fenceLength, final boolean frontMatter, final int html,
                final boolean paragraph, final int cells, final int table, final List<Integer> list) {
            this(start, fence, fenceLength, frontMatter, html, paragraph, cells, table, list, false);
        }

        private State with(final boolean newStart, final boolean newFrontMatter, final List<Integer> newList) {
            return new State(newStart, this.fence, this.fenceLength, newFrontMatter, this.html, this.paragraph,
                    this.cells, this.table, newList);
        }
    }

    /// What a line is, with the parts the other classes need.
    ///
    /// @param kind what the line is
    /// @param markerStart the index of the first character of its marker, such as `##`, `-` or `>`
    /// @param markerEnd the index after its marker
    /// @param contentStart the index of the first character of its content, such as the title of a heading
    /// @param contentEnd the index after its content, without white space at the end
    /// @param level the level of a heading, the column of the content of a list item or the number of columns of a
    ///     row of a table; 0 otherwise
    record Line(Kind kind, int markerStart, int markerEnd, int contentStart, int contentEnd, int level) {
    }

    /// A line and the state after it.
    ///
    /// @param line what the line is
    /// @param next the state at the start of the next line
    record Result(Line line, State next) {
    }
}
