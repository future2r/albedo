package name.ulbricht.albedo.tree;

import javafx.fxml.FXML;
import javafx.scene.control.MenuItem;

/// Controller of the context menu of the tree: its items run the file operations of [TreeActions].
final class TreeActionsController {

    private final TreeActions actions;

    @FXML
    private MenuItem newFile;
    @FXML
    private MenuItem newFolder;
    @FXML
    private MenuItem rename;
    @FXML
    private MenuItem delete;
    @FXML
    private MenuItem show;

    /// Creates the controller.
    ///
    /// @param actions the operations the items run
    TreeActionsController(final TreeActions actions) {
        this.actions = actions;
    }

    /// Enables the items that can do something now, when the menu opens.
    @FXML
    private void enable() {
        final var closed = this.actions.target().isEmpty();
        this.newFile.setDisable(closed);
        this.newFolder.setDisable(closed);
        this.show.setDisable(closed);
        final var fixed = this.actions.changeable().isEmpty();
        this.rename.setDisable(fixed);
        this.delete.setDisable(fixed);
    }

    @FXML
    private void newFile() {
        this.actions.askNewFile();
    }

    @FXML
    private void newFolder() {
        this.actions.askNewFolder();
    }

    @FXML
    private void rename() {
        this.actions.askRename();
    }

    @FXML
    private void delete() {
        this.actions.askDelete();
    }

    @FXML
    private void show() {
        this.actions.show();
    }
}
