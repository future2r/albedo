package name.ulbricht.albedo.dialog;

import javafx.fxml.FXML;
import javafx.scene.control.ButtonType;
import javafx.scene.control.DialogPane;
import javafx.scene.control.Label;
import javafx.scene.control.TextField;

/// The controller of `NameDialog.fxml`: binds the field to the [NameViewModel].
final class NameController {

    private final NameViewModel model;

    @FXML
    private DialogPane pane;
    @FXML
    private TextField field;
    @FXML
    private Label hint;

    NameController(final NameViewModel model) {
        this.model = model;
    }

    @FXML
    private void initialize() {
        this.field.textProperty().bindBidirectional(this.model.nameProperty());
        this.hint.visibleProperty().bind(this.model.hintProperty());
        this.pane.lookupButton(ButtonType.OK).disableProperty().bind(this.model.acceptableProperty().not());
    }

    /// Gives the field the focus and selects the name without its extension, so typing replaces the name and keeps
    /// the extension.
    void focus() {
        this.field.requestFocus();
        this.field.selectRange(0, this.model.stem());
    }
}
