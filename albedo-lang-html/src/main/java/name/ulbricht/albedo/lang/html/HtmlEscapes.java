package name.ulbricht.albedo.lang.html;

import java.nio.charset.CharsetEncoder;
import java.util.HexFormat;

import name.ulbricht.albedo.spi.CharacterEscaper;

/// Writes characters as character references, such as `&#x20AC;` for the euro sign, where HTML reads references: in
/// text, in titles and text areas, and in attribute values. Scripts, styles, comments, names and the document type
/// keep their characters, since a reference would mean something else there.
final class HtmlEscapes implements CharacterEscaper {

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
                case TEXT, RCDATA -> append(result, text, item.start(), item.end(), encoder);
                case START -> {
                    var position = item.start();
                    for (final var attribute : item.attributes()) {
                        if (attribute.valueStart() >= 0) {
                            result.append(text, position, attribute.valueStart());
                            append(result, text, attribute.valueStart(), attribute.valueEnd(), encoder);
                            position = attribute.valueEnd();
                        }
                    }
                    result.append(text, position, item.end());
                }
                default -> result.append(text, item.start(), item.end());
            }
        }
        return result.toString();
    }

    // the characters between two indices, those the charset cannot hold as references
    private static void append(final StringBuilder result, final String text, final int start, final int end,
            final CharsetEncoder encoder) {
        for (var i = start; i < end; ) {
            final var codePoint = text.codePointAt(i);
            if (encoder.canEncode(Character.toString(codePoint))) {
                result.appendCodePoint(codePoint);
            } else {
                result.append("&#x").append(HEX.toHexDigits(codePoint).replaceFirst("^0+(?=.)", "")).append(';');
            }
            i += Character.charCount(codePoint);
        }
    }
}
