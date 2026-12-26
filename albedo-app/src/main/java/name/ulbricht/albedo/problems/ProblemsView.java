package name.ulbricht.albedo.problems;

import javafx.application.Platform;
import javafx.scene.Node;

import name.ulbricht.albedo.Views;

/// The problems of the open documents, shown on the left side of the window instead of the folder. The layout is
/// `ProblemsView.fxml`, the state the [ProblemsViewModel].
public final class ProblemsView {

    private final ProblemsController controller;
    private final Node root;

    private ProblemsView(final ProblemsViewModel model) {
        this.controller = new ProblemsController(model);
        this.root = Views.load(ProblemsView.class, this.controller);
    }

    /// Loads the view of the problems.
    ///
    /// @param model the view model
    /// @return the view
    public static ProblemsView load(final ProblemsViewModel model) {
        return new ProblemsView(model);
    }

    /// Returns the view.
    ///
    /// @return the node of the view
    public Node node() {
        return this.root;
    }

    /// Gives the list the focus, once the view is shown.
    public void focus() {
        Platform.runLater(this.controller::focus);
    }
}
