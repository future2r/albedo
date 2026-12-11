package name.ulbricht.albedo.dialog;

import java.util.Optional;
import java.util.regex.Pattern;

import javafx.beans.binding.Bindings;
import javafx.beans.binding.ObjectBinding;
import javafx.beans.property.SimpleStringProperty;
import javafx.beans.property.StringProperty;

import name.ulbricht.albedo.Messages;
import name.ulbricht.albedo.dialog.GoToLineDialog.Position;

/// The view model of the dialog that asks for a line to go to: the text the user typed and the position it names.
final class GoToLineViewModel {

    private static final Pattern POSITION = Pattern.compile("\\s*(\\d{1,9})\\s*(?:[:,]\\s*(\\d{1,9})\\s*)?");

    private final int lines;
    private final StringProperty text;
    private final ObjectBinding<Optional<Position>> position;

    /// Creates the view model.
    ///
    /// @param lines the number of lines of the text
    /// @param current the line of the caret, counted from 1
    GoToLineViewModel(final int lines, final int current) {
        this.lines = lines;
        this.text = new SimpleStringProperty(this, "text", String.valueOf(current));
        this.position = Bindings.createObjectBinding(() -> parse(this.text.get(), lines), this.text);
    }

    /// The text the user typed: `line` or `line:column`.
    ///
    /// @return the property
    StringProperty textProperty() {
        return this.text;
    }

    /// The position the text names.
    ///
    /// @return the binding; empty while the text names none
    ObjectBinding<Optional<Position>> positionProperty() {
        return this.position;
    }

    /// Returns the label of the field, which tells how many lines there are.
    ///
    /// @return the label
    String label() {
        return Messages.format("goto.label", String.valueOf(this.lines));
    }

    /// Reads a position.
    ///
    /// @param text `line` or `line:column`
    /// @param lines the number of lines
    /// @return the position, empty if the text is none or the line does not exist
    static Optional<Position> parse(final String text, final int lines) {
        final var matcher = POSITION.matcher(text);
        if (!matcher.matches()) {
            return Optional.empty();
        }
        final var line = Integer.parseInt(matcher.group(1));
        final var column = matcher.group(2) == null ? 1 : Integer.parseInt(matcher.group(2));
        return line >= 1 && line <= lines && column >= 1 ? Optional.of(new Position(line, column))
                : Optional.empty();
    }
}
