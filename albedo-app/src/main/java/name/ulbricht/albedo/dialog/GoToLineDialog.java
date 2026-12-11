package name.ulbricht.albedo.dialog;

import java.util.Optional;
import java.util.regex.Pattern;

import javafx.application.Platform;
import javafx.beans.binding.Bindings;
import javafx.scene.control.ButtonType;
import javafx.scene.control.Dialog;
import javafx.scene.control.Label;
import javafx.scene.control.TextField;
import javafx.scene.layout.VBox;
import javafx.stage.Window;

import name.ulbricht.albedo.Messages;
import name.ulbricht.albedo.theme.ThemeManager;

/// Asks for a line to go to, and optionally a column: `12` or `12:5`, counted from 1.
public final class GoToLineDialog {

    private static final Pattern POSITION = Pattern.compile("\\s*(\\d{1,9})\\s*(?:[:,]\\s*(\\d{1,9})\\s*)?");

    private GoToLineDialog() {
    }

    /// Asks the user and waits for the answer.
    ///
    /// @param owner the window that owns the dialog
    /// @param themes the theme manager, for the colours of the dialog
    /// @param lines the number of lines of the text
    /// @param current the line of the caret, counted from 1
    /// @return the line and the column, counted from 1 (the column 1 if none was given); empty if the user
    ///     cancelled
    public static Optional<Position> ask(final Window owner, final ThemeManager themes, final int lines,
            final int current) {
        final var field = new TextField(String.valueOf(current));
        final var dialog = new Dialog<Position>();
        dialog.initOwner(owner);
        dialog.setTitle(Messages.get("app.title"));
        dialog.setHeaderText(Messages.get("goto.header"));
        final var pane = dialog.getDialogPane();
        pane.getButtonTypes().setAll(ButtonType.OK, ButtonType.CANCEL);
        pane.setContent(new VBox(6, new Label(Messages.format("goto.label", String.valueOf(lines))), field));
        pane.lookupButton(ButtonType.OK).disableProperty().bind(Bindings.createBooleanBinding(
                () -> parse(field.getText(), lines).isEmpty(), field.textProperty()));
        themes.install(pane);
        dialog.setResultConverter(button -> button == ButtonType.OK ? parse(field.getText(), lines).orElse(null)
                : null);
        Platform.runLater(() -> {
            field.requestFocus();
            field.selectAll();
        });
        return dialog.showAndWait();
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

    /// A position in a text.
    ///
    /// @param line the line, counted from 1
    /// @param column the column, counted from 1
    public record Position(int line, int column) {
    }
}
