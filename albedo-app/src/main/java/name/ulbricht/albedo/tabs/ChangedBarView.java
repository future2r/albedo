package name.ulbricht.albedo.tabs;

import javafx.scene.Node;

import name.ulbricht.albedo.Views;

/// The bar above an editor that tells that the file was changed on the disk while the document has unsaved changes,
/// or that the document is compared with its file, and offers what to do. The layout is `ChangedBarView.fxml`, the
/// state the [ChangedBarViewModel].
final class ChangedBarView {

    private ChangedBarView() {
    }

    /// Loads the bar.
    ///
    /// @param model the state of the bar
    /// @return the bar
    static Node load(final ChangedBarViewModel model) {
        return Views.load(ChangedBarView.class, new ChangedBarController(model));
    }
}
