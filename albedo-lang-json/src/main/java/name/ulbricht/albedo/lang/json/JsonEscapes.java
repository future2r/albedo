package name.ulbricht.albedo.lang.json;

import java.nio.charset.CharsetEncoder;
import java.util.HexFormat;

import name.ulbricht.albedo.spi.CharacterEscaper;

/// Writes characters inside strings as Unicode escapes (a backslash, `u` and four hexadecimal digits); a character
/// outside of the Basic Multilingual Plane becomes two escapes, one for each half of its surrogate pair. JSON reads
/// escapes only inside strings, so characters outside of them, in comments, stay.
final class JsonEscapes implements CharacterEscaper {

    private static final HexFormat HEX = HexFormat.of().withUpperCase();

    @Override
    public String actionName() {
        return Texts.get("escaper.action");
    }

    @Override
    public String escape(final String text, final CharsetEncoder encoder) {
        final var result = new StringBuilder(text.length());
        var copied = 0;
        final var lexer = new Lexer(text, false);
        while (lexer.hasNext()) {
            final var lexeme = lexer.next();
            if (lexeme.kind() != Lexeme.Kind.STRING) {
                continue;
            }
            result.append(text, copied, lexeme.start());
            lexeme.text(text).codePoints().forEach(codePoint -> {
                if (encoder.canEncode(Character.toString(codePoint))) {
                    result.appendCodePoint(codePoint);
                } else {
                    for (final var unit : Character.toChars(codePoint)) {
                        result.append("\\u").append(HEX.toHexDigits(unit));
                    }
                }
            });
            copied = lexeme.end();
        }
        return result.append(text, copied, text.length()).toString();
    }
}
