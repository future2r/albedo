package name.ulbricht.albedo.spi;

import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

/// The values the user chose for the [FormatOption]s of a formatter, an option without a valid value has its default
/// value; and the indentation that the project of the file or the user prescribes for the document.
///
/// A prescribed indentation, such as from an EditorConfig file, comes before an option of the formatter for the
/// width of the indentation; [#indentUnit(FormatOption)] decides between them.
///
/// @param values the values by the identifiers of their options
/// @param indent the text of one level of indentation, such as a tab or four spaces; empty if nothing is prescribed
public record FormatSettings(Map<String, Object> values, Optional<String> indent) {

    /// Copies the values.
    ///
    /// @param values the values by the identifiers of their options
    /// @param indent the text of one level of indentation; spaces or tabs only, not empty
    public FormatSettings {
        values = Map.copyOf(values);
        Objects.requireNonNull(indent, "indent");
        if (indent.filter(unit -> unit.isEmpty() || !unit.isBlank() || unit.contains("\n")).isPresent()) {
            throw new IllegalArgumentException("An indentation unit consists of spaces or tabs");
        }
    }

    /// Creates settings without a prescribed indentation.
    ///
    /// @param values the values by the identifiers of their options
    public FormatSettings(final Map<String, Object> values) {
        this(values, Optional.empty());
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
        return new FormatSettings(changed, this.indent);
    }

    /// Returns settings with a prescribed indentation.
    ///
    /// @param unit the text of one level of indentation, or empty for none
    /// @return the new settings
    public FormatSettings withIndent(final Optional<String> unit) {
        return new FormatSettings(this.values, unit);
    }

    /// Returns the text of one level of indentation: the prescribed one, otherwise as many spaces as an option of the
    /// formatter says.
    ///
    /// @param spaces the option for the number of spaces of one level
    /// @return the text of one level
    public String indentUnit(final FormatOption<Integer> spaces) {
        return this.indent.orElseGet(() -> " ".repeat(get(spaces)));
    }
}
