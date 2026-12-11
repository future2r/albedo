package name.ulbricht.albedo.tabs;

import javafx.scene.control.Tab;
import javafx.scene.control.Tooltip;

import name.ulbricht.albedo.Messages;
import name.ulbricht.albedo.core.document.Document;
import name.ulbricht.albedo.editor.EditorView;

/// One open document: its tab and its editor.
///
/// The tab shows the name of the document and `●` while it has unsaved changes; the tooltip shows the file.
public final class EditorTab {

    private final Document document;
    private final EditorView editor = new EditorView();
    private final Tab tab = new Tab();

    EditorTab(final Document document) {
        this.document = document;
        this.tab.setContent(this.editor.area());
        this.tab.setUserData(this);
        this.tab.setTooltip(new Tooltip());
        this.editor.modifiedProperty().subscribe(this::updateTitle);
    }

    /// Returns the document.
    ///
    /// @return the document
    public Document document() {
        return this.document;
    }

    /// Returns the editor.
    ///
    /// @return the editor
    public EditorView editor() {
        return this.editor;
    }

    Tab tab() {
        return this.tab;
    }

    /// Returns the name of the document: the file name, or "Untitled-<n>" for a new document.
    ///
    /// @return the name
    public String name() {
        return this.document.path()
                .map(path -> String.valueOf(path.getFileName()))
                .orElseGet(() -> Messages.format("document.untitled", this.document.untitledNumber()));
    }

    /// Shows the current name and file of the document; to be called after the document got a new file.
    void updateTitle() {
        this.tab.setText(this.editor.isModified() ? name() + " ●" : name());
        this.tab.getTooltip().setText(this.document.path().map(String::valueOf).orElse(name()));
    }
}
