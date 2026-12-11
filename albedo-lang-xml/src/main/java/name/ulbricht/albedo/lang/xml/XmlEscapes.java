package name.ulbricht.albedo.lang.xml;

import java.nio.charset.CharsetEncoder;
import java.util.HexFormat;

import name.ulbricht.albedo.spi.CharacterEscaper;

/// Writes characters as character references, such as `&#x20AC;` for the euro sign, where XML reads references: in
/// text and in attribute values. Comments, CDATA sections, instructions, names and the document type keep their
/// characters.
final class XmlEscapes implements CharacterEscaper {

    private static final HexFormat HEX = HexFormat.of().withUpperCase();

    @Override
    public String actionName() {
        return Texts.get("escaper.action");
    }

    @Override
    public String escape(final String text, final CharsetEncoder encoder) {
        final var result = new StringBuilder(text.length());
        for (final var item : Markup.items(text)) {
            switch (item.kind()) {
                case TEXT -> append(result, item.text(text), encoder, false);
                case START, EMPTY -> append(result, item.text(text), encoder, true);
                default -> result.append(text, item.start(), item.end());
            }
        }
        return result.toString();
    }

    // escapes a text, or in a tag only the characters inside quotes
    private static void append(final StringBuilder result, final String part, final CharsetEncoder encoder,
            final boolean tag) {
        var quote = 0;
        for (var i = 0; i < part.length(); ) {
            final var codePoint = part.codePointAt(i);
            if (tag && quote == 0 && (codePoint == '"' || codePoint == '\'')) {
                quote = codePoint;
            } else if (tag && codePoint == quote) {
                quote = 0;
            }
            if ((!tag || quote != 0) && !encoder.canEncode(Character.toString(codePoint))) {
                result.append("&#x").append(HEX.toHexDigits(codePoint).replaceFirst("^0+(?=.)", "")).append(';');
            } else {
                result.appendCodePoint(codePoint);
            }
            i += Character.charCount(codePoint);
        }
    }
}
