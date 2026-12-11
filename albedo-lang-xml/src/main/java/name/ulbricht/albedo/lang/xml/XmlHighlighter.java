package name.ulbricht.albedo.lang.xml;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import name.ulbricht.albedo.spi.Highlighter;
import name.ulbricht.albedo.spi.LineResult;
import name.ulbricht.albedo.spi.Token;
import name.ulbricht.albedo.spi.TokenType;

/// Colours an XML text: tags with their names, attributes and values, references, comments, CDATA sections,
/// processing instructions and the document type. A comment, a CDATA section, a tag and an attribute value may go on
/// over several lines; the state tells where a line starts.
final class XmlHighlighter implements Highlighter {

    /// What a line starts in.
    enum Mode {

        /// Text between tags.
        CONTENT,

        /// A comment.
        COMMENT,

        /// A CDATA section.
        CDATA,

        /// A start or end tag after its name.
        TAG,

        /// A processing instruction after its target.
        INSTRUCTION,

        /// An attribute value.
        VALUE,

        /// The document type declaration.
        DOCTYPE,

        /// The internal subset of the document type declaration, in square brackets.
        SUBSET
    }

    /// Where a line starts.
    ///
    /// @param mode what the line starts in
    /// @param quote the quote that ends an attribute value
    /// @param back where a value goes back to, a tag or an instruction; where a comment goes back to, the content or
    /// the subset
    record Start(Mode mode, char quote, Mode back) implements Highlighter.State {

        /// The start of a text.
        static final Start TEXT = new Start(Mode.CONTENT, ' ', Mode.CONTENT);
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
        private Mode back;
        private int index;
        private int quoteAt = -1;

        Line(final String text, final Start start) {
            this.text = text;
            this.mode = start.mode();
            this.quote = start.quote();
            this.back = start.back();
        }

        LineResult run() {
            while (this.index < this.text.length()) {
                switch (this.mode) {
                    case CONTENT -> content();
                    case COMMENT -> until("-->", TokenType.COMMENT, this.back);
                    case CDATA -> cdata();
                    case TAG, INSTRUCTION -> tag();
                    case VALUE -> value();
                    case DOCTYPE -> doctype();
                    default -> subset();
                }
            }
            if (this.quoteAt >= 0) {
                // a value that opens at the end of the line
                add(this.quoteAt, this.quoteAt + 1, TokenType.STRING);
            }
            // the quote and the way back count only inside a value or a comment; elsewhere they would make equal
            // line starts differ
            final var value = this.mode == Mode.VALUE;
            return new LineResult(this.tokens, new Start(this.mode, value ? this.quote : ' ',
                    value || this.mode == Mode.COMMENT ? this.back : Mode.CONTENT));
        }

        private void content() {
            final var start = this.index;
            final var c = this.text.charAt(start);
            if (c == '&') {
                reference();
            } else if (c != '<') {
                var end = start;
                while (end < this.text.length() && this.text.charAt(end) != '<' && this.text.charAt(end) != '&') {
                    end++;
                }
                // only inside this piece of text, so a long line is not searched again for every piece
                final var bad = this.text.substring(start, Math.min(end + 2, this.text.length())).indexOf("]]>");
                if (bad >= 0 && start + bad < end) {
                    add(start + bad, start + bad + 3, TokenType.ERROR);
                    end = start + bad + 3;
                }
                this.index = end;
            } else if (this.text.startsWith("<!--", start)) {
                this.back = Mode.CONTENT;
                this.mode = Mode.COMMENT;
                this.index = start;
                until("-->", TokenType.COMMENT, Mode.CONTENT);
            } else if (this.text.startsWith("<![CDATA[", start)) {
                add(start, start + 9, TokenType.PUNCTUATION);
                this.index = start + 9;
                this.mode = Mode.CDATA;
            } else if (this.text.startsWith("<!DOCTYPE", start)) {
                add(start, start + 9, TokenType.KEYWORD);
                this.index = start + 9;
                this.mode = Mode.DOCTYPE;
            } else if (this.text.startsWith("<?", start)) {
                add(start, start + 2, TokenType.PUNCTUATION);
                final var end = Names.end(this.text, start + 2);
                add(start + 2, end, TokenType.KEYWORD);
                this.index = end;
                this.mode = Mode.INSTRUCTION;
            } else {
                final var open = this.text.startsWith("</", start) ? 2 : 1;
                final var end = Names.end(this.text, start + open);
                if (end == start + open) {
                    add(start, start + 1, TokenType.ERROR);
                    this.index = start + 1;
                    return;
                }
                add(start, start + open, TokenType.PUNCTUATION);
                add(start + open, end, TokenType.NAME);
                this.index = end;
                this.mode = Mode.TAG;
            }
        }

        // a reference, or an error for an ampersand that starts none
        private void reference() {
            final var length = Names.referenceLength(this.text, this.index);
            add(this.index, this.index + Math.max(length, 1), length < 0 ? TokenType.ERROR : TokenType.ESCAPE);
            this.index += Math.max(length, 1);
        }

        // the rest of a comment up to its end, which leads back to the given mode
        private void until(final String end, final TokenType type, final Mode after) {
            final var found = this.text.indexOf(end, this.index);
            final var stop = found < 0 ? this.text.length() : found + end.length();
            add(this.index, stop, type);
            this.index = stop;
            if (found >= 0) {
                this.mode = after;
            }
        }

        private void cdata() {
            final var found = this.text.indexOf("]]>", this.index);
            if (found < 0) {
                this.index = this.text.length();
                return;
            }
            add(found, found + 3, TokenType.PUNCTUATION);
            this.index = found + 3;
            this.mode = Mode.CONTENT;
        }

        private void tag() {
            final var start = this.index;
            final var c = this.text.charAt(start);
            final var instruction = this.mode == Mode.INSTRUCTION;
            if (Character.isWhitespace(c)) {
                this.index++;
            } else if (instruction && this.text.startsWith("?>", start)) {
                add(start, start + 2, TokenType.PUNCTUATION);
                this.index = start + 2;
                this.mode = Mode.CONTENT;
            } else if (!instruction && (c == '>' || this.text.startsWith("/>", start))) {
                final var end = c == '>' ? start + 1 : start + 2;
                add(start, end, TokenType.PUNCTUATION);
                this.index = end;
                this.mode = Mode.CONTENT;
            } else if (c == '=') {
                add(start, start + 1, TokenType.OPERATOR);
                this.index++;
            } else if (c == '"' || c == '\'') {
                // the quote belongs to the first piece of the value
                this.quoteAt = start;
                this.index++;
                this.quote = c;
                this.back = this.mode;
                this.mode = Mode.VALUE;
            } else if (Names.isStart(c)) {
                final var end = Names.end(this.text, start);
                add(start, end, TokenType.ATTRIBUTE);
                this.index = end;
            } else {
                // in an instruction anything may stand; in a tag it is a mistake
                if (!instruction) {
                    add(start, start + 1, TokenType.ERROR);
                }
                this.index++;
            }
        }

        private void value() {
            final var start = this.index;
            final var c = this.text.charAt(start);
            final var from = this.quoteAt >= 0 ? this.quoteAt : start;
            this.quoteAt = -1;
            if (from < start && this.back == Mode.TAG && (c == '&' || c == '<')) {
                add(from, start, TokenType.STRING);
            }
            if (c == '&' && this.back == Mode.TAG) {
                reference();
                return;
            }
            if (c == '<' && this.back == Mode.TAG) {
                add(start, start + 1, TokenType.ERROR);
                this.index++;
                return;
            }
            var end = start;
            while (end < this.text.length() && this.text.charAt(end) != this.quote
                    && (this.back != Mode.TAG || this.text.charAt(end) != '&' && this.text.charAt(end) != '<')) {
                end++;
            }
            if (end < this.text.length() && this.text.charAt(end) == this.quote) {
                add(from, end + 1, TokenType.STRING);
                this.index = end + 1;
                this.mode = this.back;
            } else {
                add(from, end, TokenType.STRING);
                this.index = end;
            }
        }

        private void doctype() {
            final var start = this.index;
            final var c = this.text.charAt(start);
            if (c == '>') {
                add(start, start + 1, TokenType.PUNCTUATION);
                this.index++;
                this.mode = Mode.CONTENT;
            } else if (c == '[') {
                add(start, start + 1, TokenType.PUNCTUATION);
                this.index++;
                this.mode = Mode.SUBSET;
            } else {
                declarationPart(start, c);
            }
        }

        private void subset() {
            final var start = this.index;
            final var c = this.text.charAt(start);
            if (c == ']') {
                add(start, start + 1, TokenType.PUNCTUATION);
                this.index++;
                this.mode = Mode.DOCTYPE;
            } else if (this.text.startsWith("<!--", start)) {
                this.back = Mode.SUBSET;
                this.mode = Mode.COMMENT;
                until("-->", TokenType.COMMENT, Mode.SUBSET);
            } else if (this.text.startsWith("<!", start)) {
                final var end = Names.end(this.text, start + 2);
                add(start, end, TokenType.KEYWORD);
                this.index = Math.max(end, start + 2);
            } else if (c == '>') {
                add(start, start + 1, TokenType.PUNCTUATION);
                this.index++;
            } else if (c == '%' || c == '&') {
                final var length = Names.referenceLength(this.text, start);
                add(start, start + Math.max(length, 1), length < 0 ? TokenType.ERROR : TokenType.ESCAPE);
                this.index += Math.max(length, 1);
            } else {
                declarationPart(start, c);
            }
        }

        // a quoted literal, a keyword, a name or anything else inside a declaration
        private void declarationPart(final int start, final char c) {
            if (c == '"' || c == '\'') {
                final var close = this.text.indexOf(c, start + 1);
                final var end = close < 0 ? this.text.length() : close + 1;
                add(start, end, TokenType.STRING);
                this.index = end;
            } else if (Names.isStart(c)) {
                final var end = Names.end(this.text, start);
                final var word = this.text.substring(start, end);
                add(start, end, word.equals(word.toUpperCase(Locale.ROOT)) && word.length() > 1
                        ? TokenType.KEYWORD : TokenType.NAME);
                this.index = end;
            } else {
                this.index++;
            }
        }

        private void add(final int start, final int end, final TokenType type) {
            if (end > start) {
                this.tokens.add(new Token(start, end - start, type));
            }
        }
    }
}
