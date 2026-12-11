package name.ulbricht.albedo.dialog;

import javafx.scene.control.Alert;
import javafx.scene.control.ButtonBar.ButtonData;
import javafx.scene.control.ButtonType;
import javafx.stage.Window;

import name.ulbricht.albedo.Messages;
import name.ulbricht.albedo.theme.ThemeManager;

/// Asks the user to confirm an action.
public final class ConfirmDialog {

    private ConfirmDialog() {
    }

    /// Asks the user and waits for the answer.
    ///
    /// @param owner the window that owns the dialog
    /// @param themes the theme manager, for the colours of the dialog
    /// @param header the question
    /// @param text what happens
    /// @param action the label of the button that confirms
    /// @return `true` if the user confirmed, `false` if they cancelled or closed the dialog
    public static boolean ask(final Window owner, final ThemeManager themes, final String header, final String text,
            final String action) {
        final var confirm = new ButtonType(action, ButtonData.OK_DONE);
        final var alert = new Alert(Alert.AlertType.CONFIRMATION, text, confirm, ButtonType.CANCEL);
        alert.initOwner(owner);
        alert.setTitle(Messages.get("app.title"));
        alert.setHeaderText(header);
        themes.install(alert.getDialogPane());
        return alert.showAndWait().filter(confirm::equals).isPresent();
    }
}
