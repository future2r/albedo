package name.ulbricht.albedo.tabs;

import javafx.beans.property.ReadOnlyBooleanProperty;
import javafx.beans.property.ReadOnlyBooleanWrapper;
import javafx.beans.property.ReadOnlyObjectProperty;
import javafx.beans.property.ReadOnlyObjectWrapper;
import javafx.beans.property.ReadOnlyStringProperty;
import javafx.beans.property.ReadOnlyStringWrapper;
import javafx.scene.control.Tab;
import javafx.scene.control.Tooltip;

import name.ulbricht.albedo.Messages;
import name.ulbricht.albedo.core.document.Document;
import name.ulbricht.albedo.core.text.Encoding;
import name.ulbricht.albedo.core.text.LineSeparator;
import name.ulbricht.albedo.editor.EditorView;

/// One open document: its tab and its editor.
///
/// The tab shows the name of the document and `●` while it has unsaved changes; the tooltip shows the file.
/// The encoding and the line separator of the document are observable for the status bar.
public final class EditorTab {

    private final Document document;
    private final EditorView editor = new EditorView();
    private final Tab tab = new Tab();
    private final ReadOnlyObjectWrapper<Encoding> encoding = new ReadOnlyObjectWrapper<>(this, "encoding");
    private final ReadOnlyObjectWrapper<LineSeparator> lineSeparator =
            new ReadOnlyObjectWrapper<>(this, "lineSeparator");
    private final ReadOnlyBooleanWrapper mixedSeparators = new ReadOnlyBooleanWrapper(this, "mixedSeparators");
    private final ReadOnlyStringWrapper displayName = new ReadOnlyStringWrapper(this, "displayName");

    EditorTab(final Document document) {
        this.document = document;
        this.tab.setContent(this.editor.area());
        this.tab.setUserData(this);
        this.tab.setTooltip(new Tooltip());
        this.editor.modifiedProperty().subscribe(this::update);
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

    /// Returns the encoding the document is saved with.
    ///
    /// @return the property
    public ReadOnlyObjectProperty<Encoding> encodingProperty() {
        return this.encoding.getReadOnlyProperty();
    }

    /// Returns the line separator the document is saved with.
    ///
    /// @return the property
    public ReadOnlyObjectProperty<LineSeparator> lineSeparatorProperty() {
        return this.lineSeparator.getReadOnlyProperty();
    }

    /// Tells whether the file of the document has more than one kind of line separator.
    ///
    /// @return the property
    public ReadOnlyBooleanProperty mixedSeparatorsProperty() {
        return this.mixedSeparators.getReadOnlyProperty();
    }

    /// Returns the name of the document: the file name, or "Untitled-<n>" for a new document.
    ///
    /// @return the name
    public String name() {
        return this.document.path()
                .map(path -> String.valueOf(path.getFileName()))
                .orElseGet(() -> Messages.format("document.untitled", this.document.untitledNumber()));
    }

    /// Returns the name of the document, which changes when it is saved under another name.
    ///
    /// @return the property
    public ReadOnlyStringProperty nameProperty() {
        return this.displayName.getReadOnlyProperty();
    }

    /// Shows the current state of the document; to be called after the document changed.
    void update() {
        this.displayName.set(name());
        this.tab.setText(this.editor.isModified() ? name() + " ●" : name());
        this.tab.getTooltip().setText(this.document.path().map(String::valueOf).orElse(name()));
        this.encoding.set(this.document.encoding());
        this.lineSeparator.set(this.document.lineSeparator());
        this.mixedSeparators.set(this.document.mixedSeparators());
    }
}
