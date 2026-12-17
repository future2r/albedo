package name.ulbricht.albedo.dialog;

import java.util.ArrayList;
import java.util.List;

import javafx.beans.property.BooleanProperty;
import javafx.scene.control.CheckBox;
import javafx.scene.control.Label;
import javafx.scene.control.Spinner;
import javafx.scene.layout.GridPane;

import name.ulbricht.albedo.dialog.FormatOptionsViewModel.Flag;
import name.ulbricht.albedo.dialog.FormatOptionsViewModel.Numeric;

/// The fields of the options of a formatter in a grid: a check box for an option that is on or off, a number field
/// for a number. They are made from the options, so they are built in code.
final class FormatOptionsForm {

    private final List<Spinner<Integer>> spinners = new ArrayList<>();

    /// Fills a grid with one row for each option; rows that were there are removed.
    ///
    /// @param grid the grid
    /// @param model the values of the options, bound to the fields
    /// @param typed becomes `true` while a number field holds text that it did not take yet
    FormatOptionsForm(final GridPane grid, final FormatOptionsViewModel model, final BooleanProperty typed) {
        grid.getChildren().clear();
        var row = 0;
        for (final var field : model.fields()) {
            switch (field) {
                case Flag(final var option, final var value) -> {
                    final var box = new CheckBox(option.displayName());
                    box.selectedProperty().bindBidirectional(value);
                    grid.add(box, 0, row, 2, 1);
                }
                case Numeric(final var option, final var value) -> {
                    final var spinner = new Spinner<Integer>(option.min(), option.max(), value.get());
                    spinner.setEditable(true);
                    spinner.getValueFactory().valueProperty().bindBidirectional(value);
                    follow(spinner, typed);
                    this.spinners.add(spinner);
                    final var label = new Label(option.displayName());
                    label.setLabelFor(spinner);
                    grid.addRow(row, label, spinner);
                }
            }
            row++;
        }
    }

    /// Follows whether a number field holds text that it did not take yet. Only one field at a time does, since a field
    /// takes its text when it loses the focus.
    ///
    /// @param <T> the type of the number
    /// @param spinner the field
    /// @param typed becomes `true` while the text is not that of the value
    static <T> void follow(final Spinner<T> spinner, final BooleanProperty typed) {
        final Runnable update = () -> typed.set(!spinner.getEditor().getText()
                .equals(spinner.getValueFactory().getConverter().toString(spinner.getValue())));
        spinner.getEditor().textProperty().subscribe(update);
        // a text that is the number as it is written does not change when the field takes it
        spinner.valueProperty().subscribe(update);
    }

    /// Takes the text typed into the number fields, which a field takes only with Enter or when it loses the focus;
    /// text that is not a number is dropped, and a number outside the range becomes the nearest one in it.
    void commit() {
        this.spinners.forEach(FormatOptionsForm::commit);
    }

    /// Takes the text typed into a number field; text that is not a number is dropped, and a number outside the range
    /// becomes the nearest one in it.
    ///
    /// @param spinner the field
    static void commit(final Spinner<?> spinner) {
        if (spinner.getEditor().getText().isBlank()) {
            // it would become no value at all
            spinner.cancelEdit();
            return;
        }
        try {
            spinner.commitValue();
        } catch (RuntimeException _) {
            spinner.cancelEdit();
        }
    }
}
