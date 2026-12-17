package name.ulbricht.albedo.editor;

import java.util.ArrayList;
import java.util.List;

import javafx.beans.property.ReadOnlyBooleanProperty;
import javafx.beans.property.ReadOnlyBooleanWrapper;

/// Follows the undo history of a text through its states and counts its edits. It knows the state that was last loaded
/// or saved, so the text counts as modified unless undo and redo lead back to it.
final class UndoHistory {

    // no state: versions start at 0
    private static final long NONE = -1;

    private final ReadOnlyBooleanWrapper modified = new ReadOnlyBooleanWrapper(this, "modified");
    private final ReadOnlyBooleanWrapper undoable = new ReadOnlyBooleanWrapper(this, "undoable");
    private final ReadOnlyBooleanWrapper redoable = new ReadOnlyBooleanWrapper(this, "redoable");
    private long version;
    // the states of the text along the undo history, each named by the version that reached it, and where it is
    private final List<Long> states = new ArrayList<>(List.of(0L));
    private int position;
    // the state that was loaded or saved, NONE if no state of the history is
    private long savedState;
    // whether undo or redo is changing the text, which moves through the states instead of adding one
    private boolean stepping;

    /// Returns the number of edits so far, undo and redo and every start anew included.
    ///
    /// @return the number of edits
    long version() {
        return this.version;
    }

    /// Returns the state of the text: undo and redo give back the state the text had before.
    ///
    /// @return the state
    long state() {
        return this.states.get(this.position);
    }

    /// Records an edit of the text, also one that undo or redo makes.
    void edited() {
        this.version++;
        if (!this.stepping) {
            // a new edit: the states that redo would lead to are gone
            this.states.subList(this.position + 1, this.states.size()).clear();
            this.states.add(this.version);
            this.position++;
        }
        update();
    }

    /// Undoes or redoes the last edit; the text goes back to a state it had.
    ///
    /// @param back `true` to undo, `false` to redo
    /// @param action changes the text, if there is something to undo or redo
    void step(final boolean back, final Runnable action) {
        final var before = this.version;
        // the model keeps the edits that filled it, also when they cannot be taken back
        if (!(back ? this.undoable : this.redoable).get()) {
            return;
        }
        this.stepping = true;
        try {
            action.run();
        } finally {
            this.stepping = false;
        }
        if (this.version != before) {
            this.position = Math.clamp(this.position + (back ? -1L : 1L), 0, this.states.size() - 1);
            update();
        }
    }

    /// Makes the text count as modified although it did not change; undo cannot take it back.
    void markModified() {
        this.version++;
        saved(NONE);
    }

    /// Records that the text was saved as it was in a state.
    ///
    /// @param savedAt the [#state()] when the saved text was taken
    void saved(final long savedAt) {
        this.savedState = savedAt;
        update();
    }

    /// Starts anew with another text, which counts as an edit; whether it counts as modified stays until the next
    /// change.
    void restart() {
        this.version++;
        this.states.clear();
        this.states.add(this.version);
        this.position = 0;
        updateSteps();
    }

    // called whenever the position in the history or the saved state changed
    private void update() {
        this.modified.set(state() != this.savedState);
        updateSteps();
    }

    private void updateSteps() {
        this.undoable.set(this.position > 0);
        this.redoable.set(this.position < this.states.size() - 1);
    }

    /// Tells whether the text was changed since it was loaded or saved.
    ///
    /// @return the property
    ReadOnlyBooleanProperty modifiedProperty() {
        return this.modified.getReadOnlyProperty();
    }

    /// Tells whether there is an edit to undo.
    ///
    /// @return the property
    ReadOnlyBooleanProperty undoableProperty() {
        return this.undoable.getReadOnlyProperty();
    }

    /// Tells whether there is an undone edit to redo.
    ///
    /// @return the property
    ReadOnlyBooleanProperty redoableProperty() {
        return this.redoable.getReadOnlyProperty();
    }
}
