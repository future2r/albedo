package name.ulbricht.albedo.core.text;

import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.Objects;

/// How the characters of a text file are stored: a charset, and for the Unicode charsets whether the file
/// starts with a byte order mark.
///
/// @param charset the charset
/// @param bom `true` if the file starts with a byte order mark; only for the charsets of [Bom#supports(Charset)]
public record Encoding(Charset charset, boolean bom) {

    /// UTF-8 without a byte order mark, the encoding of new files.
    public static final Encoding UTF_8 = new Encoding(StandardCharsets.UTF_8, false);

    /// Checks the components.
    public Encoding {
        Objects.requireNonNull(charset, "charset");
        if (bom && !Bom.supports(charset)) {
            throw new IllegalArgumentException("No byte order mark for " + charset);
        }
    }

    /// Returns the same charset with or without a byte order mark.
    ///
    /// @param withBom whether the file starts with a byte order mark
    /// @return the encoding
    public Encoding withBom(final boolean withBom) {
        return new Encoding(this.charset, withBom);
    }
}
