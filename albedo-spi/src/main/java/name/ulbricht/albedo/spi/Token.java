package name.ulbricht.albedo.spi;

import java.util.Objects;

/// A piece of one line that is highlighted.
///
/// @param start the index of the first character in the line
/// @param length the number of characters, at least 1
/// @param type what the piece is
public record Token(int start, int length, TokenType type) {

    /// Checks the values.
    ///
    /// @param start the index of the first character in the line
    /// @param length the number of characters, at least 1
    /// @param type what the piece is
    /// @throws IllegalArgumentException if the start is negative or the length is less than 1
    public Token {
        if (start < 0 || length < 1) {
            throw new IllegalArgumentException("Invalid token at " + start + " with length " + length);
        }
        Objects.requireNonNull(type, "type");
    }

    /// Returns the index after the last character.
    ///
    /// @return the end, exclusive
    public int end() {
        return this.start + this.length;
    }
}
