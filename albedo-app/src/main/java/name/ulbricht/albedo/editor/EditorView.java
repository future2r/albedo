package name.ulbricht.albedo.editor;

import javafx.beans.property.ReadOnlyBooleanProperty;
import javafx.beans.property.ReadOnlyBooleanWrapper;

import jfx.incubator.scene.control.richtext.CodeArea;
import jfx.incubator.scene.control.richtext.LineEnding;
import jfx.incubator.scene.control.richtext.TextPos;

/// The editor of one document: a [CodeArea] with line numbers and the current line highlighted.
///
/// It counts the edits of the text and knows the count at which the text was last loaded or saved, so it can
/// tell whether the text was modified since.
public final class EditorView {

    private final CodeArea area = new CodeArea();
    private final ReadOnlyBooleanWrapper modified = new ReadOnlyBooleanWrapper(this, "modified");
    private long version;
    private long savedVersion;

    /// Creates an empty editor.
    public EditorView() {
        this.area.getStyleClass().add("editor");
        this.area.setLineEnding(LineEnding.LF);
        this.area.setLineNumbersEnabled(true);
        this.area.setHighlightCurrentParagraph(true);
        this.area.getModel().addListener(change -> {
            if (change.isEdit()) {
                this.version++;
                this.modified.set(this.version != this.savedVersion);
            }
        });
    }

    /// Returns the control.
    ///
    /// @return the code area
    public CodeArea area() {
        return this.area;
    }

    /// Replaces the text by the text of a file, without undo history and without a modification.
    ///
    /// @param text the text with `\n` as line separator
    public void load(final String text) {
        this.area.setText(text);
        this.area.clearUndoRedo();
        this.area.select(TextPos.ZERO);
        saved(this.version);
    }

    /// Returns the text.
    ///
    /// @return the text with `\n` as line separator
    public String text() {
        return this.area.getText();
    }

    /// Returns the number of edits so far; pass it to [#saved(long)] when the text of that moment was saved.
    ///
    /// @return the number of edits
    public long version() {
        return this.version;
    }

    /// Records that the text was saved as it was at the given number of edits.
    ///
    /// @param savedAt the number of edits when the saved text was taken
    public void saved(final long savedAt) {
        this.savedVersion = savedAt;
        this.modified.set(this.version != this.savedVersion);
    }

    /// Tells whether the text was changed since it was loaded or saved.
    ///
    /// @return the property
    public ReadOnlyBooleanProperty modifiedProperty() {
        return this.modified.getReadOnlyProperty();
    }

    /// Tells whether the text was changed since it was loaded or saved.
    ///
    /// @return `true` if the text was changed
    public boolean isModified() {
        return this.modified.get();
    }
}
