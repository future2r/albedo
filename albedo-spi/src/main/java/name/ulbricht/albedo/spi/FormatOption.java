package name.ulbricht.albedo.spi;

import java.util.Objects;

/// A choice the user makes about formatting, such as the size of an indentation. Albedo shows it in a dialog
/// and stores the value; a value is either a [Boolean] (a check box) or an [Integer] (a number field).
///
/// @param <T> the type of the value: [Boolean] or [Integer]
/// @param id the identifier, stable for the settings: lower case letters, digits and hyphens
/// @param displayName the label, localized for the default locale
/// @param defaultValue the value as long as the user chose none
/// @param min the least value of an [Integer] option; ignored for a [Boolean] one
/// @param max the greatest value of an [Integer] option; ignored for a [Boolean] one
public record FormatOption<T>(String id, String displayName, T defaultValue, int min, int max) {

    /// Checks the values.
    ///
    /// @param id the identifier
    /// @param displayName the label
    /// @param defaultValue the value as long as the user chose none
    /// @param min the least value of an [Integer] option
    /// @param max the greatest value of an [Integer] option
    /// @throws IllegalArgumentException if the identifier is not valid, the value is neither a [Boolean] nor an
    ///     [Integer], or an [Integer] value lies outside of its range
    public FormatOption {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(displayName, "displayName");
        Objects.requireNonNull(defaultValue, "defaultValue");
        if (!id.matches("[a-z0-9-]+")) {
            throw new IllegalArgumentException("Invalid identifier: " + id);
        }
        switch (defaultValue) {
            case Boolean _ -> {
                // a check box has no range
            }
            case Integer value when min <= value && value <= max -> {
                // in range
            }
            default -> throw new IllegalArgumentException("Invalid default value: " + defaultValue);
        }
    }

    /// Creates an option that is on or off.
    ///
    /// @param id the identifier
    /// @param displayName the label
    /// @param defaultValue the value as long as the user chose none
    /// @return the option
    public static FormatOption<Boolean> flag(final String id, final String displayName, final boolean defaultValue) {
        return new FormatOption<>(id, displayName, defaultValue, 0, 0);
    }

    /// Creates an option that is a number in a range.
    ///
    /// @param id the identifier
    /// @param displayName the label
    /// @param defaultValue the value as long as the user chose none
    /// @param min the least value
    /// @param max the greatest value
    /// @return the option
    public static FormatOption<Integer> number(final String id, final String displayName, final int defaultValue,
            final int min, final int max) {
        return new FormatOption<>(id, displayName, defaultValue, min, max);
    }

    /// Checks a value the user chose or that was stored.
    ///
    /// @param value the value
    /// @return `true` if the value has the type of the default value and, for a number, lies in the range
    public boolean accepts(final Object value) {
        return switch (this.defaultValue) {
            case Boolean _ -> value instanceof Boolean;
            case Integer _ -> value instanceof final Integer number && this.min <= number && number <= this.max;
            default -> false;
        };
    }
}
