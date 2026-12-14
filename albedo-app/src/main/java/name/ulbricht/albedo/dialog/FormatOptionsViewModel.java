package name.ulbricht.albedo.dialog;

import java.util.ArrayList;
import java.util.List;

import javafx.beans.property.BooleanProperty;
import javafx.beans.property.ObjectProperty;
import javafx.beans.property.SimpleBooleanProperty;
import javafx.beans.property.SimpleObjectProperty;

import name.ulbricht.albedo.spi.FormatOption;
import name.ulbricht.albedo.spi.FormatSettings;

/// The view model of the dialog that asks for the options of a formatter: one value per option.
final class FormatOptionsViewModel {

    private final List<Field> fields = new ArrayList<>();
    private final boolean indentPrescribed;

    /// Creates the view model.
    ///
    /// @param options the options of the formatter
    /// @param current the values to start with
    /// @param indentPrescribed `true` if the user or an EditorConfig file prescribes the indentation of the document,
    ///     which then comes before an option for it
    FormatOptionsViewModel(final List<FormatOption<?>> options, final FormatSettings current,
            final boolean indentPrescribed) {
        this.indentPrescribed = indentPrescribed;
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

    /// Tells whether the indentation of the document is prescribed, so an option for it does not count.
    ///
    /// @return `true` if it is prescribed
    boolean indentPrescribed() {
        return this.indentPrescribed;
    }

    /// Returns the values of the options, in the order of the options.
    ///
    /// @return the fields
    List<Field> fields() {
        return this.fields;
    }

    /// Returns settings with the values of the fields.
    ///
    /// @param settings the settings to change
    /// @return the settings with the values of the options replaced
    FormatSettings apply(final FormatSettings settings) {
        var result = settings;
        for (final var field : this.fields) {
            result = switch (field) {
                case Flag(final var option, final var value) -> result.with(option, value.get());
                case Numeric(final var option, final var value) -> result.with(option, value.get());
            };
        }
        return result;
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
    /// @param value the number
    record Numeric(FormatOption<Integer> option, ObjectProperty<Integer> value) implements Field {
    }
}
