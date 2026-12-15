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

    /// Returns the encoding of a file that is converted to another charset. In UTF-16 and UTF-32 it gets a byte order
    /// mark, without which nothing would tell the charset when the file is read again; `UTF-32` without a byte order,
    /// which writes none, becomes `UTF-32BE`. In any other charset the file keeps its mark if the charset has one.
    ///
    /// @param charset the new charset
    /// @param marked whether the file has a byte order mark now
    /// @return the encoding
    public static Encoding converted(final Charset charset, final boolean marked) {
        final var name = charset.name();
        if (name.equals("UTF-32")) {
            return new Encoding(Charset.forName("UTF-32BE"), true);
        }
        final var wide = name.startsWith("UTF-16") || name.startsWith("UTF-32");
        return new Encoding(charset, Bom.supports(charset) && (wide || marked));
    }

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
