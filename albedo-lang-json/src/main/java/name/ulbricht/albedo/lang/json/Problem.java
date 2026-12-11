package name.ulbricht.albedo.lang.json;

import name.ulbricht.albedo.spi.Diagnostic;
import name.ulbricht.albedo.spi.Severity;

/// A problem in a JSON text, with the key of its message.
///
/// @param offset the index of its first character
/// @param length the number of characters, 0 for a position
/// @param severity how serious it is
/// @param key the key of the message in this module's texts
/// @param argument the value of the message's placeholder, empty if it has none
record Problem(int offset, int length, Severity severity, String key, String argument) {

    /// Creates an error.
    ///
    /// @param offset the index of its first character
    /// @param length the number of characters
    /// @param key the key of the message
    /// @param argument the value of the message's placeholder
    /// @return the error
    static Problem error(final int offset, final int length, final String key, final String argument) {
        return new Problem(offset, length, Severity.ERROR, key, argument);
    }

    /// Creates an error whose message has no placeholder.
    ///
    /// @param offset the index of its first character
    /// @param length the number of characters
    /// @param key the key of the message
    /// @return the error
    static Problem error(final int offset, final int length, final String key) {
        return error(offset, length, key, "");
    }

    /// Creates a warning.
    ///
    /// @param offset the index of its first character
    /// @param length the number of characters
    /// @param key the key of the message
    /// @param argument the value of the message's placeholder
    /// @return the warning
    static Problem warning(final int offset, final int length, final String key, final String argument) {
        return new Problem(offset, length, Severity.WARNING, key, argument);
    }

    /// Returns the message for the default locale.
    ///
    /// @return the message
    String message() {
        return Texts.format(this.key, this.argument);
    }

    /// Returns the problem as the IDE shows it.
    ///
    /// @return the diagnostic
    Diagnostic diagnostic() {
        return new Diagnostic(this.offset, this.length, this.severity, message());
    }
}
