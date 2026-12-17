package name.ulbricht.albedo.dialog;

import java.util.ArrayList;
import java.util.List;

import javafx.beans.Observable;
import javafx.beans.property.BooleanProperty;
import javafx.beans.property.ObjectProperty;
import javafx.beans.property.SimpleBooleanProperty;
import javafx.beans.property.SimpleObjectProperty;

import name.ulbricht.albedo.spi.FormatOption;
import name.ulbricht.albedo.spi.FormatSettings;

/// The values of the options of the formatter of one language: one value per option.
final class FormatOptionsViewModel {

    private final List<Field> fields = new ArrayList<>();

    /// Creates the view model.
    ///
    /// @param options the options of the formatter
    /// @param current the values to start with
    FormatOptionsViewModel(final List<FormatOption<?>> options, final FormatSettings current) {
        for (final var option : options) {
            this.fields.add(switch (option.defaultValue()) {
                case Boolean _ -> {
                    @SuppressWarnings("unchecked")
                    final var flag = (FormatOption<Boolean>) option;
                    yield new Flag(flag, new SimpleBooleanProperty(current.get(flag)));
                }
                case Integer _ -> {
                    @SuppressWarnings("unchecked")
                    final var number = (FormatOption<Integer>) option;
                    yield new Numeric(number, new SimpleObjectProperty<>(current.get(number)));
                }
                default -> throw new IllegalArgumentException("Unknown option: " + option);
            });
        }
    }

    /// Returns the values of the options, in the order of the options.
    ///
    /// @return the fields
    List<Field> fields() {
        return this.fields;
    }

    /// Returns the values, to observe them.
    ///
    /// @return one observable per option
    List<Observable> observables() {
        return this.fields.stream().<Observable>map(field -> switch (field) {
            case Flag(_, final var value) -> value;
            case Numeric(_, final var value) -> value;
        }).toList();
    }

    /// Returns settings with the values of the fields; an option whose value is the one of the settings, or whose field
    /// was emptied, stays as it is, so settings without changes stay equal.
    ///
    /// @param settings the settings to change
    /// @return the settings with the values of the options replaced
    FormatSettings apply(final FormatSettings settings) {
        var result = settings;
        for (final var field : this.fields) {
            result = switch (field) {
                case Flag(final var option, final var value) -> with(result, option, value.get());
                case Numeric(final var option, final var value) -> with(result, option, value.get());
            };
        }
        return result;
    }

    private static <T> FormatSettings with(final FormatSettings settings, final FormatOption<T> option,
            final T value) {
        return value == null || settings.get(option).equals(value) ? settings : settings.with(option, value);
    }

    /// The value of one option.
    sealed interface Field permits Flag, Numeric {
    }

    /// An option that is on or off.
    ///
    /// @param option the option
    /// @param value whether it is on
    record Flag(FormatOption<Boolean> option, BooleanProperty value) implements Field {
    }

    /// An option that is a number.
    ///
    /// @param option the option, with its range
    /// @param value the number, `null` after the field was emptied
    record Numeric(FormatOption<Integer> option, ObjectProperty<Integer> value) implements Field {
    }
}
