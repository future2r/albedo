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
    static final State START = new State(List.of(), new TextStart());

    /// The state at the start of a text without front matter, or of the text in a quote.
    static final State BODY = State.within(List.of());

    private static final State FRONT_MATTER = new State(List.of(), new FrontMatter());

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
        if ((state.block() instanceof Fence || state.block() instanceof Html) && leavesItem(text, state)) {
            // code and HTML end with the item that holds them
            return scan(text, State.within(state.list()), quoted);
        }
        return switch (state.block()) {
            case FrontMatter _ -> whole(Kind.FRONT_MATTER, text,
                    text.equals("---") || text.equals("...") ? BODY : FRONT_MATTER);
            case TextStart _ when text.equals("---") -> marker(Kind.FRONT_MATTER, new Start(text, 0, List.of()), 0,
                    FRONT_MATTER);
            case Fence fence -> inFence(text, state, fence);
            case Html html when html.end() != HtmlEnd.BLANK_LINE || !text.isBlank() -> inHtml(text, state, html.end());
            default -> text.isBlank() ? blank(state) : outside(text, state, quoted);
        };
    }

    /// Tells whether a line stands further left than the content of the innermost list item around the line before.
    private static boolean leavesItem(final String text, final State state) {
        return !text.isBlank() && Start.of(text, state).list().size() < state.list().size();
    }

    private static Result inFence(final String text, final State state, final Fence fence) {
        final var start = Start.of(text, state);
        var run = start.at();
        while (run < text.length() && text.charAt(run) == fence.character()) {
            run++;
        }
        if (start.indent() < 4 && run - start.at() >= fence.length() && text.substring(run).isBlank()) {
            return result(Kind.FENCE_CLOSE, start.at(), run, run, run, 0, State.within(state.list()));
        }
        return whole(Kind.FENCE_CODE, text, state);
    }

    private static Result inHtml(final String text, final State state, final HtmlEnd end) {
        final var ended = switch (end) {
            case COMMENT_END -> text.contains("-->");
            case END_TAG -> RAW_END.matcher(text).find();
            case BLANK_LINE -> false;
        };
        return whole(end == HtmlEnd.COMMENT_END ? Kind.COMMENT : Kind.HTML, text,
                ended ? State.within(state.list()) : state);
    }

    private static Result blank(final State state) {
        // an item without text ends at a blank line, the items around it do not
        final var list = state.block() instanceof EmptyItem ? state.list().subList(0, state.list().size() - 1)
                : state.list();
        return result(Kind.BLANK, 0, 0, 0, 0, 0, State.within(list));
    }

    /// Finds the block of a line that is not blank and stands outside of front matter, fenced code and HTML.
    private static Result outside(final String text, final State state, final boolean quoted) {
        final var start = Start.of(text, state);
        final var indented = start.indent() >= 4;
        if (state.block() instanceof Table(final var columns) && !indented && !startsBlock(start.rest())) {
            return content(Kind.TABLE_ROW, start, columns, new State(start.list(), state.block()));
        }
        if (indented && !state.open()) {
            return result(Kind.INDENTED_CODE, 0, 0, start.at(), text.length(), 0, State.within(start.list()));
        }
        final var block = indented ? null : block(start, state, quoted);
        return block != null ? block : paragraph(start, state);
    }

    /// Finds a block other than a paragraph that starts with at most three spaces; returns `null` if there is none.
    /// What comes first here wins, such as an underline before a thematic break.
    private static Result block(final Start start, final State state, final boolean quoted) {
        final var after = State.within(start.list());
        final var rest = start.rest();
        final var fence = fence(start);
        if (fence != null) {
            return fence;
        }
        final var html = html(start, state.open());
        if (html != null) {
            return html;
        }
        final var heading = ATX.matcher(rest);
        if (heading.matches()) {
            return heading(start, heading.group(1).length());
        }
        if (followsParagraph(start, state) && isUnderline(rest)) {
            return marker(Kind.UNDERLINE, start, rest.charAt(0) == '=' ? 1 : 2, after);
        }
        if (isBreak(rest)) {
            return marker(Kind.BREAK, start, 0, after);
        }
        final var columns = state.cells();
        if (columns > 0 && Tables.delimiter(rest) && Tables.cells(rest).size() == columns) {
            return marker(Kind.TABLE_DELIMITER, start, columns, new State(start.list(), new Table(columns)));
        }
        final var item = item(start, state, quoted);
        if (item != null) {
            return item;
        }
        if (rest.startsWith(">")) {
            return quote(start, state);
        }
        if (!state.open() && DEFINITION.matcher(rest).matches()) {
            return content(Kind.DEFINITION, start, 0, after);
        }
        return null;
    }

    private static Result paragraph(final Start start, final State state) {
        final var rest = start.rest();
        final var cells = Tables.hasPipe(rest) ? Tables.cells(rest).size() : 0;
        final var block = state.block() instanceof Quote(final var inside, _) && inside.open()
                ? new Quote(inside, cells) : new Paragraph(cells);
        // text that goes on with a paragraph belongs to its item or quote, however it is indented
        return content(Kind.TEXT, start, 0, new State(state.open() ? state.list() : start.list(), block));
    }

    /// Tells whether a line stands right below a paragraph and in the same list item; a line outside of the quote
    /// that holds the paragraph does not.
    private static boolean followsParagraph(final Start start, final State state) {
        return state.block() instanceof Paragraph && start.list().size() == state.list().size();
    }

    /// Tells whether a line consists of `=` or of `-` only.
    private static boolean isUnderline(final String rest) {
        final var dashes = rest.substring(0, end(rest));
        return dashes.chars().allMatch(c -> c == '=') || dashes.chars().allMatch(c -> c == '-');
    }

    /// Tells whether a line is a thematic break.
    ///
    /// @param rest the line, without its indentation
    /// @return `true` if it is
    static boolean isBreak(final String rest) {
        return BREAK.matcher(rest).matches();
    }

    /// Finds the line that opens a fenced code block; returns `null` if it does not.
    private static Result fence(final Start start) {
        final var text = start.text();
        final var fence = FENCE.matcher(text).region(start.at(), text.length());
        if (!fence.matches() || fence.group(1).charAt(0) == '`' && fence.group(2).indexOf('`') >= 0) {
            return null;
        }
        final var length = fence.group(1).length();
        final var markerEnd = start.at() + length;
        final var info = markerEnd + indentation(fence.group(2));
        return result(Kind.FENCE_OPEN, start.at(), markerEnd, info, end(text), 0,
                new State(start.list(), new Fence(fence.group(1).charAt(0), length)));
    }

    /// Finds the first line of a block of HTML or of a comment; returns `null` if none starts there.
    ///
    /// @param start where the line starts
    /// @param paragraph whether the line could go on with a paragraph, which not every tag interrupts
    /// @return the line and the state after it, or `null`
    private static Result html(final Start start, final boolean paragraph) {
        final var rest = start.rest();
        if (rest.startsWith("<!--")) {
            return html(Kind.COMMENT, start, HtmlEnd.COMMENT_END, rest.indexOf("-->", 4) >= 0);
        }
        if (RAW_START.matcher(rest).lookingAt()) {
            return html(Kind.HTML, start, HtmlEnd.END_TAG, RAW_END.matcher(rest).find());
        }
        return startsHtml(rest, paragraph) ? html(Kind.HTML, start, HtmlEnd.BLANK_LINE, false) : null;
    }

    private static Result html(final Kind kind, final Start start, final HtmlEnd end, final boolean ended) {
        final var at = start.at();
        final var next = ended ? State.within(start.list()) : new State(start.list(), new Html(end));
        return result(kind, at, at, at, start.text().length(), 0, next);
    }

    /// Tells whether the content of a list item starts with a paragraph, not with a heading, a thematic break, a
    /// definition or indented code.
    private static boolean startsParagraph(final String content) {
        return indentation(content) == 0 && !ATX.matcher(content).matches() && !isBreak(content)
                && !DEFINITION.matcher(content).matches();
    }

    private static Result heading(final Start start, final int level) {
        final var text = start.text();
        final var markerEnd = start.at() + level;
        final var titleStart = indentation(text, markerEnd);
        var title = text.substring(titleStart);
        final var closing = CLOSING.matcher(title);
        if (closing.find()) {
            title = title.substring(0, closing.start());
        }
        final var titleEnd = titleStart + title.stripTrailing().length();
        return result(Kind.HEADING, start.at(), markerEnd, titleStart, titleEnd, level, State.within(start.list()));
    }

    /// Finds a list item, with the items its content starts with, and the fenced code block, the HTML or the quote
    /// after their markers; returns `null` if there is none.
    private static Result item(final Start start, final State state, final boolean quoted) {
        final var text = start.text();
        final var items = items(start);
        if (items.isEmpty() || followsParagraph(start, state) && !interruptsParagraph(text, items.getFirst())) {
            return null;
        }
        final var list = new ArrayList<>(start.list());
        items.forEach(item -> list.add(item.level()));
        final var last = items.getLast();
        final var content = last.markerEnd() == end(text) ? new Result(null, new State(list, new EmptyItem()))
                : itemContent(new Start(text, last.contentStart(), list), quoted);
        var line = content.line();
        for (final var item : items.reversed()) {
            line = item.with(line);
        }
        return new Result(line, content.next());
    }

    /// Finds the list items that start right after each other on a line, the outermost first.
    private static List<Line> items(final Start start) {
        final var text = start.text();
        final var end = end(text);
        final var matcher = ITEM.matcher(text);
        final var items = new ArrayList<Line>();
        var at = start.at();
        var column = columns(text, at);
        var empty = false;
        while (!empty && matcher.region(at, text.length()).lookingAt() && !isBreakAt(text, at, end)) {
            final var markerEnd = matcher.end(1);
            empty = markerEnd == end;
            // the content of an empty item and of one that starts with indented code stands one space after the marker
            final var spaces = empty || matcher.group(3).length() > 4 ? 1 : matcher.group(3).length();
            column += markerEnd - at + spaces;
            final var content = Math.min(markerEnd + spaces, text.length());
            items.add(new Line(Kind.ITEM, at, markerEnd, content, Math.max(content, end), column, null));
            at = content;
        }
        return items;
    }

    /// Tells whether a thematic break goes from an index to the end of a line. It starts and ends with the same
    /// character, which is looked at first, so that a line of many markers is not read again for each of them.
    private static boolean isBreakAt(final String text, final int at, final int end) {
        return text.charAt(at) == text.charAt(end - 1) && isBreak(text.substring(at));
    }

    /// Tells whether an item ends the paragraph before it: not an empty one, nor one with a number other than 1.
    private static boolean interruptsParagraph(final String text, final Line item) {
        final var marker = text.substring(item.markerStart(), item.markerEnd());
        return item.markerEnd() != end(text)
                && (!Character.isDigit(marker.charAt(0)) || marker.equals("1.") || marker.equals("1)"));
    }

    /// Finds the fenced code block, the HTML or the quote that the content of a list item starts with; the line of
    /// the result is `null` if it starts with something else.
    private static Result itemContent(final Start content, final boolean quoted) {
        final var fence = fence(content);
        if (fence != null) {
            return fence;
        }
        final var html = html(content, false);
        if (html != null) {
            return html;
        }
        final var rest = content.rest();
        if (!quoted && rest.startsWith(">")) {
            return quote(content, BODY);
        }
        return new Result(null, startsParagraph(rest) ? new State(content.list(), new Paragraph(0))
                : State.within(content.list()));
    }

    /// Finds the content of a quote, after all its markers; a link reference definition in it counts as one.
    private static Result quote(final Start start, final State state) {
        final var text = start.text();
        var content = start.at();
        var next = start.at();
        while (next < text.length() && text.charAt(next) == '>') {
            content = next + 1;
            if (content < text.length() && text.charAt(content) == ' ') {
                content++;
            }
            next = indentation(text, content);
        }
        final var before = state.block() instanceof Quote(final var inside, _) && start.list().equals(state.list())
                ? inside : BODY;
        // a tab reaches to a column of the whole line
        final var indentation = " ".repeat(columns(text, next) - columns(text, content));
        final var inner = scan(indentation + text.substring(next), before, true);
        final var kind = inner.line().kind() == Kind.DEFINITION ? Kind.DEFINITION : Kind.QUOTE;
        return result(kind, start.at(), content, content, end(text), 0,
                new State(start.list(), new Quote(inner.next(), 0)));
    }

    /// Tells whether a line starts a block of its own, which ends a table.
    private static boolean startsBlock(final String rest) {
        return rest.startsWith(">") || rest.startsWith("#") || rest.startsWith("```") || rest.startsWith("~~~")
                || isBreak(rest) || ITEM.matcher(rest).lookingAt() || rest.startsWith("<!--")
                || startsHtml(rest, false);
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

    /// Returns a line that is content from its first to its last character.
    private static Result whole(final Kind kind, final String text, final State next) {
        return result(kind, 0, 0, 0, text.length(), 0, next);
    }

    /// Returns a line that is nothing but a marker.
    private static Result marker(final Kind kind, final Start start, final int level, final State next) {
        final var end = end(start.text());
        return result(kind, start.at(), end, end, end, level, next);
    }

    /// Returns a line without a marker.
    private static Result content(final Kind kind, final Start start, final int level, final State next) {
        return result(kind, start.at(), start.at(), start.at(), end(start.text()), level, next);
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
        return indentation(text, 0);
    }

    private static int indentation(final String text, final int from) {
        var at = from;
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

    /// Where the text of a line, or of the content of a list item, starts.
    ///
    /// @param text the line
    /// @param at the index of the first character that is neither a space nor a tab
    /// @param list the columns of the contents of the list items in whose content it stands, the innermost last
    private record Start(String text, int at, List<Integer> list) {

        /// Finds the start of a line.
        static Start of(final String text, final State state) {
            final var at = indentation(text);
            final var column = columns(text, at);
            return new Start(text, at, state.list().stream().takeWhile(content -> content <= column).toList());
        }

        /// Returns the line from its start on.
        String rest() {
            return this.text.substring(this.at);
        }

        /// Returns how many columns the line is indented in its list item.
        int indent() {
            return columns(this.text, this.at) - (this.list.isEmpty() ? 0 : this.list.getLast());
        }
    }

    /// Where a line starts: in which list items and in which block.
    ///
    /// @param list the columns of the contents of the list items around the line, the innermost last
    /// @param block the block that the line before leaves open
    record State(List<Integer> list, Block block) implements Highlighter.State {

        /// Copies the columns.
        State {
            list = List.copyOf(list);
        }

        /// Creates the state after a line that leaves nothing open but the list items around it.
        private static State within(final List<Integer> list) {
            return new State(list, new None());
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
            return this.block instanceof Quote(final var inside, _) && inside.open();
        }

        /// Tells whether text on the line would go on with a paragraph.
        ///
        /// @return `true` if it would
        boolean open() {
            return this.block instanceof Paragraph || lazy();
        }

        /// Returns the number of cells of the line before, if it may be the header of a table.
        private int cells() {
            return switch (this.block) {
                case Paragraph(final var cells) -> cells;
                case Quote(_, final var cells) -> cells;
                default -> 0;
            };
        }
    }

    /// The block that a line leaves open for the next one.
    sealed interface Block {
    }

    /// No open block.
    private record None() implements Block {
    }

    /// The start of a text, where front matter may start.
    private record TextStart() implements Block {
    }

    /// Front matter.
    private record FrontMatter() implements Block {
    }

    /// A fenced code block.
    ///
    /// @param character the character of the open fence
    /// @param length the number of characters of the open fence
    private record Fence(char character, int length) implements Block {
    }

    /// A block of HTML or an HTML comment.
    ///
    /// @param end what ends it
    private record Html(HtmlEnd end) implements Block {
    }

    /// A paragraph.
    ///
    /// @param cells the number of cells of its last line, 0 if that has no pipes
    private record Paragraph(int cells) implements Block {
    }

    /// A table.
    ///
    /// @param columns the number of its columns
    private record Table(int columns) implements Block {
    }

    /// A list item that has nothing but its marker yet.
    private record EmptyItem() implements Block {
    }

    /// A quote.
    ///
    /// @param inside the state inside the quote
    /// @param cells the number of cells of the line before, if it goes on with a paragraph of the quote without `>`
    ///     and has pipes
    private record Quote(State inside, int cells) implements Block {
    }

    /// What ends a block of HTML.
    private enum HtmlEnd {

        /// The end of a comment.
        COMMENT_END,

        /// The next blank line.
        BLANK_LINE,

        /// An end tag, such as `</pre>`.
        END_TAG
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
