package name.ulbricht.albedo.lang.properties;

import java.util.ArrayList;
import java.util.List;

/// A Properties text split into its entries, as `java.util.Properties.load` splits it: blank lines, comments and
/// properties, whose logical line may go on over several lines.
final class Entries {

    private Entries() {
    }

    /// One entry of the text.
    sealed interface Entry {
    }

    /// A line without meaning: it holds nothing but white space, or only a backslash, which joins nothing to the next
    /// line, so that one is read as if it came first.
    ///
    /// @param line the index of the line
    record Blank(int line) implements Entry {
    }

    /// A comment line.
    ///
    /// @param line the index of the line
    /// @param text the comment from its `#` or `!` on
    record Comment(int line, String text) implements Entry {
    }

    /// A key with its value.
    ///
    /// @param firstLine the index of the first line
    /// @param pieces the lines of the entry without their leading white space and without the backslash that joins
    ///     the next line
    /// @param keyEnd the index after the key in the joined pieces
    /// @param valueStart the index of the value in the joined pieces
    record Property(int firstLine, List<Piece> pieces, int keyEnd, int valueStart) implements Entry {

        /// Returns the pieces joined, as the logical line that `Properties.load` reads.
        ///
        /// @return the logical line
        String logical() {
            final var result = new StringBuilder();
            this.pieces.forEach(piece -> result.append(piece.text()));
            return result.toString();
        }

        /// Returns the key as it is written.
        ///
        /// @return the key with its escapes
        String rawKey() {
            return logical().substring(0, this.keyEnd);
        }

        /// Tells whether the key and its separator lie on the first line, so the entry can be laid out anew.
        ///
        /// @return `true` if the value starts on the first line or at its end
        boolean simple() {
            return this.valueStart <= this.pieces.getFirst().text().length();
        }

        /// Returns the offset in the text of an index in the logical line.
        ///
        /// @param index the index in the logical line
        /// @return the offset in the text
        int offset(final int index) {
            var rest = index;
            for (final var piece : this.pieces) {
                if (rest < piece.text().length()) {
                    return piece.offset() + rest;
                }
                rest -= piece.text().length();
            }
            final var last = this.pieces.getLast();
            return last.offset() + last.text().length() + rest;
        }
    }

    /// One line of a property.
    ///
    /// @param offset the offset of the piece in the text
    /// @param text the line without its leading white space and without the backslash that joins the next line
    /// @param joined `true` if a backslash joins the next line
    record Piece(int offset, String text, boolean joined) {
    }

    /// Splits a text into its entries.
    ///
    /// @param text the text; lines are separated by `\n`
    /// @return the entries, in the order of the text
    static List<Entry> parse(final String text) {
        final var lines = text.split("\n", -1);
        final var entries = new ArrayList<Entry>();
        var offset = 0;
        var index = 0;
        while (index < lines.length) {
            final var line = lines[index];
            final var start = Syntax.skipWhitespace(line, 0);
            if (start == line.length() || joinsNothing(lines, index, start)) {
                entries.add(new Blank(index));
            } else if (Syntax.startsComment(line.charAt(start))) {
                entries.add(new Comment(index, line.substring(start)));
            } else {
                final var first = index;
                final var pieces = new ArrayList<Piece>();
                var lineOffset = offset;
                var current = line;
                var from = start;
                while (true) {
                    final var joined = Syntax.continues(current);
                    pieces.add(new Piece(lineOffset + from,
                            current.substring(from, current.length() - (joined ? 1 : 0)), joined));
                    if (!joined || index + 1 >= lines.length) {
                        break;
                    }
                    lineOffset += current.length() + 1;
                    index++;
                    current = lines[index];
                    from = Syntax.skipWhitespace(current, 0);
                    if (from == current.length()) {
                        // an empty line ends the entry
                        pieces.add(new Piece(lineOffset + from, "", false));
                        break;
                    }
                }
                offset = lineOffset;
                line(entries, first, pieces);
                offset += lines[index].length() + 1;
                index++;
                continue;
            }
            offset += line.length() + 1;
            index++;
        }
        return entries;
    }

    // whether a line where an entry could start holds only a backslash; at the end of the text, where no line follows
    // or only an empty one without a line separator, java.util.Properties reads an entry with an empty key instead
    private static boolean joinsNothing(final String[] lines, final int index, final int start) {
        return lines[index].length() == start + 1 && lines[index].charAt(start) == '\\'
                && !(index == lines.length - 1 || index == lines.length - 2 && lines[index + 1].isEmpty());
    }

    private static void line(final List<Entry> entries, final int first, final List<Piece> pieces) {
        final var logical = new StringBuilder();
        pieces.forEach(piece -> logical.append(piece.text()));
        var keyEnd = 0;
        while (keyEnd < logical.length() && !Syntax.endsKey(logical.charAt(keyEnd))) {
            keyEnd += logical.charAt(keyEnd) == '\\' ? 2 : 1;
        }
        keyEnd = Math.min(keyEnd, logical.length());
        var valueStart = Syntax.skipWhitespace(logical.toString(), keyEnd);
        if (valueStart < logical.length() && (logical.charAt(valueStart) == '=' || logical.charAt(valueStart) == ':')) {
            valueStart = Syntax.skipWhitespace(logical.toString(), valueStart + 1);
        }
        entries.add(new Property(first, List.copyOf(pieces), keyEnd, valueStart));
    }
}
