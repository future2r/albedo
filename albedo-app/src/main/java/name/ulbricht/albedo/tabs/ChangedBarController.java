package name.ulbricht.albedo.tabs;

import javafx.fxml.FXML;
import javafx.scene.Parent;
import javafx.scene.control.Label;

/// The controller of `ChangedBarView.fxml`: the bar that tells that the file of a document was changed on the
/// disk while the document has unsaved changes. It has no state of its own, so it needs no view model.
final class ChangedBarController {

    private final String text;
    private final Runnable reload;
    private final Runnable keep;

    @FXML
    private Parent root;
    @FXML
    private Label message;

    /// Creates the controller.
    ///
    /// @param text what happened
    /// @param reload reads the file again
    /// @param keep keeps the unsaved changes
    ChangedBarController(final String text, final Runnable reload, final Runnable keep) {
        this.text = text;
        this.reload = reload;
        this.keep = keep;
    }

    @FXML
    private void initialize() {
        this.message.setText(this.text);
    }

    /// Returns the root of the view.
    ///
    /// @return the bar
    Parent root() {
        return this.root;
    }

    @FXML
    private void reload() {
        this.reload.run();
    }

    @FXML
    private void keep() {
        this.keep.run();
    }
}
