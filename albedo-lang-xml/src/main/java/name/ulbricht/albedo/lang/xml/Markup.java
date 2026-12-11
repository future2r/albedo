package name.ulbricht.albedo.lang.xml;

import java.util.ArrayList;
import java.util.List;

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
    record Item(Kind kind, int start, int end) {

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
            final var start = index;
            final Kind kind;
            if (text.charAt(start) != '<') {
                final var next = text.indexOf('<', start);
                index = next < 0 ? text.length() : next;
                kind = Kind.TEXT;
            } else if (text.startsWith("<!--", start)) {
                index = after(text, "-->", start + 4);
                kind = Kind.COMMENT;
            } else if (text.startsWith("<![CDATA[", start)) {
                index = after(text, "]]>", start + 9);
                kind = Kind.CDATA;
            } else if (text.startsWith("<?", start)) {
                index = after(text, "?>", start + 2);
                kind = Kind.INSTRUCTION;
            } else if (text.startsWith("<!", start)) {
                index = declarationEnd(text, start + 2);
                kind = Kind.DOCTYPE;
            } else {
                index = tagEnd(text, start + 1);
                if (text.startsWith("</", start)) {
                    kind = Kind.END;
                } else {
                    kind = text.startsWith("/>", index - 2) ? Kind.EMPTY : Kind.START;
                }
            }
            items.add(new Item(kind, start, index));
        }
        return items;
    }

    /// Tells whether a text holds only white space as XML knows it: spaces, tabs, carriage returns and line feeds,
    /// not the other white space of Unicode.
    ///
    /// @param text the text
    /// @return `true` if the text is empty or holds nothing else
    static boolean isBlank(final String text) {
        return text.chars().allMatch(c -> c == ' ' || c == '\t' || c == '\r' || c == '\n');
    }

    private static int after(final String text, final String end, final int from) {
        final var found = text.indexOf(end, from);
        return found < 0 ? text.length() : found + end.length();
    }

    // the end of a tag, whose quoted values may hold a ">"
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
        return text.length();
    }

    // the end of the document type, whose internal subset in square brackets holds declarations with ">", comments
    // and instructions
    private static int declarationEnd(final String text, final int from) {
        var quote = (char) 0;
        var subset = false;
        for (var i = from; i < text.length(); i++) {
            final var c = text.charAt(i);
            if (quote != 0) {
                if (c == quote) {
                    quote = 0;
                }
            } else if (subset && text.startsWith("<!--", i)) {
                i = after(text, "-->", i + 4) - 1;
            } else if (subset && text.startsWith("<?", i)) {
                // an instruction, whose quotes and brackets mean nothing
                i = after(text, "?>", i + 2) - 1;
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
        return text.length();
    }
}
