package name.ulbricht.albedo.lang.properties;

import java.nio.charset.CharsetEncoder;
import java.util.HexFormat;
import java.util.function.IntPredicate;

import name.ulbricht.albedo.spi.CharacterEscaper;

/// Writes characters as Unicode escapes (a backslash, `u` and four hexadecimal digits) and back. A character
/// outside of the Basic Multilingual Plane becomes two escapes, one for each half of its surrogate pair, as
/// `Properties.load` reads them.
///
/// Comments are escaped too, although `Properties.load` reads no escapes there: the characters are kept, and the
/// command back to characters restores them, except for a backslash right before such a character, which is lost.
final class UnicodeEscapes implements CharacterEscaper {

    private static final HexFormat HEX = HexFormat.of().withUpperCase();

    @Override
    public String actionName() {
        return Texts.get("escaper.action");
    }

    @Override
    public String escape(final String text, final CharsetEncoder encoder) {
        return escape(text, codePoint -> !encoder.canEncode(Character.toString(codePoint)));
    }

    /// Escapes every character that is not ASCII.
    ///
    /// @param text the text
    /// @return the text with a Unicode escape in place of every character above U+007F
    static String toEscapes(final String text) {
        return escape(text, codePoint -> codePoint > 0x7F);
    }

    /// Replaces the escapes of characters that are not ASCII by the characters; escapes of ASCII characters stay,
    /// because they may be needed, such as the one of `=` (U+003D) in a key.
    ///
    /// @param text the text
    /// @return the text with characters in place of their Unicode escapes
    static String fromEscapes(final String text) {
        final var result = new StringBuilder(text.length());
        var index = 0;
        while (index < text.length()) {
            final var c = text.charAt(index);
            if (c != '\\') {
                result.append(c);
                index++;
                continue;
            }
            final var length = Syntax.escapeLength(text, index);
            final var decoded = length == 6 ? decode(text, index) : -1;
            if (decoded > 0x7F && !Character.isSurrogate((char) decoded)) {
                result.append((char) decoded);
            } else if (Character.isHighSurrogate((char) decoded) && index + 12 <= text.length()
                    && text.charAt(index + 6) == '\\' && Syntax.escapeLength(text, index + 6) == 6
                    && Character.isLowSurrogate((char) decode(text, index + 6))) {
                result.append((char) decoded).append((char) decode(text, index + 6));
                index += 6;
            } else {
                result.append(text, index, index + length);
            }
            index += length;
        }
        return result.toString();
    }

    private static int decode(final String text, final int index) {
        return Integer.parseInt(text, index + 2, index + 6, 16);
    }

    /// Escapes the characters a predicate selects. A backslash that escapes such a character is dropped:
    /// `Properties.load` reads `\é` as `é`, but `\\u00E9` as a backslash followed by `u00E9`.
    private static String escape(final String text, final IntPredicate escaped) {
        final var result = new StringBuilder(text.length());
        var backslashes = 0;
        var index = 0;
        while (index < text.length()) {
            final var codePoint = text.codePointAt(index);
            if (escaped.test(codePoint)) {
                if (backslashes % 2 == 1) {
                    result.setLength(result.length() - 1);
                }
                for (final var unit : Character.toChars(codePoint)) {
                    result.append("\\u").append(HEX.toHexDigits(unit));
                }
            } else {
                result.appendCodePoint(codePoint);
            }
            backslashes = codePoint == '\\' ? backslashes + 1 : 0;
            index += Character.charCount(codePoint);
        }
        return result.toString();
    }
}
