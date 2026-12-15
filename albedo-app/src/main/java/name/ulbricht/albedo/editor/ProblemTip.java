package name.ulbricht.albedo.editor;

import java.util.List;
import java.util.function.IntFunction;

import javafx.scene.control.Tooltip;
import javafx.scene.input.MouseEvent;
import javafx.scene.text.Text;
import javafx.util.Duration;

import jfx.incubator.scene.control.richtext.CodeArea;
import jfx.incubator.scene.control.richtext.TextPos;

/// Shows the messages of the problems under the mouse as a tooltip of the editor.
final class ProblemTip {

    // how long the mouse rests on a mark before its message appears, in milliseconds
    private static final double DELAY = 300;
    // how wide the message of a mark gets before it wraps, in pixels
    private static final double WIDTH = 600;

    private final CodeArea area;
    private final IntFunction<List<Mark>> marksOf;
    // installed only while there are messages
    private final Tooltip tip = new Tooltip();
    private List<Mark> shown = List.of();

    /// Creates the tip and follows the mouse.
    ///
    /// @param area the area of the editor
    /// @param marksOf gives the marks of a line
    ProblemTip(final CodeArea area, final IntFunction<List<Mark>> marksOf) {
        this.area = area;
        this.marksOf = marksOf;
        this.tip.setShowDelay(Duration.millis(DELAY));
        this.tip.setWrapText(true);
        this.tip.setMaxWidth(WIDTH);
        area.addEventHandler(MouseEvent.MOUSE_MOVED, this::hover);
        area.addEventHandler(MouseEvent.MOUSE_EXITED, _ -> hide());
    }

    /// Returns the marks whose messages are shown.
    ///
    /// @return the marks, none while the messages are hidden
    List<Mark> shown() {
        return this.shown;
    }

    /// Hides the messages.
    void hide() {
        show(List.of());
    }

    /// Shows the messages of the problems marked at a character, as when the mouse rests on it.
    ///
    /// @param line the index of the line
    /// @param column the index of the character
    void showAt(final int line, final int column) {
        show(marksAt(line, column));
    }

    /// Returns the marks at a character.
    ///
    /// @param line the index of the line
    /// @param column the index of the character
    /// @return the marks, none beyond the text
    List<Mark> marksAt(final int line, final int column) {
        if (line < 0 || line >= this.area.getParagraphCount()) {
            return List.of();
        }
        return Mark.at(this.marksOf.apply(line), column, this.area.getPlainText(line).length());
    }

    /// Returns the messages of some marks, one per line.
    ///
    /// @param marks the marks
    /// @return the messages, empty without a mark
    static String messages(final List<Mark> marks) {
        return String.join("\n", marks.stream().map(Mark::message).toList());
    }

    private void hover(final MouseEvent event) {
        // the area takes the position on the screen
        final var position = this.area.getTextPosition(event.getScreenX(), event.getScreenY());
        if (position == null || beyondLine(position, event)) {
            hide();
        } else {
            showAt(position.index(), position.charIndex());
        }
    }

    /// Tells whether the mouse is right of the end of its line: the area gives the end of the line there, as on the
    /// right half of the last character, but as far left as the last character is wide it still gives the end.
    private boolean beyondLine(final TextPos position, final MouseEvent event) {
        final var text = this.area.getPlainText(position.index());
        final var length = text.length();
        if (length == 0 || position.offset() < length) {
            return length == 0;
        }
        final var last = text.charAt(length - 1);
        final var character = new Text(last == '\t' ? "0".repeat(this.area.getTabSize()) : String.valueOf(last));
        character.setFont(this.area.getFont());
        final var left = this.area.getTextPosition(event.getScreenX() - character.getLayoutBounds().getWidth(),
                event.getScreenY());
        return left == null || left.index() != position.index() || left.offset() >= length;
    }

    private void show(final List<Mark> marks) {
        if (marks.equals(this.shown)) {
            return;
        }
        if (!this.shown.isEmpty()) {
            // installed anew, the tip appears where the mouse rests now
            Tooltip.uninstall(this.area, this.tip);
        }
        this.shown = List.copyOf(marks);
        if (!marks.isEmpty()) {
            this.tip.setText(messages(marks));
            Tooltip.install(this.area, this.tip);
        }
    }
}
