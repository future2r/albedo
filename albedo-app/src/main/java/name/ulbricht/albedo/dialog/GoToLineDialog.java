package name.ulbricht.albedo.dialog;

import java.util.Optional;

import javafx.application.Platform;
import javafx.scene.control.ButtonType;
import javafx.scene.control.Dialog;
import javafx.scene.control.DialogPane;
import javafx.stage.Window;

import name.ulbricht.albedo.Messages;
import name.ulbricht.albedo.Views;
import name.ulbricht.albedo.theme.ThemeManager;

/// Asks for a line to go to, and optionally a column: `12` or `12:5`, counted from 1. The layout is
/// `GoToLineDialog.fxml`, the state the [GoToLineViewModel].
public final class GoToLineDialog {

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
        final var model = new GoToLineViewModel(lines, current);
        final var controller = new GoToLineController(model);
        final DialogPane pane = Views.load(GoToLineDialog.class, controller);
        final var dialog = new Dialog<Position>();
        dialog.initOwner(owner);
        dialog.setTitle(Messages.get("app.title"));
        dialog.setDialogPane(pane);
        themes.install(pane);
        dialog.setResultConverter(button -> button == ButtonType.OK ? model.positionProperty().get().orElse(null)
                : null);
        Platform.runLater(controller::focus);
        return dialog.showAndWait();
    }

    /// A position in a text.
    ///
    /// @param line the line, counted from 1
    /// @param column the column, counted from 1
    public record Position(int line, int column) {
    }
}
