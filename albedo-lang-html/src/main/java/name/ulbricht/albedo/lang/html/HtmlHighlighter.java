package name.ulbricht.albedo.lang.html;

import java.util.ArrayList;
import java.util.List;

import name.ulbricht.albedo.spi.Highlighter;
import name.ulbricht.albedo.spi.LineResult;
import name.ulbricht.albedo.spi.Token;
import name.ulbricht.albedo.spi.TokenType;

/// Colours an HTML text: tags with their names, attributes and values, character references, comments and the
/// document type. A comment, a tag and a quoted value may go on over several lines; so does the content of a script
/// or a style, which stays plain, and of a title or a text area, in which only references are coloured. The state
/// tells where a line starts.
final class HtmlHighlighter implements Highlighter {

    /// What a line starts in.
    enum Mode {

        /// Text between tags.
        CONTENT,

        /// A comment, which ends with `-->`.
        COMMENT,

        /// Something HTML reads as a comment, such as `<?php ... >`, which ends with `>`.
        BOGUS,

        /// A start or end tag after its name.
        TAG,

        /// A quoted attribute value.
        VALUE,

        /// The document type.
        DOCTYPE,

        /// The content of a script or a style.
        RAW,

        /// The content of a title or a text area.
        RCDATA
    }

    /// Where a line starts.
    ///
    /// @param mode what the line starts in
    /// @param quote the quote that ends a value; a space in the other modes
    /// @param assigned in a tag whether its last part is the `=` of an attribute, so the value follows
    /// @param element in a tag and its values the name of a script, style, title or text area whose start tag it is,
    ///     or of an element that starts or ends SVG or MathML; in the content of a script, style, title or text area
    ///     its name; empty otherwise
    /// @param foreign where in SVG or MathML the line starts
    record Start(Mode mode, char quote, String element, boolean assigned, Foreign foreign)
            implements Highlighter.State {

        /// The start of a text.
        static final Start TEXT = new Start(Mode.CONTENT, ' ', "", false, Foreign.NONE);
    }

    @Override
    public Highlighter.State initialState() {
        return Start.TEXT;
    }

    @Override
    public LineResult highlight(final String line, final Highlighter.State state) {
        return new Line(line, (Start) state).run();
    }

    /// Highlights one line.
    private static final class Line {

        private final String text;
        private final List<Token> tokens = new ArrayList<>();
        private Mode mode;
        private char quote;
        private String element;
        private Foreign foreign;
        private int index;
        // where a value that is still open started in this line, with its quote
        private int valueAt = -1;
        // whether the last thing in a tag was an `=`, so a value follows
        private boolean equals;

        Line(final String text, final Start start) {
            this.text = text;
            this.mode = start.mode();
            this.quote = start.quote();
            this.element = start.element();
            this.foreign = start.foreign();
            this.equals = start.assigned();
        }

        LineResult run() {
            while (this.index < this.text.length()) {
                switch (this.mode) {
                    case CONTENT -> content();
                    case COMMENT -> comment("-->", this.index);
                    case BOGUS -> comment(">", this.index);
                    case TAG -> tag();
                    case VALUE -> value();
                    case DOCTYPE -> doctype();
                    default -> raw();
                }
            }
            if (this.mode == Mode.VALUE && this.valueAt >= 0) {
                add(this.valueAt, this.text.length(), TokenType.STRING);
            }
            final var value = this.mode == Mode.VALUE;
            final var named = value || this.mode == Mode.TAG || this.mode == Mode.RAW || this.mode == Mode.RCDATA;
            return new LineResult(this.tokens, new Start(this.mode, value ? this.quote : ' ',
                    named ? this.element : "", this.mode == Mode.TAG && this.equals, this.foreign));
        }

        private void content() {
            final var start = this.index;
            if (this.text.charAt(start) == '&') {
                reference();
            } else if (!Markup.opensMarkup(this.text, start)) {
                text();
            } else if (this.text.startsWith("<!--", start)) {
                this.mode = Mode.COMMENT;
                // <!--> and <!---> end at once
                final var ended = this.text.startsWith(">", start + 4) || this.text.startsWith("->", start + 4);
                comment(ended ? ">" : "-->", start + 4);
            } else if (this.text.regionMatches(true, start, "<!doctype", 0, 9)) {
                take(start + 9, TokenType.KEYWORD);
                this.mode = Mode.DOCTYPE;
            } else if (this.text.charAt(start + 1) == '!' || this.text.charAt(start + 1) == '?') {
                this.mode = Mode.BOGUS;
                comment(">", start);
            } else {
                tagStart();
            }
        }

        // text up to the next reference or markup, which stays plain
        private void text() {
            this.index++;
            while (this.index < this.text.length() && this.text.charAt(this.index) != '&'
                    && !Markup.opensMarkup(this.text, this.index)) {
                this.index++;
            }
        }

        // the start of a tag with its name
        private void tagStart() {
            final var endTag = this.text.charAt(this.index + 1) == '/';
            final var nameStart = this.index + (endTag ? 2 : 1);
            var end = nameStart;
            while (end < this.text.length() && !Markup.isSpace(this.text.charAt(end))
                    && this.text.charAt(end) != '/' && this.text.charAt(end) != '>') {
                end++;
            }
            take(nameStart, TokenType.PUNCTUATION);
            take(end, TokenType.NAME);
            final var name = Elements.key(this.text.substring(nameStart, end));
            final var matters = Elements.RAW_TEXT.contains(name) || Elements.ESCAPABLE_RAW_TEXT.contains(name)
                    || this.foreign.changes(name);
            this.element = !endTag && matters ? name : "";
            if (endTag) {
                this.foreign = this.foreign.leave(name);
            }
            this.equals = false;
            this.mode = Mode.TAG;
        }

        // a reference ending with a semicolon; any other `&` is just a character in HTML
        private void reference() {
            final var reference = References.at(this.text, this.index);
            if (reference.isPresent()) {
                take(reference.get().end(), TokenType.ESCAPE);
            } else {
                this.index++;
            }
        }

        // the rest of a comment from the index up to its end, searched for from the given index, so that the "-" of
        // the opening "<!--" does not count
        private void comment(final String end, final int from) {
            final var found = this.text.indexOf(end, from);
            take(found < 0 ? this.text.length() : found + end.length(), TokenType.COMMENT);
            if (found >= 0) {
                this.mode = Mode.CONTENT;
            }
        }

        private void tag() {
            final var start = this.index;
            final var c = this.text.charAt(start);
            if (Markup.isSpace(c)) {
                this.index++;
            } else if (this.equals && c != '>') {
                valueStart(c);
            } else if (c == '>' || this.text.startsWith("/>", start)) {
                tagEnd(c == '/');
            } else {
                switch (c) {
                    case '/' -> this.index++;
                    case '=' -> {
                        take(start + 1, TokenType.OPERATOR);
                        this.equals = true;
                    }
                    case '"', '\'', '<' -> take(start + 1, TokenType.ERROR);
                    default -> attributeName();
                }
            }
        }

        // the value of an attribute: the opening quote, or all of it without quotes, when it may start with a `/`
        private void valueStart(final char c) {
            this.equals = false;
            if (c == '"' || c == '\'') {
                this.valueAt = this.index;
                this.quote = c;
                this.index++;
                this.mode = Mode.VALUE;
                return;
            }
            var end = this.index;
            while (end < this.text.length() && !Markup.isSpace(this.text.charAt(end))
                    && this.text.charAt(end) != '>') {
                end++;
            }
            take(end, TokenType.STRING);
        }

        private void tagEnd(final boolean selfClosing) {
            take(this.index + (selfClosing ? 2 : 1), TokenType.PUNCTUATION);
            // `/>` ends an element only in SVG and MathML
            if (selfClosing && (this.foreign.inside() || Elements.FOREIGN.contains(this.element))) {
                this.mode = Mode.CONTENT;
            } else {
                opened();
            }
        }

        private void attributeName() {
            var end = this.index + 1;
            while (end < this.text.length() && !Markup.isSpace(this.text.charAt(end))
                    && "/>=".indexOf(this.text.charAt(end)) < 0) {
                end++;
            }
            take(end, TokenType.ATTRIBUTE);
        }

        // after the start tag of an element that is still open: its content follows
        private void opened() {
            if (Elements.RAW_TEXT.contains(this.element)) {
                this.mode = Mode.RAW;
            } else if (Elements.ESCAPABLE_RAW_TEXT.contains(this.element)) {
                this.mode = Mode.RCDATA;
            } else {
                this.mode = Mode.CONTENT;
                this.foreign = this.foreign.enter(this.element);
            }
        }

        private void value() {
            final var start = this.index;
            final var from = this.valueAt >= 0 ? this.valueAt : start;
            if (this.text.charAt(start) == '&') {
                final var reference = References.at(this.text, start);
                if (reference.isPresent()) {
                    add(from, start, TokenType.STRING);
                    add(start, reference.get().end(), TokenType.ESCAPE);
                    this.index = reference.get().end();
                    this.valueAt = -1;
                    return;
                }
            }
            var end = start + 1;
            if (this.text.charAt(start) == this.quote) {
                end = start;
            }
            while (end < this.text.length() && this.text.charAt(end) != this.quote && this.text.charAt(end) != '&') {
                end++;
            }
            this.valueAt = -1;
            if (end < this.text.length() && this.text.charAt(end) == this.quote) {
                add(from, end + 1, TokenType.STRING);
                this.index = end + 1;
                this.mode = Mode.TAG;
            } else {
                // a reference may follow; the value goes on from here
                this.valueAt = from;
                this.index = end;
            }
        }

        private void doctype() {
            final var start = this.index;
            final var c = this.text.charAt(start);
            if (c == '>') {
                take(start + 1, TokenType.PUNCTUATION);
                this.mode = Mode.CONTENT;
            } else if (c == '"' || c == '\'') {
                final var close = this.text.indexOf(c, start + 1);
                take(close < 0 ? this.text.length() : close + 1, TokenType.STRING);
            } else if (Markup.isSpace(c)) {
                this.index++;
            } else {
                var end = start + 1;
                while (end < this.text.length() && !Markup.isSpace(this.text.charAt(end))
                        && "\"'>".indexOf(this.text.charAt(end)) < 0) {
                    end++;
                }
                final var word = this.text.substring(start, end);
                take(end, word.equalsIgnoreCase("html") ? TokenType.NAME : TokenType.KEYWORD);
            }
        }

        // the content of a script or style, which stays plain, or of a title or a text area, whose references are
        // coloured, up to the end tag of the element
        private void raw() {
            final var end = Markup.rawEnd(this.text, this.index, this.element);
            if (this.mode == Mode.RCDATA) {
                references(end);
            }
            this.index = end;
            if (end < this.text.length()) {
                this.mode = Mode.CONTENT;
                this.element = "";
            }
        }

        // the references up to an index
        private void references(final int end) {
            var amp = this.text.indexOf('&', this.index);
            while (amp >= 0 && amp < end) {
                final var reference = References.at(this.text, amp);
                var next = amp + 1;
                if (reference.isPresent() && reference.get().end() <= end) {
                    next = reference.get().end();
                    add(amp, next, TokenType.ESCAPE);
                }
                amp = this.text.indexOf('&', next);
            }
        }

        // colours the characters from the index up to an end and goes on there
        private void take(final int end, final TokenType type) {
            add(this.index, end, type);
            this.index = end;
        }

        private void add(final int start, final int end, final TokenType type) {
            if (end > start) {
                this.tokens.add(new Token(start, end - start, type));
            }
        }
    }
}
