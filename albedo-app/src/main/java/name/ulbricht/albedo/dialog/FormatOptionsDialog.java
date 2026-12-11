package name.ulbricht.albedo.dialog;

import java.util.List;
import java.util.Optional;
import java.util.function.UnaryOperator;

import javafx.scene.control.ButtonType;
import javafx.scene.control.CheckBox;
import javafx.scene.control.Dialog;
import javafx.scene.control.Label;
import javafx.scene.control.Spinner;
import javafx.scene.layout.GridPane;
import javafx.stage.Window;

import name.ulbricht.albedo.Messages;
import name.ulbricht.albedo.spi.FormatOption;
import name.ulbricht.albedo.spi.FormatSettings;
import name.ulbricht.albedo.theme.ThemeManager;

/// Asks for the values of the options of a formatter: a check box for an option that is on or off, a number field
/// for a number.
public final class FormatOptionsDialog {

    private FormatOptionsDialog() {
    }

    /// The fields of the options and how to read them.
    ///
    /// @param pane the fields, one row for each option
    /// @param values reads the values of the fields into settings
    record Form(GridPane pane, UnaryOperator<FormatSettings> values) {
    }

    /// Asks the user and waits for the answer.
    ///
    /// @param owner the window that owns the dialog
    /// @param themes the theme manager, for the colours of the dialog
    /// @param language the name of the language, for the title
    /// @param options the options of the formatter
    /// @param current the values so far
    /// @return the chosen values, empty if the user cancelled
    public static Optional<FormatSettings> choose(final Window owner, final ThemeManager themes, final String language,
            final List<FormatOption<?>> options, final FormatSettings current) {
        final var form = form(options, current);
        final var dialog = new Dialog<FormatSettings>();
        dialog.initOwner(owner);
        dialog.setTitle(Messages.format("formatOptions.title", language));
        dialog.getDialogPane().setContent(form.pane());
        dialog.getDialogPane().getButtonTypes().setAll(ButtonType.OK, ButtonType.CANCEL);
        dialog.setResultConverter(button -> button == ButtonType.OK ? form.values().apply(current) : null);
        themes.install(dialog.getDialogPane());
        return dialog.showAndWait();
    }

    /// Takes the text typed into a number field, which the field takes only with Enter or when it loses the
    /// focus; text that is not a number in the range is dropped.
    private static Integer commit(final Spinner<Integer> spinner) {
        try {
            spinner.commitValue();
        } catch (RuntimeException _) {
            spinner.cancelEdit();
        }
        return spinner.getValue();
    }

    /// Creates the fields of options.
    ///
    /// @param options the options
    /// @param current the values to show
    /// @return the fields
    static Form form(final List<FormatOption<?>> options, final FormatSettings current) {
        final var pane = new GridPane();
        pane.getStyleClass().add("format-options");
        UnaryOperator<FormatSettings> values = UnaryOperator.identity();
        var row = 0;
        for (final var option : options) {
            final UnaryOperator<FormatSettings> read;
            switch (option.defaultValue()) {
                case Boolean _ -> {
                    @SuppressWarnings("unchecked")
                    final var flag = (FormatOption<Boolean>) option;
                    final var box = new CheckBox(flag.displayName());
                    box.setSelected(current.get(flag));
                    pane.add(box, 0, row, 2, 1);
                    read = settings -> settings.with(flag, box.isSelected());
                }
                case Integer _ -> {
                    @SuppressWarnings("unchecked")
                    final var number = (FormatOption<Integer>) option;
                    final var spinner = new Spinner<Integer>(number.min(), number.max(), current.get(number));
                    spinner.setEditable(true);
                    final var label = new Label(number.displayName());
                    label.setLabelFor(spinner);
                    pane.addRow(row, label, spinner);
                    read = settings -> settings.with(number, commit(spinner));
                }
                default -> throw new IllegalArgumentException("Unknown option: " + option);
            }
            final var before = values;
            values = settings -> read.apply(before.apply(settings));
            row++;
        }
        return new Form(pane, values);
    }
}
