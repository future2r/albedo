package name.ulbricht.albedo.core.text;

import java.util.Optional;

/// The separators between the lines of a text file.
///
/// In the editor every line ends with `\n`; a document keeps the separator of its file and writes it when
/// it is saved.
public enum LineSeparator {

    /// Line feed, the separator of Linux and macOS.
    LF("\n"),

    /// Carriage return and line feed, the separator of Windows.
    CRLF("\r\n"),

    /// Carriage return alone, the separator of classic Mac OS.
    CR("\r");

    private final String separator;

    LineSeparator(final String separator) {
        this.separator = separator;
    }

    /// Returns the characters of the separator.
    ///
    /// @return the characters
    public String separator() {
        return this.separator;
    }

    /// Returns the separator of the operating system.
    ///
    /// @return the separator of [System#lineSeparator()], [#LF] if it is unknown
    public static LineSeparator system() {
        return of(System.lineSeparator()).orElse(LF);
    }

    /// Finds the first line separator in a text.
    ///
    /// @param text the text
    /// @return the first separator, or empty if the text has a single line
    public static Optional<LineSeparator> detect(final CharSequence text) {
        for (var i = 0; i < text.length(); i++) {
            switch (text.charAt(i)) {
                case '\n' -> {
                    return Optional.of(LF);
                }
                case '\r' -> {
                    return Optional.of(i + 1 < text.length() && text.charAt(i + 1) == '\n' ? CRLF : CR);
                }
                default -> {
                    // not a separator
                }
            }
        }
        return Optional.empty();
    }

    /// Replaces every line separator in a text by `\n`.
    ///
    /// @param text the text
    /// @return the text with `\n` as the only separator
    public static String normalize(final String text) {
        return text.indexOf('\r') < 0 ? text : text.replace("\r\n", "\n").replace('\r', '\n');
    }

    /// Replaces every `\n` in a text by this separator.
    ///
    /// @param text the text with `\n` as separator
    /// @return the text with this separator
    public String apply(final String text) {
        return this == LF ? text : text.replace("\n", this.separator);
    }

    private static Optional<LineSeparator> of(final String separator) {
        for (final var value : values()) {
            if (value.separator.equals(separator)) {
                return Optional.of(value);
            }
        }
        return Optional.empty();
    }
}
