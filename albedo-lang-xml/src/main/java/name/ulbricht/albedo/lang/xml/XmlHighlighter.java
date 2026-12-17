package name.ulbricht.albedo.lang.xml;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import name.ulbricht.albedo.spi.Highlighter;
import name.ulbricht.albedo.spi.LineResult;
import name.ulbricht.albedo.spi.Token;
import name.ulbricht.albedo.spi.TokenType;

/// Colours an XML text: tags with their names, attributes and values, references, comments, CDATA sections,
/// processing instructions and the document type. A comment, a CDATA section, a tag, an attribute value and a quoted
/// literal in the document type may go on over several lines; the state tells where a line starts.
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

        /// A processing instruction in the internal subset after its target.
        SUBSET_INSTRUCTION,

        /// An attribute value, or a quoted literal in the document type.
        VALUE,

        /// The document type declaration.
        DOCTYPE,

        /// The internal subset of the document type declaration, in square brackets.
        SUBSET
    }

    /// Where a line starts.
    ///
    /// @param mode what the line starts in
    /// @param quote the quote that ends a value
    /// @param back where a value goes back to, a tag, an instruction, the document type or its subset; where a comment
    /// goes back to, the content or the subset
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
                    case COMMENT -> comment(this.index);
                    case CDATA -> cdata();
                    case TAG, INSTRUCTION, SUBSET_INSTRUCTION -> tag();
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
                comment(start + 4);
            } else if (this.text.startsWith("<![CDATA[", start)) {
                add(start, start + 9, TokenType.PUNCTUATION);
                this.index = start + 9;
                this.mode = Mode.CDATA;
            } else if (this.text.startsWith("<!DOCTYPE", start)) {
                add(start, start + 9, TokenType.KEYWORD);
                this.index = start + 9;
                this.mode = Mode.DOCTYPE;
            } else if (this.text.startsWith("<?", start)) {
                instruction(Mode.INSTRUCTION);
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

        // the start of an instruction with its target
        private void instruction(final Mode instruction) {
            final var target = this.index + 2;
            add(this.index, target, TokenType.PUNCTUATION);
            final var end = Names.end(this.text, target);
            add(target, end, TokenType.KEYWORD);
            this.index = end;
            this.mode = instruction;
        }

        private static boolean isInstruction(final Mode mode) {
            return mode == Mode.INSTRUCTION || mode == Mode.SUBSET_INSTRUCTION;
        }

        // a reference, or an error for an ampersand that starts none
        private void reference() {
            final var length = Names.referenceLength(this.text, this.index);
            add(this.index, this.index + Math.max(length, 1), length < 0 ? TokenType.ERROR : TokenType.ESCAPE);
            this.index += Math.max(length, 1);
        }

        // the rest of a comment from the index up to its end, searched for from the given index, so that the "-" of
        // the opening "<!--" does not count; the end leads back to where the comment started
        private void comment(final int from) {
            final var found = this.text.indexOf("-->", from);
            final var stop = found < 0 ? this.text.length() : found + 3;
            add(this.index, stop, TokenType.COMMENT);
            this.index = stop;
            if (found >= 0) {
                this.mode = this.back;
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
            final var instruction = isInstruction(this.mode);
            if (Character.isWhitespace(c)) {
                this.index++;
            } else if (instruction && this.text.startsWith("?>", start)) {
                add(start, start + 2, TokenType.PUNCTUATION);
                this.index = start + 2;
                this.mode = this.mode == Mode.INSTRUCTION ? Mode.CONTENT : Mode.SUBSET;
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
            // in an instruction a quote is just a character, such as an apostrophe; its "?>" ends it all the same
            final var close = isInstruction(this.back) ? this.text.indexOf("?>", start) : -1;
            if (close >= 0 && close < end) {
                add(from, close, TokenType.STRING);
                this.index = close;
                this.mode = this.back;
            } else if (end < this.text.length() && this.text.charAt(end) == this.quote) {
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
                comment(start + 4);
            } else if (this.text.startsWith("<?", start)) {
                instruction(Mode.SUBSET_INSTRUCTION);
            } else if (this.text.startsWith("<!", start)) {
                final var end = Names.end(this.text, start + 2);
                add(start, end, TokenType.KEYWORD);
                this.index = Math.max(end, start + 2);
            } else if (c == '>') {
                add(start, start + 1, TokenType.PUNCTUATION);
                this.index++;
            } else if (c == '%' && (start + 1 == this.text.length() || isSpace(this.text.charAt(start + 1)))) {
                // the mark of a parameter entity's declaration, <!ENTITY % name ...>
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
                // a value that may go on in the next lines, and leads back to the declaration
                this.quoteAt = start;
                this.index++;
                this.quote = c;
                this.back = this.mode;
                this.mode = Mode.VALUE;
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

        // white space as XML knows it
        private static boolean isSpace(final char c) {
            return c == ' ' || c == '\t' || c == '\r' || c == '\n';
        }

        private void add(final int start, final int end, final TokenType type) {
            if (end > start) {
                this.tokens.add(new Token(start, end - start, type));
            }
        }
    }
}
