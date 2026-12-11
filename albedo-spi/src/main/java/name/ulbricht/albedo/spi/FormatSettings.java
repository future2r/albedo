package name.ulbricht.albedo.spi;

import java.util.HashMap;
import java.util.Map;

/// The values the user chose for the [FormatOption]s of a formatter; an option without a valid value has its
/// default value.
///
/// @param values the values by the identifiers of their options
public record FormatSettings(Map<String, Object> values) {

    /// Copies the values.
    ///
    /// @param values the values by the identifiers of their options
    public FormatSettings {
        values = Map.copyOf(values);
    }

    /// Returns the settings in which every option has its default value.
    ///
    /// @return the settings
    public static FormatSettings defaults() {
        return new FormatSettings(Map.of());
    }

    /// Returns the value of an option.
    ///
    /// @param <T> the type of the value
    /// @param option the option
    /// @return the value the user chose, or the default value of the option
    public <T> T get(final FormatOption<T> option) {
        final var value = this.values.get(option.id());
        if (option.accepts(value)) {
            @SuppressWarnings("unchecked")
            final var typed = (T) value;
            return typed;
        }
        return option.defaultValue();
    }

    /// Returns settings with one value changed.
    ///
    /// @param <T> the type of the value
    /// @param option the option
    /// @param value the value
    /// @return the new settings
    public <T> FormatSettings with(final FormatOption<T> option, final T value) {
        final var changed = new HashMap<>(this.values);
        changed.put(option.id(), value);
        return new FormatSettings(changed);
    }
}
