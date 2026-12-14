package name.ulbricht.albedo.lang.html;

import java.nio.charset.Charset;
import java.nio.charset.IllegalCharsetNameException;
import java.nio.charset.StandardCharsets;
import java.util.Optional;
import java.util.regex.Pattern;

/// Reads and writes the charset that an HTML file declares in a `meta` element: `<meta charset="...">` or, in older
/// files, `<meta http-equiv="Content-Type" content="text/html; charset=...">`. Like a browser, it reads only the
/// first [#LIMIT] bytes, as ASCII.
final class Prescan {

    /// How many bytes at the start of a file are searched for the declaration.
    static final int LIMIT = 1024;

    private static final Pattern CONTENT = Pattern.compile("(?i)charset\\s*=\\s*[\"']?([^\\s;\"']+)");

    private Prescan() {
    }

    /// The name of a charset in a text.
    ///
    /// @param name the name
    /// @param start the index of its first character
    /// @param end the index after its last character
    private record Label(String name, int start, int end) {
    }

    /// Finds the charset that the start of a file declares.
    ///
    /// @param head the first bytes of the file
    /// @return the declared charset, if it is known to Java; UTF-8 for a declaration of UTF-16, which a file without
    ///     a byte order mark cannot be in
    static Optional<Charset> charset(final byte[] head) {
        final var text = new String(head, 0, Math.min(head.length, LIMIT), StandardCharsets.ISO_8859_1);
        for (final var item : Markup.items(text)) {
            if (isMeta(item) && item.ended()) {
                final var charset = label(text, item).flatMap(label -> resolve(label.name()));
                if (charset.isPresent()) {
                    return charset;
                }
            }
        }
        return Optional.empty();
    }

    /// Names a charset in the declaration of a text: it replaces the charset that every `meta` element before the body
    /// names, and adds `<meta charset="...">` at the start of the head unless one of them ends within the first
    /// [#LIMIT] bytes, where alone it is read. A text in UTF-8 needs no declaration, a Unicode charset with a byte
    /// order mark none at all.
    ///
    /// @param text the text
    /// @param charset the charset it will be saved in
    /// @return the text with the charset named
    static String declare(final String text, final Charset charset) {
        final var name = charset.name();
        if (name.startsWith("UTF-16") || name.startsWith("UTF-32")) {
            return text;
        }
        final var result = new StringBuilder(text);
        // how much the text before the end of the first meta element grows
        var shift = 0;
        var firstEnd = -1;
        for (final var item : Markup.items(text)) {
            if (item.kind() == Markup.Kind.START && Elements.key(item.name()).equals("body")) {
                break;
            }
            final var label = isMeta(item) ? label(text, item) : Optional.<Label>empty();
            if (label.isPresent()) {
                if (resolve(label.get().name()).filter(charset::equals).isEmpty()) {
                    final var at = label.get().start() + result.length() - text.length();
                    result.replace(at, at + label.get().end() - label.get().start(), name);
                }
                if (firstEnd < 0) {
                    shift = result.length() - text.length();
                    firstEnd = item.end();
                }
            }
        }
        if (firstEnd >= 0 && readable(result, firstEnd + shift, charset)
                || charset.equals(StandardCharsets.UTF_8)) {
            return result.toString();
        }
        return insert(result.toString(), "<meta charset=\"" + name + "\">");
    }

    // whether the characters up to an index take at most LIMIT bytes in a charset that has at least one per character
    private static boolean readable(final CharSequence text, final int end, final Charset charset) {
        return end <= LIMIT && text.subSequence(0, end).toString().getBytes(charset).length <= LIMIT;
    }

    // adds a meta element after the start tag of the head, else after the document type, else at the start
    private static String insert(final String text, final String meta) {
        final var items = Markup.items(text);
        for (final var item : items) {
            if (item.kind() == Markup.Kind.START && Elements.key(item.name()).equals("head") && item.ended()) {
                return text.substring(0, item.end()) + afterHead(text, item) + meta + text.substring(item.end());
            }
        }
        for (final var item : items) {
            if (item.kind() == Markup.Kind.DOCTYPE && item.ended()) {
                return text.substring(0, item.end()) + "\n" + meta + text.substring(item.end());
            }
        }
        return meta + "\n" + text;
    }

    // what goes between the start tag of the head and a new meta element: a new line with the indentation of the next
    // line, if the start tag ends its line
    private static String afterHead(final String text, final Markup.Item head) {
        if (!text.startsWith("\n", head.end())) {
            return "";
        }
        final var lineStart = text.lastIndexOf('\n', head.start() - 1) + 1;
        final var own = indentation(text, lineStart);
        final var next = indentation(text, head.end() + 1);
        final var closing = text.startsWith("</", head.end() + 1 + next.length());
        return "\n" + (closing || next.length() <= own.length() ? own + "  " : next);
    }

    private static String indentation(final String text, final int lineStart) {
        var end = lineStart;
        while (end < text.length() && (text.charAt(end) == ' ' || text.charAt(end) == '\t')) {
            end++;
        }
        return text.substring(lineStart, end);
    }

    private static boolean isMeta(final Markup.Item item) {
        return item.kind() == Markup.Kind.START && Elements.key(item.name()).equals("meta");
    }

    // the charset a meta element names
    private static Optional<Label> label(final String text, final Markup.Item meta) {
        var contentType = false;
        Markup.Attribute content = null;
        for (final var attribute : meta.attributes()) {
            final var name = Elements.key(attribute.name());
            if (name.equals("charset") && attribute.valueStart() >= 0) {
                final var value = attribute.value(text);
                final var leading = value.length() - value.stripLeading().length();
                final var label = value.strip();
                return label.isEmpty() ? Optional.empty() : Optional.of(new Label(label,
                        attribute.valueStart() + leading, attribute.valueStart() + leading + label.length()));
            }
            if (name.equals("http-equiv") && attribute.value(text).strip().equalsIgnoreCase("content-type")) {
                contentType = true;
            } else if (name.equals("content") && attribute.valueStart() >= 0) {
                content = attribute;
            }
        }
        if (!contentType || content == null) {
            return Optional.empty();
        }
        final var matcher = CONTENT.matcher(content.value(text));
        return matcher.find() ? Optional.of(new Label(matcher.group(1), content.valueStart() + matcher.start(1),
                content.valueStart() + matcher.end(1))) : Optional.empty();
    }

    private static Optional<Charset> resolve(final String label) {
        if (label.regionMatches(true, 0, "utf-16", 0, 6)) {
            return Optional.of(StandardCharsets.UTF_8);
        }
        try {
            return Charset.isSupported(label) ? Optional.of(Charset.forName(label)) : Optional.empty();
        } catch (IllegalCharsetNameException _) {
            return Optional.empty();
        }
    }
}
