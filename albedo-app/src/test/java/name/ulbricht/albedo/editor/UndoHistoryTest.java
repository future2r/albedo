package name.ulbricht.albedo.editor;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class UndoHistoryTest {

    private final UndoHistory history = new UndoHistory();

    @Test
    void startsWithoutAnEdit() {
        check(false, false, false);
        assertEquals(0, this.history.version());
    }

    @Test
    void undoLeadsBackToTheSavedState() {
        final var loaded = this.history.state();
        this.history.edited();
        check(true, true, false);
        this.history.step(true, this.history::edited);
        check(false, false, true);
        assertEquals(loaded, this.history.state());
        assertEquals(2, this.history.version(), "undo is an edit too");
        this.history.step(false, this.history::edited);
        check(true, true, false);
    }

    @Test
    void aStepWithoutAnEditStaysWhereItIs() {
        this.history.edited();
        final var state = this.history.state();
        this.history.step(true, () -> { });
        assertEquals(state, this.history.state());
        check(true, true, false);
    }

    @Test
    void aNewEditTakesTheUndoneOnesAway() {
        this.history.edited();
        final var saved = this.history.state();
        this.history.saved(saved);
        this.history.step(true, this.history::edited);
        this.history.edited();
        check(true, true, false);
        this.history.step(true, this.history::edited);
        check(true, false, true);
    }

    @Test
    void undoCannotTakeBackAModificationWithoutAnEdit() {
        this.history.edited();
        this.history.markModified();
        this.history.step(true, this.history::edited);
        check(true, false, true);
        this.history.saved(this.history.state());
        check(false, false, true);
    }

    @Test
    void startsAnewWithTheTextAsItIs() {
        this.history.edited();
        final var before = this.history.version();
        this.history.restart();
        check(true, false, false);
        assertTrue(this.history.version() > before, "work on the text before is out of date");
        assertEquals(this.history.version(), this.history.state());
    }

    private void check(final boolean modified, final boolean undoable, final boolean redoable) {
        assertEquals(modified, this.history.modifiedProperty().get(), "modified");
        assertEquals(undoable, this.history.undoableProperty().get(), "undoable");
        assertEquals(redoable, this.history.redoableProperty().get(), "redoable");
    }
}
