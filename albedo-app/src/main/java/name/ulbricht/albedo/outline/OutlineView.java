package name.ulbricht.albedo.outline;

import javafx.application.Platform;
import javafx.scene.Node;

import name.ulbricht.albedo.Views;

/// The structure of the selected document, shown on the left side of the window instead of the folder. The layout is
/// `OutlineView.fxml`, the state the [OutlineViewModel].
public final class OutlineView {

    private final OutlineController controller;
    private final Node root;

    private OutlineView(final OutlineViewModel model) {
        this.controller = new OutlineController(model);
        this.root = Views.load(OutlineView.class, this.controller);
    }

    /// Loads the view of a structure.
    ///
    /// @param model the view model
    /// @return the view
    public static OutlineView load(final OutlineViewModel model) {
        return new OutlineView(model);
    }

    /// Returns the view.
    ///
    /// @return the node of the view
    public Node node() {
        return this.root;
    }

    /// Gives the filter the focus, once the view is shown.
    public void focus() {
        Platform.runLater(this.controller::focus);
    }
}
