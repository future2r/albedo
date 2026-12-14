package name.ulbricht.albedo.lang.xml;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;

import name.ulbricht.albedo.spi.Fix;

/// Finds corrections for the error that makes a text not well-formed. The parser of the JDK says only where it
/// stopped, in words of the default locale; so the text is read again with [Markup], and the first mistake found
/// there is corrected if it lies where the parser stopped, or just before:
///
/// - an end tag of another element than the one that is open: rename it, or close the elements in between;
/// - an end tag with no element open: remove it;
/// - elements still open at the end of the text: add their end tags;
/// - an `&` that starts no reference: write `&amp;`;
/// - a `<` that starts no tag: write `&lt;`.
final class Repairs {

    private Repairs() {
    }

    /// Returns the corrections for an error.
    ///
    /// @param text the text; lines are separated by `\n`
    /// @param error the index where the parser stopped
    /// @return the corrections, in the order of the menu; empty if none fits
    static List<Fix> at(final String text, final int error) {
        final var open = new ArrayDeque<Open>();
        final var items = Markup.items(text);
        for (final var item : items) {
            final var fixes = switch (item.kind()) {
                case TEXT -> ampersand(text, item.start(), item.end(), error);
                case START, EMPTY -> tag(text, item, error, open);
                case END -> endTag(text, item, error, open);
                default -> List.<Fix>of();
            };
            if (fixes == null) {
                // a mistake, but not the one the parser found
                return List.of();
            }
            if (!fixes.isEmpty()) {
                return fixes;
            }
        }
        // the end tags fit only when the parser ran out of text, not for another error in the last item
        var last = text.length() - 1;
        while (last > 0 && Character.isWhitespace(text.charAt(last))) {
            last--;
        }
        if (open.isEmpty() || error < last) {
            return List.of();
        }
        return List.of(closeAll(text, open));
    }

    // an ampersand in characters that starts no reference; null if there is one, but away from the error
    private static List<Fix> ampersand(final String text, final int start, final int end, final int error) {
        for (var index = text.indexOf('&', start); index >= 0 && index < end; index = text.indexOf('&', index + 1)) {
            if (Names.referenceLength(text, index) < 0) {
                return near(text, index, error)
                        ? List.of(Fix.replace(Texts.get("fix.escapeAmp"), index, 1, "&amp;"))
                        : null;
            }
        }
        return List.of();
    }

    // a start tag: a `<` without a name is a character of the text; an ampersand in an attribute value
    private static List<Fix> tag(final String text, final Markup.Item item, final int error, final Deque<Open> open) {
        final var nameEnd = Names.end(text, item.start() + 1);
        if (nameEnd == item.start() + 1) {
            return near(text, item.start(), error)
                    ? List.of(Fix.replace(Texts.get("fix.escapeLt"), item.start(), 1, "&lt;"))
                    : null;
        }
        final var fixes = ampersand(text, nameEnd, item.end(), error);
        if (fixes == null || !fixes.isEmpty()) {
            return fixes;
        }
        if (item.kind() == Markup.Kind.START) {
            open.push(new Open(text.substring(item.start() + 1, nameEnd), indentation(text, item.start())));
        }
        return List.of();
    }

    // an end tag that does not close the element that is open
    private static List<Fix> endTag(final String text, final Markup.Item item, final int error,
            final Deque<Open> open) {
        final var nameStart = item.start() + 2;
        final var name = text.substring(nameStart, Names.end(text, nameStart));
        if (!open.isEmpty() && open.peek().name().equals(name)) {
            open.pop();
            return List.of();
        }
        if (!near(text, item.start(), error)) {
            return null;
        }
        final var tag = "</" + name + ">";
        if (open.isEmpty()) {
            return List.of(Fix.delete(Texts.format("fix.removeEndTag", tag), item.start(), item.end() - item.start()));
        }
        final var fixes = new ArrayList<Fix>();
        final var expected = open.peek().name();
        fixes.add(Fix.replace(Texts.format("fix.renameEndTag", "</" + expected + ">"), nameStart, name.length(),
                expected));
        if (open.stream().anyMatch(element -> element.name().equals(name))) {
            // the elements opened after the one this tag closes end before it
            final var tags = new StringBuilder();
            for (final var element : open) {
                if (element.name().equals(name)) {
                    break;
                }
                tags.append("</").append(element.name()).append('>');
            }
            fixes.add(Fix.insert(Texts.format("fix.insertEndTags", tags), item.start(), tags.toString()));
        } else {
            fixes.add(Fix.delete(Texts.format("fix.removeEndTag", tag), item.start(), item.end() - item.start()));
        }
        return List.copyOf(fixes);
    }

    // the end tags of the elements still open, each on a line of its own with the indentation of its start tag
    private static Fix closeAll(final String text, final Deque<Open> open) {
        final var lines = open.stream().map(element -> element.indentation() + "</" + element.name() + ">").toList();
        final var tags = open.stream().map(element -> "</" + element.name() + ">").toList();
        final var endsLine = text.endsWith("\n");
        final var added = (endsLine ? "" : "\n") + String.join("\n", lines) + (endsLine ? "\n" : "");
        return Fix.insert(Texts.format("fix.closeElements", String.join("", tags)), text.length(), added);
    }

    // whether a mistake is where the parser stopped: there, or before it in the same line or the line above
    private static boolean near(final String text, final int mistake, final int error) {
        if (mistake > error) {
            return false;
        }
        final var breaks = text.substring(mistake, Math.min(error, text.length())).chars().filter(c -> c == '\n')
                .count();
        return breaks <= 1;
    }

    /// Returns the spaces and tabs at the start of the line that holds an index.
    private static String indentation(final String text, final int index) {
        final var start = text.lastIndexOf('\n', index - 1) + 1;
        var end = start;
        while (end < index && (text.charAt(end) == ' ' || text.charAt(end) == '\t')) {
            end++;
        }
        return text.substring(start, end);
    }

    /// An element whose end tag has not come yet.
    ///
    /// @param name its name
    /// @param indentation the indentation of the line of its start tag
    private record Open(String name, String indentation) {
    }
}
