package name.ulbricht.albedo.dialog;

import javafx.fxml.FXML;
import javafx.scene.control.ButtonType;
import javafx.scene.control.DialogPane;
import javafx.scene.control.Label;
import javafx.scene.control.TextField;

/// The controller of `GoToLineDialog.fxml`: binds the field to the [GoToLineViewModel].
final class GoToLineController {

    private final GoToLineViewModel model;

    @FXML
    private DialogPane pane;
    @FXML
    private Label label;
    @FXML
    private TextField field;

    GoToLineController(final GoToLineViewModel model) {
        this.model = model;
    }

    @FXML
    private void initialize() {
        this.label.setText(this.model.label());
        this.field.textProperty().bindBidirectional(this.model.textProperty());
        this.pane.lookupButton(ButtonType.OK).disableProperty()
                .bind(this.model.positionProperty().map(position -> position.isEmpty()));
    }

    /// Gives the field the focus and selects its text.
    void focus() {
        this.field.requestFocus();
        this.field.selectAll();
    }
}
