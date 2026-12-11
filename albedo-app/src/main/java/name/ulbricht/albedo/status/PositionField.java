package name.ulbricht.albedo.status;

import javafx.beans.value.ObservableValue;
import javafx.scene.control.Label;
import javafx.util.Subscription;

import name.ulbricht.albedo.Messages;
import name.ulbricht.albedo.tabs.EditorTab;

import jfx.incubator.scene.control.richtext.CodeArea;
import jfx.incubator.scene.control.richtext.SelectionSegment;
import jfx.incubator.scene.control.richtext.TextPos;

/// The position of the caret in the selected editor: `Ln 12, Col 5`, with the number of selected characters.
final class PositionField extends Label {

    private Subscription editor = Subscription.EMPTY;

    PositionField(final ObservableValue<EditorTab> selected) {
        getStyleClass().add("status-field");
        selected.subscribe(tab -> {
            this.editor.unsubscribe();
            if (tab == null) {
                this.editor = Subscription.EMPTY;
                setText("");
            } else {
                final var area = tab.editor().area();
                this.editor = area.selectionProperty().subscribe(selection -> setText(describe(area, selection)));
            }
        });
    }

    /// Describes the caret position and the selection, with line and column counted from 1.
    ///
    /// @param area the editor
    /// @param selection the selection, `null` if there is none
    /// @return the text of the field
    static String describe(final CodeArea area, final SelectionSegment selection) {
        if (selection == null) {
            return "";
        }
        final var caret = selection.getCaret();
        final var position = Messages.format("status.position", String.valueOf(caret.index() + 1),
                String.valueOf(caret.offset() + 1));
        final var count = selected(area, selection.getMin(), selection.getMax());
        return count == 0 ? position : position + " " + Messages.format("status.selected", String.valueOf(count));
    }

    /// Counts the characters between two positions; each line separator counts as one.
    private static int selected(final CodeArea area, final TextPos min, final TextPos max) {
        if (min.index() == max.index()) {
            return max.offset() - min.offset();
        }
        var count = area.getPlainText(min.index()).length() - min.offset() + 1;
        for (var line = min.index() + 1; line < max.index(); line++) {
            count += area.getPlainText(line).length() + 1;
        }
        return count + max.offset();
    }
}
