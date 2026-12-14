package name.ulbricht.albedo.editor;

import javafx.fxml.FXML;
import javafx.scene.control.MenuItem;

import jfx.incubator.scene.control.richtext.CodeArea;

/// Controller of the menu of the right mouse button in [EditorView]: its items act on the area of the editor.
final class EditorController {

    private final CodeArea area;

    @FXML
    private MenuItem undo;
    @FXML
    private MenuItem redo;
    @FXML
    private MenuItem cut;
    @FXML
    private MenuItem copy;
    @FXML
    private MenuItem paste;

    /// Creates the controller.
    ///
    /// @param area the area the items act on
    EditorController(final CodeArea area) {
        this.area = area;
    }

    /// Enables the items that can do something now.
    ///
    /// @param undoable whether the history has an edit to undo
    /// @param redoable whether the history has an edit to redo
    void enable(final boolean undoable, final boolean redoable) {
        final var nothingSelected = this.area.getSelection() == null || this.area.getSelection().isCollapsed();
        this.undo.setDisable(!undoable);
        this.redo.setDisable(!redoable);
        this.cut.setDisable(nothingSelected || !this.area.isEditable());
        this.copy.setDisable(nothingSelected);
        this.paste.setDisable(!this.area.isEditable());
    }

    @FXML
    private void undo() {
        this.area.undo();
    }

    @FXML
    private void redo() {
        this.area.redo();
    }

    @FXML
    private void cut() {
        this.area.cut();
    }

    @FXML
    private void copy() {
        this.area.copy();
    }

    @FXML
    private void paste() {
        this.area.paste();
    }

    @FXML
    private void selectAll() {
        this.area.selectAll();
    }
}
