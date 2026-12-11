package name.ulbricht.albedo.spi;

import java.io.Serial;

/// Tells that a text cannot be formatted, usually because it is not valid.
public final class FormatException extends Exception {

    @Serial
    private static final long serialVersionUID = 1L;

    /// The index of the character where formatting failed, or -1.
    private final int offset;

    /// Creates the exception.
    ///
    /// @param message the description, localized for the default locale
    /// @param offset the index of the character in the text where formatting failed, or -1 if it is unknown
    public FormatException(final String message, final int offset) {
        super(message);
        this.offset = offset;
    }

    /// Returns where formatting failed.
    ///
    /// @return the index of the character in the text, or -1 if it is unknown
    public int offset() {
        return this.offset;
    }
}
