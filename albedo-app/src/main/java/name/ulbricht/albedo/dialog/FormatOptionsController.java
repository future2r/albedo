package name.ulbricht.albedo.dialog;

import java.util.ArrayList;
import java.util.List;

import javafx.fxml.FXML;
import javafx.scene.control.CheckBox;
import javafx.scene.control.Label;
import javafx.scene.control.Spinner;
import javafx.scene.layout.GridPane;

import name.ulbricht.albedo.dialog.FormatOptionsViewModel.Flag;
import name.ulbricht.albedo.dialog.FormatOptionsViewModel.Numeric;

/// The controller of `FormatOptionsDialog.fxml`: one row of the grid for each option of the
/// [FormatOptionsViewModel], a check box for an option that is on or off, a number field for a number.
final class FormatOptionsController {

    private final FormatOptionsViewModel model;
    private final List<Spinner<Integer>> spinners = new ArrayList<>();

    @FXML
    private GridPane fields;
    @FXML
    private Label indentNote;

    FormatOptionsController(final FormatOptionsViewModel model) {
        this.model = model;
    }

    @FXML
    private void initialize() {
        this.indentNote.setVisible(this.model.indentPrescribed());
        this.indentNote.managedProperty().bind(this.indentNote.visibleProperty());
        var row = 0;
        for (final var field : this.model.fields()) {
            switch (field) {
                case Flag(final var option, final var value) -> {
                    final var box = new CheckBox(option.displayName());
                    box.selectedProperty().bindBidirectional(value);
                    this.fields.add(box, 0, row, 2, 1);
                }
                case Numeric(final var option, final var value) -> {
                    final var spinner = new Spinner<Integer>(option.min(), option.max(), value.get());
                    spinner.setEditable(true);
                    spinner.getValueFactory().valueProperty().bindBidirectional(value);
                    this.spinners.add(spinner);
                    final var label = new Label(option.displayName());
                    label.setLabelFor(spinner);
                    this.fields.addRow(row, label, spinner);
                }
            }
            row++;
        }
    }

    /// Returns the grid of the fields.
    ///
    /// @return the grid
    GridPane fields() {
        return this.fields;
    }

    /// Takes the text typed into the number fields, which a field takes only with Enter or when it loses the focus;
    /// text that is not a number in the range is dropped.
    void commit() {
        for (final var spinner : this.spinners) {
            try {
                spinner.commitValue();
            } catch (RuntimeException _) {
                spinner.cancelEdit();
            }
        }
    }
}
