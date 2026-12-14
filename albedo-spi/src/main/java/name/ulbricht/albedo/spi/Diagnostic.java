package name.ulbricht.albedo.spi;

import java.util.List;
import java.util.Objects;

/// A problem that a [Validator] found in a text, with the corrections it offers, if any.
///
/// @param offset the index of the first character of the problem in the text; lines are separated by `\n`
/// @param length the number of characters, at least 0; 0 marks a position, such as a missing character
/// @param severity how serious the problem is
/// @param message the description, localized for the default locale
/// @param fixes the corrections, in the order of the menu; they refer to the text that was checked
public record Diagnostic(int offset, int length, Severity severity, String message, List<Fix> fixes) {

    /// Checks the values.
    ///
    /// @param offset the index of the first character of the problem in the text
    /// @param length the number of characters, at least 0
    /// @param severity how serious the problem is
    /// @param message the description
    /// @param fixes the corrections
    /// @throws IllegalArgumentException if the offset or the length is negative
    public Diagnostic {
        if (offset < 0 || length < 0) {
            throw new IllegalArgumentException("Invalid diagnostic at " + offset + " with length " + length);
        }
        Objects.requireNonNull(severity, "severity");
        Objects.requireNonNull(message, "message");
        fixes = List.copyOf(fixes);
    }

    /// Creates a problem without corrections.
    ///
    /// @param offset the index of the first character of the problem in the text
    /// @param length the number of characters, at least 0
    /// @param severity how serious the problem is
    /// @param message the description
    /// @throws IllegalArgumentException if the offset or the length is negative
    public Diagnostic(final int offset, final int length, final Severity severity, final String message) {
        this(offset, length, severity, message, List.of());
    }

    /// Returns this problem with corrections in place of its own.
    ///
    /// @param newFixes the corrections, in the order of the menu
    /// @return the problem with these corrections
    public Diagnostic withFixes(final Fix... newFixes) {
        return new Diagnostic(this.offset, this.length, this.severity, this.message, List.of(newFixes));
    }
}
