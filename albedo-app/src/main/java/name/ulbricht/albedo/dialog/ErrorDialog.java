package name.ulbricht.albedo.dialog;

import javafx.scene.control.Alert;
import javafx.stage.Window;

import name.ulbricht.albedo.Messages;
import name.ulbricht.albedo.theme.ThemeManager;

/// Tells the user that something failed.
public final class ErrorDialog {

    private ErrorDialog() {
    }

    /// Shows the message and waits until the dialog is closed.
    ///
    /// @param owner the window that owns the dialog
    /// @param themes the theme manager, for the colours of the dialog
    /// @param header what failed
    /// @param details why it failed, or `null`
    public static void show(final Window owner, final ThemeManager themes, final String header,
            final String details) {
        final var alert = new Alert(Alert.AlertType.ERROR, details == null ? "" : details);
        alert.initOwner(owner);
        alert.setTitle(Messages.get("app.title"));
        alert.setHeaderText(header);
        themes.install(alert.getDialogPane());
        alert.showAndWait();
    }
}
