package name.ulbricht.albedo.tabs;

import javafx.scene.Node;

import name.ulbricht.albedo.Views;

/// The bar above an editor that tells that the file was changed on the disk while the document has unsaved changes,
/// and asks what to keep. The layout is `ChangedBarView.fxml`.
final class ChangedBarView {

    private ChangedBarView() {
    }

    /// Loads the bar.
    ///
    /// @param text what happened
    /// @param reload reads the file again and discards the unsaved changes
    /// @param keep keeps the unsaved changes
    /// @return the bar
    static Node load(final String text, final Runnable reload, final Runnable keep) {
        return Views.load(ChangedBarView.class, new ChangedBarController(text, reload, keep));
    }
}
