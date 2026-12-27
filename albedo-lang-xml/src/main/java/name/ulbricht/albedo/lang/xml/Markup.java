package name.ulbricht.albedo.lang.xml;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/// Splits an XML text into its items: tags, text, comments, CDATA sections, processing instructions and the
/// document type. It expects a well-formed text; for any other it still ends, with items that may be wrong.
final class Markup {

    private Markup() {
    }

    /// What an item is.
    enum Kind {

        /// A start tag, `<name ...>`.
        START,

        /// A start tag that is also the end, `<name .../>`.
        EMPTY,

        /// An end tag, `</name>`.
        END,

        /// Text between tags.
        TEXT,

        /// `<!-- ... -->`
        COMMENT,

        /// `<![CDATA[ ... ]]>`
        CDATA,

        /// `<? ... ?>`, also the XML declaration.
        INSTRUCTION,

        /// `<!DOCTYPE ...>`
        DOCTYPE
    }

    /// An item of the text.
    ///
    /// @param kind what it is
    /// @param start the index of its first character
    /// @param end the index after its last character
    /// @param ended whether it has its closing characters, such as the `>` of a tag; only the last item can be cut off
    ///     by the end of the text
    record Item(Kind kind, int start, int end, boolean ended) {

        /// Returns the characters of the item.
        ///
        /// @param text the whole text
        /// @return its characters
        String text(final String text) {
            return text.substring(this.start, this.end);
        }
    }

    /// Splits a text.
    ///
    /// @param text the text
    /// @return the items, in the order of the text, without gaps
    static List<Item> items(final String text) {
        final var items = new ArrayList<Item>();
        var index = 0;
        while (index < text.length()) {
            final var item = item(text, index);
            items.add(item);
            index = item.end();
        }
        return items;
    }

    private static Item item(final String text, final int start) {
        if (text.charAt(start) != '<') {
            final var next = text.indexOf('<', start);
            return new Item(Kind.TEXT, start, next < 0 ? text.length() : next, true);
        }
        if (text.startsWith("<!--", start)) {
            return item(Kind.COMMENT, text, start, after(text, "-->", start + 4));
        }
        if (text.startsWith("<![CDATA[", start)) {
            return item(Kind.CDATA, text, start, after(text, "]]>", start + 9));
        }
        if (text.startsWith("<?", start)) {
            return item(Kind.INSTRUCTION, text, start, after(text, "?>", start + 2));
        }
        if (text.startsWith("<!", start)) {
            return item(Kind.DOCTYPE, text, start, declarationEnd(text, start + 2));
        }
        final var end = tagEnd(text, start + 1);
        if (text.startsWith("</", start)) {
            return item(Kind.END, text, start, end);
        }
        return item(end >= 0 && text.startsWith("/>", end - 2) ? Kind.EMPTY : Kind.START, text, start, end);
    }

    // an item with an end, which is -1 if the end of the text cuts it off
    private static Item item(final Kind kind, final String text, final int start, final int end) {
        return new Item(kind, start, end < 0 ? text.length() : end, end >= 0);
    }

    /// Tells whether a text holds only white space as XML knows it: spaces, tabs, carriage returns and line feeds,
    /// not the other white space of Unicode.
    ///
    /// @param text the text
    /// @return `true` if the text is empty or holds nothing else
    static boolean isBlank(final String text) {
        return text.chars().allMatch(c -> c == ' ' || c == '\t' || c == '\r' || c == '\n');
    }

    /// An attribute of a start tag, as written.
    ///
    /// @param name the name with its prefix, if it has one
    /// @param value the value without its quotes; references in it are not resolved
    /// @param valueStart the index of the first character of the value in the whole text
    record Attribute(String name, String value, int valueStart) {
    }

    /// Lists the attributes of a start tag or an empty-element tag.
    ///
    /// @param text the whole text
    /// @param tag the tag
    /// @return the attributes, in the order they are written; those that are not complete are left out
    static List<Attribute> attributes(final String text, final Item tag) {
        final var attributes = new ArrayList<Attribute>();
        // the name of the element
        var nameEnd = tag.start() + 1;
        while (nameEnd < tag.end() && !isSpace(text.charAt(nameEnd)) && text.charAt(nameEnd) != '/'
                && text.charAt(nameEnd) != '>') {
            nameEnd++;
        }
        var attribute = attribute(text, nameEnd, tag.end());
        while (attribute.isPresent()) {
            attributes.add(attribute.get());
            final var quote = attribute.get().valueStart() + attribute.get().value().length();
            attribute = attribute(text, quote + 1, tag.end());
        }
        return attributes;
    }

    // the next complete attribute between two indexes, empty if there is none
    private static Optional<Attribute> attribute(final String text, final int from, final int to) {
        final var start = skipSpaces(text, from, to);
        var nameEnd = start;
        while (nameEnd < to && !isSpace(text.charAt(nameEnd)) && "=/>".indexOf(text.charAt(nameEnd)) < 0) {
            nameEnd++;
        }
        final var equals = skipSpaces(text, nameEnd, to);
        if (nameEnd == start || equals >= to || text.charAt(equals) != '=') {
            return Optional.empty();
        }
        final var quote = skipSpaces(text, equals + 1, to);
        if (quote >= to || text.charAt(quote) != '"' && text.charAt(quote) != '\'') {
            return Optional.empty();
        }
        final var valueStart = quote + 1;
        final var end = text.indexOf(text.charAt(quote), valueStart);
        if (end < 0 || end >= to) {
            return Optional.empty();
        }
        return Optional.of(new Attribute(text.substring(start, nameEnd), text.substring(valueStart, end), valueStart));
    }

    private static int skipSpaces(final String text, final int from, final int to) {
        var index = from;
        while (index < to && isSpace(text.charAt(index))) {
            index++;
        }
        return index;
    }

    /// Writes a tag with as little white space as it needs: one space between its name and each attribute, none around
    /// the `=` of an attribute and none before `>` or `/>`. The values of the attributes stay as they are.
    ///
    /// @param tag a start tag, an empty-element tag or an end tag
    /// @return the tag
    static String normalizeTag(final String tag) {
        final var out = new StringBuilder(tag.length());
        var quote = (char) 0;
        var space = false;
        for (var i = 0; i < tag.length(); i++) {
            final var c = tag.charAt(i);
            if (quote != 0) {
                out.append(c);
                if (c == quote) {
                    quote = 0;
                }
                continue;
            }
            if (isSpace(c)) {
                space = true;
                continue;
            }
            final var closing = c == '>' || c == '/' && tag.startsWith("/>", i);
            if (space && !out.isEmpty() && c != '=' && !closing && out.charAt(out.length() - 1) != '=') {
                out.append(' ');
            }
            space = false;
            if (c == '"' || c == '\'') {
                quote = c;
            }
            out.append(c);
        }
        return out.toString();
    }

    private static boolean isSpace(final char c) {
        return c == ' ' || c == '\t' || c == '\r' || c == '\n';
    }

    // the index after the closing characters, -1 if they are missing
    private static int after(final String text, final String end, final int from) {
        final var found = text.indexOf(end, from);
        return found < 0 ? -1 : found + end.length();
    }

    // the end of a tag, whose quoted values may hold a ">"; -1 if it has none
    private static int tagEnd(final String text, final int from) {
        var quote = (char) 0;
        for (var i = from; i < text.length(); i++) {
            final var c = text.charAt(i);
            if (quote != 0) {
                if (c == quote) {
                    quote = 0;
                }
            } else if (c == '"' || c == '\'') {
                quote = c;
            } else if (c == '>') {
                return i + 1;
            }
        }
        return -1;
    }

    // the end of the document type, whose internal subset in square brackets holds declarations with ">", comments
    // and instructions; -1 if it has none
    private static int declarationEnd(final String text, final int from) {
        var quote = (char) 0;
        var subset = false;
        for (var i = from; i < text.length(); i++) {
            final var c = text.charAt(i);
            if (quote != 0) {
                if (c == quote) {
                    quote = 0;
                }
            } else if (subset && (text.startsWith("<!--", i) || text.startsWith("<?", i))) {
                // the quotes and brackets in a comment or an instruction mean nothing
                final var end = text.startsWith("<?", i) ? after(text, "?>", i + 2) : after(text, "-->", i + 4);
                if (end < 0) {
                    return -1;
                }
                i = end - 1;
            } else if (c == '"' || c == '\'') {
                quote = c;
            } else if (c == '[') {
                subset = true;
            } else if (c == ']') {
                subset = false;
            } else if (c == '>' && !subset) {
                return i + 1;
            }
        }
        return -1;
    }
}
