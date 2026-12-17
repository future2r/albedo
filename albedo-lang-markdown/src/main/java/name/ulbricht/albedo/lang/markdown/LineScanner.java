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

    /// The state at the start of a text without front matter, or of the text in a quote.
    static final State BODY = new State(false, '\0', 0, false, 0, false, 0, 0, List.of());

    private static final Pattern FENCE = Pattern.compile("(?s)(`{3,}|~{3,})(.*)");

    private static final Pattern ATX = Pattern.compile("(?s)(#{1,6})(?:[ \\t]+(.*?))?");

    private static final Pattern CLOSING = Pattern.compile("(?:^|[ \\t]+)#+[ \\t]*\\z");

    private static final Pattern BREAK = Pattern.compile("([-*_])(?:[ \\t]*+\\1){2,}+[ \\t]*+");

    private static final Pattern ITEM = Pattern.compile("([-+*]|(\\d{1,9})[.)])([ \\t]+|\\z)");

    // a label has at most 999 characters
    private static final Pattern DEFINITION = Pattern.compile(
            "(?s)\\[(?:[^\\]\\\\]|\\\\.){1,999}+\\]:(?:[ \\t]+.*|[ \\t]*)");

    private static final Pattern TAG = Pattern.compile("</?([A-Za-z][A-Za-z0-9-]*)(?=[\\s/>]|\\z)");

    private static final Pattern COMPLETE_TAG = Pattern.compile(
            "</?[A-Za-z][A-Za-z0-9-]*(?:\\s+[A-Za-z_:][\\w.:-]*+(?:\\s*=\\s*(?:\"[^\"]*\"|'[^']*'|[^\\s\"'=<>`]+))?+)*+"
                    + "\\s*/?>\\s*");

    /// The start tags of a block of HTML that runs to the line with their end tag, blank lines included.
    private static final Pattern RAW_START = Pattern.compile("(?i)<(?:pre|script|style|textarea)(?=[\\s>]|\\z)");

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
        return scan(text, state, false);
    }

    /// Finds the block of a line or of the content of a line of a quote. There an item does not look for a quote in
    /// its content, so that a line of many markers is not read in as many steps into each other.
    private static Result scan(final String text, final State state, final boolean quoted) {
        if (state.frontMatter()) {
            final var end = text.equals("---") || text.equals("...");
            return result(Kind.FRONT_MATTER, 0, 0, 0, text.length(), 0, state.with(false, !end, List.of()));
        }
        if (state.start() && text.equals("---")) {
            return result(Kind.FRONT_MATTER, 0, 3, 3, 3, 0, state.with(false, true, List.of()));
        }
        if ((state.fence() != '\0' || state.html() != 0) && !text.isBlank()
                && around(state, columns(text, indentation(text))).size() < state.list().size()) {
            // code and HTML end with the item that holds them
            return scan(text, block(state, 0, state.list()), quoted);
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
            // an item without text ends at a blank line, the items around it do not
            final var list = state.empty() ? state.list().subList(0, state.list().size() - 1) : state.list();
            return result(Kind.BLANK, 0, 0, 0, 0, 0, block(state, 0, list));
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
        if (own >= 4 && !state.open()) {
            return result(Kind.INDENTED_CODE, 0, 0, at, text.length(), 0, block(state, 0, list));
        }
        return block(text, at, own, list, state, quoted);
    }

    /// Finds a block that starts with at most three spaces.
    private static Result block(final String text, final int at, final int own, final List<Integer> list,
            final State state, final boolean quoted) {
        final var rest = text.substring(at);
        if (own < 4) {
            final var fence = fence(text, at, list);
            if (fence != null) {
                return fence;
            }
            final var html = html(text, at, list, state);
            if (html != null) {
                return html;
            }
            final var heading = ATX.matcher(rest);
            if (heading.matches()) {
                return heading(text, at, heading.group(1).length(), list, state);
            }
            // a line below the paragraph but outside of its item or quote is no underline
            final var inside = !state.lazy() && list.size() == state.list().size();
            final var dashes = text.substring(at, end(text));
            if ((state.paragraph() || state.item()) && inside && (dashes.chars().allMatch(c -> c == '=')
                    || dashes.chars().allMatch(c -> c == '-'))) {
                final var level = rest.charAt(0) == '=' ? 1 : 2;
                return result(Kind.UNDERLINE, at, end(text), end(text), end(text), level, block(state, 0, list));
            }
            if (isBreak(rest)) {
                return result(Kind.BREAK, at, end(text), end(text), end(text), 0, block(state, 0, list));
            }
            if (state.paragraph() && state.cells() > 0 && Tables.delimiter(rest)
                    && Tables.cells(rest).size() == state.cells()) {
                return result(Kind.TABLE_DELIMITER, at, end(text), end(text), end(text), state.cells(),
                        new State(false, '\0', 0, false, 0, false, 0, state.cells(), list));
            }
            final var item = item(text, at, list, state, quoted);
            if (item != null) {
                return item;
            }
            if (rest.startsWith(">")) {
                return quote(text, at, state, list);
            }
            if (!state.open() && DEFINITION.matcher(rest).matches()) {
                return result(Kind.DEFINITION, at, at, at, end(text), 0, block(state, 0, list));
            }
        }
        final var cells = Tables.hasPipe(rest) ? Tables.cells(rest).size() : 0;
        // text that goes on with a paragraph belongs to its item or quote, however it is indented
        return result(Kind.TEXT, at, at, at, end(text), 0, new State(false, '\0', 0, false, 0, true, cells, 0,
                state.open() ? state.list() : list, false, false, state.lazy() ? state.quote() : null));
    }

    /// Tells whether a line is a thematic break.
    ///
    /// @param rest the line, without its indentation
    /// @return `true` if it is
    static boolean isBreak(final String rest) {
        return BREAK.matcher(rest).matches();
    }

    /// Finds the line that opens a fenced code block at an index; returns `null` if none does.
    private static Result fence(final String text, final int at, final List<Integer> list) {
        final var fence = FENCE.matcher(text).region(at, text.length());
        if (!fence.matches() || fence.group(1).charAt(0) == '`' && fence.group(2).indexOf('`') >= 0) {
            return null;
        }
        final var length = fence.group(1).length();
        final var info = at + length + indentation(fence.group(2));
        return result(Kind.FENCE_OPEN, at, at + length, info, end(text), 0, new State(false,
                fence.group(1).charAt(0), length, false, 0, false, 0, 0, list));
    }

    /// Finds the first line of a block of HTML or of a comment at an index; returns `null` if none starts there.
    private static Result html(final String text, final int at, final List<Integer> list, final State state) {
        final var rest = text.substring(at);
        if (rest.startsWith("<!--")) {
            final var next = rest.indexOf("-->", 4) >= 0 ? 0 : 1;
            return result(Kind.COMMENT, at, at, at, text.length(), 0, block(state, next, list));
        }
        if (RAW_START.matcher(rest).lookingAt()) {
            return result(Kind.HTML, at, at, at, text.length(), 0, block(state, raw(rest), list));
        }
        return startsHtml(rest, state.open())
                ? result(Kind.HTML, at, at, at, text.length(), 0, block(state, 2, list)) : null;
    }

    /// Tells whether the content of a list item starts with a paragraph, not with a heading, a thematic break, a
    /// definition or indented code.
    private static boolean startsParagraph(final String content) {
        return indentation(content) == 0 && !ATX.matcher(content).matches() && !isBreak(content)
                && !DEFINITION.matcher(content).matches();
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
        return result(Kind.HEADING, at, marker, start, end, level, block(state, 0, list));
    }

    /// Finds a list item, with the items its content starts with, and the fenced code block, the HTML or the quote
    /// after their markers; returns `null` if there is none.
    private static Result item(final String text, final int at, final List<Integer> list, final State state,
            final boolean quoted) {
        final var end = end(text);
        final var matcher = ITEM.matcher(text);
        final var items = new ArrayList<Line>();
        final var inner = new ArrayList<>(list);
        // a paragraph goes on with a number other than 1 or an empty item, but not one in a quote or in an item
        // before, whose content stands further right
        final var paragraph = (state.paragraph() || state.item()) && !state.lazy()
                && list.size() == state.list().size();
        var content = at;
        var column = columns(text, at);
        var empty = false;
        while (!empty && matcher.region(content, text.length()).lookingAt()
                && (text.charAt(content) != text.charAt(end - 1) || !isBreak(text.substring(content)))) {
            final var number = matcher.group(2);
            final var marker = matcher.end(1);
            empty = marker == end;
            if (items.isEmpty() && paragraph && (empty || number != null && !number.equals("1"))) {
                return null;
            }
            // the content of an empty item and of one that starts with indented code stands one space after the marker
            final var spaces = empty || matcher.group(3).length() > 4 ? 1 : matcher.group(3).length();
            column += marker - content + spaces;
            inner.add(column);
            final var start = Math.min(marker + spaces, text.length());
            items.add(new Line(Kind.ITEM, content, marker, start, Math.max(start, end), column, null));
            content = start;
        }
        if (items.isEmpty()) {
            return null;
        }
        var first = empty ? null : fence(text, content, inner);
        if (first == null && !empty) {
            first = html(text, content, inner, BODY);
        }
        var next = first != null ? first.next() : new State(false, '\0', 0, false, 0, false, 0, 0, inner,
                !empty && startsParagraph(text.substring(content)), empty, null);
        if (first == null && !quoted && text.startsWith(">", content)) {
            first = quote(text, content, BODY, inner);
            next = new State(false, '\0', 0, false, 0, false, 0, 0, inner, first.next().lazy(), false,
                    first.next().quote());
        }
        var line = first == null ? null : first.line();
        for (final var item : items.reversed()) {
            line = item.with(line);
        }
        return new Result(line, next);
    }

    /// Returns the columns of the list items in whose content a column is.
    private static List<Integer> around(final State state, final int column) {
        return state.list().stream().takeWhile(content -> content <= column).toList();
    }

    /// Finds the content of a quote, after all its markers; a link reference definition in it counts as one.
    private static Result quote(final String text, final int at, final State state, final List<Integer> list) {
        var content = at;
        var next = at;
        while (next < text.length() && text.charAt(next) == '>') {
            content = next + 1;
            if (content < text.length() && text.charAt(content) == ' ') {
                content++;
            }
            next = content;
            while (next < text.length() && (text.charAt(next) == ' ' || text.charAt(next) == '\t')) {
                next++;
            }
        }
        final var goesOn = state.quote() != null && list.equals(state.list());
        // a tab reaches to a column of the whole line
        final var indentation = " ".repeat(columns(text, next) - columns(text, content));
        final var inner = scan(indentation + text.substring(next), goesOn ? state.quote() : BODY, true);
        final var kind = inner.line().kind() == Kind.DEFINITION ? Kind.DEFINITION : Kind.QUOTE;
        return result(kind, at, content, content, end(text), 0, new State(false, '\0', 0, false, 0, false, 0, 0, list,
                false, false, inner.next()));
    }

    /// Tells whether a line starts a block of its own, which ends a table.
    private static boolean startsBlock(final String rest) {
        return rest.startsWith(">") || rest.startsWith("#") || rest.startsWith("```") || rest.startsWith("~~~")
                || isBreak(rest) || ITEM.matcher(rest).lookingAt() || rest.startsWith("<!--")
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
        // the content of an empty line of a quote or of an empty item starts after the white space at its end
        return new Result(new Line(kind, markerStart, markerEnd, contentStart, Math.max(contentStart, contentEnd),
                level, null), next);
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
    ///
    /// @param text the line
    /// @param index the index
    /// @return the column, from 0
    private static int columns(final String text, final int index) {
        var column = 0;
        for (var at = 0; at < index; at++) {
            column = text.charAt(at) == '\t' ? column + 4 - column % 4 : column + 1;
        }
        return column;
    }

    /// Returns the index after the last character that is neither a space nor a tab; other white space, such as a
    /// line separator of Unicode, is text.
    ///
    /// @param text the line
    /// @return the index; 0 if the line is blank
    static int end(final String text) {
        var end = text.length();
        while (end > 0 && (text.charAt(end - 1) == ' ' || text.charAt(end - 1) == '\t')) {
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
    /// @param item whether the line before is the first one of a list item and starts a paragraph
    /// @param empty whether the line before is the first one of a list item and has nothing but markers
    /// @param quote the state inside the quote that the line before belongs to, `null` outside of a quote
    record State(boolean start, char fence, int fenceLength, boolean frontMatter, int html, boolean paragraph,
            int cells, int table, List<Integer> list, boolean item, boolean empty, State quote)
            implements Highlighter.State {

        /// Copies the columns.
        State {
            list = List.copyOf(list);
        }

        /// Creates the state after any line but the first one of a list item and those of a quote.
        State(final boolean start, final char fence, final int fenceLength, final boolean frontMatter, final int html,
                final boolean paragraph, final int cells, final int table, final List<Integer> list) {
            this(start, fence, fenceLength, frontMatter, html, paragraph, cells, table, list, false, false, null);
        }

        /// Returns the column of the content of the innermost list item around the line before that starts further left
        /// than a column.
        ///
        /// @param column the column
        /// @return the column of the content, 0 if there is no such item
        int contentBefore(final int column) {
            return this.list.stream().filter(content -> content < column).reduce(0, Math::max);
        }

        /// Tells whether text on the line would go on with a paragraph inside a quote.
        ///
        /// @return `true` if it would
        boolean lazy() {
            return this.quote != null && this.quote.open();
        }

        /// Tells whether text on the line would go on with a paragraph.
        ///
        /// @return `true` if it would
        boolean open() {
            return this.paragraph || this.item || lazy();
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
    /// @param inner the item, the opening fence, the HTML or the quote that the content of a list item starts with,
    ///     `null` if it starts with something else
    record Line(Kind kind, int markerStart, int markerEnd, int contentStart, int contentEnd, int level, Line inner) {

        /// Returns what the line is after the markers of all list items that start on it.
        ///
        /// @return the innermost item, the opening fence, the HTML or the quote; the line itself if it is no list item
        Line innermost() {
            var line = this;
            while (line.inner != null) {
                line = line.inner;
            }
            return line;
        }

        private Line with(final Line newInner) {
            return new Line(this.kind, this.markerStart, this.markerEnd, this.contentStart, this.contentEnd,
                    this.level, newInner);
        }
    }

    /// A line and the state after it.
    ///
    /// @param line what the line is
    /// @param next the state at the start of the next line
    record Result(Line line, State next) {
    }
}
