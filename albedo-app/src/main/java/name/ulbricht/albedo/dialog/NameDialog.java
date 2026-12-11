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

/// Asks for the name of a file or folder; it accepts only names a file can have. The layout is `NameDialog.fxml`,
/// the state the [NameViewModel].
public final class NameDialog {

    private NameDialog() {
    }

    /// Asks the user and waits for the answer. A name that is given selects the part before its extension, so
    /// typing replaces the name and keeps the extension.
    ///
    /// @param owner the window that owns the dialog
    /// @param themes the theme manager, for the colours of the dialog
    /// @param header what the name is for
    /// @param name the name to start with, empty for none; the answer must differ from it
    /// @return the new name, empty if the user cancelled
    public static Optional<String> ask(final Window owner, final ThemeManager themes, final String header,
            final String name) {
        final var model = new NameViewModel(name);
        final var controller = new NameController(model);
        final DialogPane pane = Views.load(NameDialog.class, controller);
        pane.setHeaderText(header);
        final var dialog = new Dialog<String>();
        dialog.initOwner(owner);
        dialog.setTitle(Messages.get("app.title"));
        dialog.setDialogPane(pane);
        themes.install(pane);
        dialog.setResultConverter(button -> button == ButtonType.OK ? model.nameProperty().get() : null);
        Platform.runLater(controller::focus);
        return dialog.showAndWait();
    }
}
