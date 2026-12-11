package name.ulbricht.albedo.spi;

import java.nio.charset.CharsetEncoder;

/// Writes characters that a charset cannot hold in a way of the format, such as an escape or a character
/// reference, so a file can be saved in that charset without losing them.
public interface CharacterEscaper {

    /// Returns the label of the button that escapes the characters before saving.
    ///
    /// @return the label, localized for the default locale
    String actionName();

    /// Escapes the characters a charset cannot hold.
    ///
    /// @param text the text; lines are separated by `\n`
    /// @param encoder an encoder of the charset, to ask which characters it can hold
    /// @return the text in which these characters are escaped
    String escape(String text, CharsetEncoder encoder);
}
