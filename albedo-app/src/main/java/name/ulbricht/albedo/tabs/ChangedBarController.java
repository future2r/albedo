package name.ulbricht.albedo.tabs;

import javafx.beans.value.ObservableValue;
import javafx.fxml.FXML;
import javafx.scene.Node;
import javafx.scene.Parent;
import javafx.scene.control.Button;
import javafx.scene.control.Label;

/// The controller of `ChangedBarView.fxml`: binds the bar to the [ChangedBarViewModel] and forwards its buttons.
final class ChangedBarController {

    private final ChangedBarViewModel model;

    @FXML
    private Parent root;
    @FXML
    private Label message;
    @FXML
    private Node comparing;
    @FXML
    private Label status;
    @FXML
    private Button adopt;
    @FXML
    private Button compare;
    @FXML
    private Button keep;
    @FXML
    private Button close;

    /// Creates the controller.
    ///
    /// @param model the state of the bar
    ChangedBarController(final ChangedBarViewModel model) {
        this.model = model;
    }

    @FXML
    private void initialize() {
        this.message.textProperty().bind(this.model.messageProperty());
        this.status.textProperty().bind(this.model.statusProperty());
        this.adopt.disableProperty().bind(this.model.adoptDisabledProperty());
        final var comparingNow = this.model.comparingProperty();
        show(this.comparing, comparingNow);
        show(this.close, comparingNow);
        show(this.compare, comparingNow.map(now -> !now));
        show(this.keep, this.model.changedOnDiskProperty());
    }

    private static void show(final Node node, final ObservableValue<Boolean> shown) {
        node.visibleProperty().bind(shown);
        node.managedProperty().bind(shown);
    }

    /// Returns the root of the view.
    ///
    /// @return the bar
    Parent root() {
        return this.root;
    }

    @FXML
    private void reload() {
        this.model.reload();
    }

    @FXML
    private void keep() {
        this.model.keep();
    }

    @FXML
    private void compare() {
        this.model.compare();
    }

    @FXML
    private void close() {
        this.model.close();
    }

    @FXML
    private void previous() {
        this.model.next(false);
    }

    @FXML
    private void next() {
        this.model.next(true);
    }

    @FXML
    private void adopt() {
        this.model.adopt();
    }
}
