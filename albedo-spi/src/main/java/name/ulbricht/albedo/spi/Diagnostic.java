package name.ulbricht.albedo.spi;

import java.util.Objects;

/// A problem that a [Validator] found in a text.
///
/// @param offset the index of the first character of the problem in the text; lines are separated by `\n`
/// @param length the number of characters, at least 0; 0 marks a position, such as a missing character
/// @param severity how serious the problem is
/// @param message the description, localized for the default locale
public record Diagnostic(int offset, int length, Severity severity, String message) {

    /// Checks the values.
    ///
    /// @param offset the index of the first character of the problem in the text
    /// @param length the number of characters, at least 0
    /// @param severity how serious the problem is
    /// @param message the description
    /// @throws IllegalArgumentException if the offset or the length is negative
    public Diagnostic {
        if (offset < 0 || length < 0) {
            throw new IllegalArgumentException("Invalid diagnostic at " + offset + " with length " + length);
        }
        Objects.requireNonNull(severity, "severity");
        Objects.requireNonNull(message, "message");
    }
}
