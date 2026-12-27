package name.ulbricht.albedo.lang.html;

import java.util.ArrayList;
import java.util.List;

/// Splits an HTML text into its items: tags with their attributes, text, comments and the document type, the way a
/// browser reads them. Every text has items, also one with mistakes: a `<` that starts no tag is text, a tag or a
/// comment without its end goes on to the end of the text, and the content of a script, a style, a title or a text
/// area is text up to its end tag.
final class Markup {

    private Markup() {
    }

    /// What an item is.
    enum Kind {

        /// A start tag, `<name ...>`, also one that ends with `/>`.
        START,

        /// An end tag, `</name>`.
        END,

        /// Text between tags, in which references count.
        TEXT,

        /// The content of a script or a style: text without references.
        RAW,

        /// The content of a title or a text area: text with references, but without tags.
        RCDATA,

        /// A comment, `<!-- ... -->`; also what HTML reads as one, such as `<?php ... >`.
        COMMENT,

        /// The document type, `<!DOCTYPE html>`.
        DOCTYPE
    }

    /// An attribute of a tag, as written.
    ///
    /// @param name the name as written
    /// @param start the index of the first character of its name
    /// @param end the index after its value, with the quote, or after its name if it has no value
    /// @param valueStart the index of the first character of its value, without the quote; -1 without a value
    /// @param valueEnd the index after the last character of its value, without the quote; -1 without a value
    record Attribute(String name, int start, int end, int valueStart, int valueEnd) {

        /// Returns the value as written; references are not resolved.
        ///
        /// @param text the whole text
        /// @return the value; empty if the attribute has none
        String value(final String text) {
            return this.valueStart < 0 ? "" : text.substring(this.valueStart, this.valueEnd);
        }
    }

    /// An item of the text.
    ///
    /// @param kind what it is
    /// @param start the index of its first character
    /// @param end the index after its last character
    /// @param name the name of a tag as written; empty for other items
    /// @param attributes the attributes of a tag, in the order they are written
    /// @param selfClosing whether a start tag ends with `/>`
    /// @param ended whether a tag, a comment or the document type has its end; text always has
    record Item(Kind kind, int start, int end, String name, List<Attribute> attributes, boolean selfClosing,
            boolean ended) {

        /// Returns the characters of the item.
        ///
        /// @param text the whole text
        /// @return its characters
        String text(final String text) {
            return text.substring(this.start, this.end);
        }

        /// Returns the index after the name of a tag.
        ///
        /// @return the index after its name
        int nameEnd() {
            return nameStart() + this.name.length();
        }

        /// Returns the index of the name of a tag.
        ///
        /// @return the index of its name
        int nameStart() {
            return this.start + (this.kind == Kind.END ? 2 : 1);
        }
    }

    /// Splits a text.
    ///
    /// @param text the text
    /// @return the items, in the order of the text, without gaps
    static List<Item> items(final String text) {
        final var items = new ArrayList<Item>();
        var index = 0;
        var foreign = Foreign.NONE;
        while (index < text.length()) {
            final var item = item(text, index);
            items.add(item);
            index = item.end();
            final var key = Elements.key(item.name());
            if (item.kind() == Kind.END) {
                foreign = foreign.leave(key);
            } else if (opens(item, key, foreign)) {
                foreign = foreign.enter(key);
                final var raw = Elements.RAW_TEXT.contains(key);
                if (raw || Elements.ESCAPABLE_RAW_TEXT.contains(key)) {
                    final var end = rawEnd(text, index, key);
                    if (end > index) {
                        items.add(plain(raw ? Kind.RAW : Kind.RCDATA, index, end, true));
                        index = end;
                    }
                }
            }
        }
        return items;
    }

    private static Item item(final String text, final int start) {
        if (!opensMarkup(text, start)) {
            return plain(Kind.TEXT, start, nextMarkup(text, start + 1), true);
        }
        if (text.startsWith("<!--", start)) {
            return comment(text, start);
        }
        if (text.regionMatches(true, start, "<!doctype", 0, 9)) {
            return declaration(Kind.DOCTYPE, text, start);
        }
        if (text.startsWith("<!", start) || text.startsWith("<?", start)) {
            return declaration(Kind.COMMENT, text, start);
        }
        return tag(text, start);
    }

    // whether an item is the start tag of an element that is open after it; `/>` ends an element only in SVG and
    // MathML, a script in HTML goes on up to its end tag
    private static boolean opens(final Item item, final String key, final Foreign foreign) {
        final var ends = item.selfClosing() && (foreign.inside() || Elements.FOREIGN.contains(key));
        return item.kind() == Kind.START && item.ended() && !ends;
    }

    /// Tells whether a character is white space as HTML knows it.
    ///
    /// @param c the character
    /// @return `true` for a space, a tab, a line feed, a form feed or a carriage return
    static boolean isSpace(final char c) {
        return c == ' ' || c == '\t' || c == '\n' || c == '\f' || c == '\r';
    }

    /// Tells whether a text holds only white space as HTML knows it.
    ///
    /// @param text the text
    /// @return `true` if the text is empty or holds nothing else
    static boolean isBlank(final CharSequence text) {
        return text.chars().allMatch(c -> isSpace((char) c));
    }

    /// Tells whether a `<` at an index starts a tag, a comment or a declaration, rather than standing for itself.
    ///
    /// @param text the text
    /// @param index the index
    /// @return `true` if markup starts there
    static boolean opensMarkup(final CharSequence text, final int index) {
        if (text.charAt(index) != '<' || index + 1 >= text.length()) {
            return false;
        }
        final var next = text.charAt(index + 1);
        return isLetter(next) || next == '!' || next == '?'
                || next == '/' && index + 2 < text.length() && isLetter(text.charAt(index + 2));
    }

    /// Tells whether a character is an ASCII letter, with which a tag name starts.
    ///
    /// @param c the character
    /// @return `true` if it is
    static boolean isLetter(final char c) {
        return c >= 'a' && c <= 'z' || c >= 'A' && c <= 'Z';
    }

    /// Finds where the content of a script, a style, a title or a text area ends: at its end tag.
    ///
    /// @param text the text
    /// @param from the index after its start tag
    /// @param name the name of the element, in lower case
    /// @return the index of its end tag; the end of the text if it has none
    static int rawEnd(final String text, final int from, final String name) {
        var index = from;
        while (true) {
            final var found = text.indexOf("</", index);
            if (found < 0) {
                return text.length();
            }
            final var after = found + 2 + name.length();
            if (text.regionMatches(true, found + 2, name, 0, name.length())
                    && (after >= text.length() || isSpace(text.charAt(after)) || text.charAt(after) == '/'
                            || text.charAt(after) == '>')) {
                return found;
            }
            index = found + 2;
        }
    }

    private static Item plain(final Kind kind, final int start, final int end, final boolean ended) {
        return new Item(kind, start, end, "", List.of(), false, ended);
    }

    private static int nextMarkup(final String text, final int from) {
        var index = text.indexOf('<', from);
        while (index >= 0 && !opensMarkup(text, index)) {
            index = text.indexOf('<', index + 1);
        }
        return index < 0 ? text.length() : index;
    }

    // what goes on up to the next `>`
    private static Item declaration(final Kind kind, final String text, final int start) {
        final var end = text.indexOf('>', start);
        return plain(kind, start, end < 0 ? text.length() : end + 1, end >= 0);
    }

    // a comment: `<!-->` and `<!--->` are comments too, though wrong ones
    private static Item comment(final String text, final int start) {
        final var content = start + 4;
        if (text.startsWith(">", content)) {
            return plain(Kind.COMMENT, start, content + 1, true);
        }
        if (text.startsWith("->", content)) {
            return plain(Kind.COMMENT, start, content + 2, true);
        }
        final var found = text.indexOf("-->", content);
        return plain(Kind.COMMENT, start, found < 0 ? text.length() : found + 3, found >= 0);
    }

    // a start or end tag with its attributes; a quoted value may hold a `>`
    private static Item tag(final String text, final int start) {
        final var length = text.length();
        final var kind = text.charAt(start + 1) == '/' ? Kind.END : Kind.START;
        var i = start + (kind == Kind.END ? 2 : 1);
        final var nameStart = i;
        while (i < length && !isSpace(text.charAt(i)) && text.charAt(i) != '/' && text.charAt(i) != '>') {
            i++;
        }
        final var name = text.substring(nameStart, i);
        final var attributes = new ArrayList<Attribute>();
        while (true) {
            i = skipSpaces(text, i);
            if (i >= length) {
                return new Item(kind, start, length, name, attributes, false, false);
            }
            final var c = text.charAt(i);
            if (c == '>') {
                return new Item(kind, start, i + 1, name, attributes, false, true);
            }
            if (c == '/') {
                if (i + 1 < length && text.charAt(i + 1) == '>') {
                    return new Item(kind, start, i + 2, name, attributes, true, true);
                }
                i++;
                continue;
            }
            i = attribute(text, i, attributes);
        }
    }

    // an attribute from its name on; returns the index after it
    private static int attribute(final String text, final int start, final List<Attribute> attributes) {
        // the first character may be anything, even a `=`
        var nameEnd = start + 1;
        while (nameEnd < text.length() && !isSpace(text.charAt(nameEnd)) && "/>=".indexOf(text.charAt(nameEnd)) < 0) {
            nameEnd++;
        }
        final var name = text.substring(start, nameEnd);
        final var equals = skipSpaces(text, nameEnd);
        final var attribute = text.startsWith("=", equals)
                ? withValue(text, name, start, skipSpaces(text, equals + 1))
                : new Attribute(name, start, nameEnd, -1, -1);
        attributes.add(attribute);
        return attribute.end();
    }

    // an attribute with the value that starts at an index, in quotes or without
    private static Attribute withValue(final String text, final String name, final int start, final int valueStart) {
        if (text.startsWith("\"", valueStart) || text.startsWith("'", valueStart)) {
            final var open = valueStart + 1;
            final var close = text.indexOf(text.charAt(valueStart), open);
            return close < 0 ? new Attribute(name, start, text.length(), open, text.length())
                    : new Attribute(name, start, close + 1, open, close);
        }
        var end = valueStart;
        while (end < text.length() && !isSpace(text.charAt(end)) && text.charAt(end) != '>') {
            end++;
        }
        return new Attribute(name, start, end, valueStart, end);
    }

    private static int skipSpaces(final String text, final int from) {
        var index = from;
        while (index < text.length() && isSpace(text.charAt(index))) {
            index++;
        }
        return index;
    }
}
