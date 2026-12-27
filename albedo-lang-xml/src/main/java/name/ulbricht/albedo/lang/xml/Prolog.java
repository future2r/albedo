package name.ulbricht.albedo.lang.xml;

import java.nio.charset.Charset;
import java.nio.charset.IllegalCharsetNameException;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.regex.Pattern;

/// Reads the charset that an XML declaration names, such as `<?xml version="1.0" encoding="ISO-8859-1"?>`.
final class Prolog {

    private static final Pattern ENCODING = Pattern.compile(
            "<\\?xml\\s[^>]*?encoding\\s*=\\s*([\"'])([A-Za-z][A-Za-z0-9._-]*)\\1");

    private static final Pattern DECLARATION = Pattern.compile("\\A<\\?xml\\s[^>]*?\\?>");

    private static final Pattern NAMED = Pattern.compile("encoding\\s*=\\s*([\"'])([^\"']*)\\1");

    private static final Pattern VERSION = Pattern.compile("version\\s*=\\s*([\"'])[^\"']*\\1");

    private Prolog() {
    }

    /// Names a charset in the XML declaration of a text: it replaces the charset the declaration names, adds it to a
    /// declaration without one, or adds a declaration to a text without one. A text in UTF-8, the charset XML
    /// assumes, needs no name; a Unicode charset needs no declaration.
    ///
    /// @param text the text
    /// @param charset the charset it will be saved in
    /// @return the text with the charset named
    static String declare(final String text, final Charset charset) {
        final var declaration = DECLARATION.matcher(text);
        if (!declaration.find()) {
            return charset.name().startsWith("UTF-") ? text
                    : "<?xml version=\"1.0\" encoding=\"" + charset.name() + "\"?>\n" + text;
        }
        final var named = NAMED.matcher(declaration.group());
        if (named.find()) {
            return names(named.group(2), charset) ? text
                    : text.substring(0, named.start(2)) + charset.name() + text.substring(named.end(2));
        }
        if (charset.equals(StandardCharsets.UTF_8)) {
            return text;
        }
        final var version = VERSION.matcher(declaration.group());
        final var at = version.find() ? version.end() : "<?xml".length();
        return text.substring(0, at) + " encoding=\"" + charset.name() + "\"" + text.substring(at);
    }

    private static boolean names(final String name, final Charset charset) {
        return known(name).filter(charset::equals).isPresent();
    }

    private static Optional<Charset> known(final String name) {
        try {
            return Charset.isSupported(name) ? Optional.of(Charset.forName(name)) : Optional.empty();
        } catch (IllegalCharsetNameException _) {
            return Optional.empty();
        }
    }

    /// Finds the charset of a file without a byte order mark. A file that starts with `<?` in UTF-16 is UTF-16 in
    /// the order of its first bytes; otherwise the declaration is read as ASCII, as XML asks.
    ///
    /// @param head the first bytes of the file
    /// @return the charset the declaration names, if it is known to Java and writes the declaration as ASCII does;
    /// for UTF-16 without a declaration of a charset UTF-16 in the order of its bytes
    static Optional<Charset> charset(final byte[] head) {
        final var order = utf16(head);
        if (order.isPresent()) {
            // the bytes already tell the charset and its order; a declared "UTF-16" would ask for a byte order mark
            return order;
        }
        final var text = new String(head, StandardCharsets.ISO_8859_1);
        if (!text.startsWith("<?xml")) {
            return Optional.empty();
        }
        final var end = text.indexOf("?>");
        final var matcher = ENCODING.matcher(end < 0 ? text : text.substring(0, end + 2));
        return matcher.find() ? known(matcher.group(2)).filter(Prolog::writesAscii) : Optional.empty();
    }

    // the charset of a text in UTF-16 that starts with "<?"
    private static Optional<Charset> utf16(final byte[] head) {
        for (final var charset : List.of(StandardCharsets.UTF_16LE, StandardCharsets.UTF_16BE)) {
            final var start = "<?".getBytes(charset);
            if (head.length >= start.length && Arrays.equals(head, 0, start.length, start, 0, start.length)) {
                return Optional.of(charset);
            }
        }
        return Optional.empty();
    }

    // the declaration was read as ASCII: a charset that writes it otherwise, such as UTF-16 or UTF-32, is wrong
    private static boolean writesAscii(final Charset charset) {
        final var start = "<?xml";
        return charset.canEncode()
                && Arrays.equals(start.getBytes(charset), start.getBytes(StandardCharsets.US_ASCII));
    }
}
