package name.ulbricht.albedo.dialog;

import javafx.scene.control.Alert;
import javafx.scene.control.ButtonBar.ButtonData;
import javafx.scene.control.ButtonType;
import javafx.stage.Window;

import name.ulbricht.albedo.Messages;
import name.ulbricht.albedo.theme.ThemeManager;

/// Asks what to do with the unsaved changes of a document that is about to be closed.
public final class UnsavedChangesDialog {

    /// The answers.
    public enum Choice {

        /// Save the document, then close it.
        SAVE,

        /// Close the document without saving.
        DISCARD,

        /// Keep the document open.
        CANCEL
    }

    private UnsavedChangesDialog() {
    }

    /// Asks the user and waits for the answer.
    ///
    /// @param owner the window that owns the dialog
    /// @param themes the theme manager, for the colours of the dialog
    /// @param name the name of the document
    /// @return the answer; closing the dialog counts as [Choice#CANCEL]
    public static Choice ask(final Window owner, final ThemeManager themes, final String name) {
        final var save = new ButtonType(Messages.get("unsaved.save"), ButtonData.YES);
        final var discard = new ButtonType(Messages.get("unsaved.discard"), ButtonData.NO);
        final var alert = new Alert(Alert.AlertType.WARNING, Messages.get("unsaved.text"), save, discard,
                ButtonType.CANCEL);
        alert.initOwner(owner);
        alert.setTitle(Messages.get("app.title"));
        alert.setHeaderText(Messages.format("unsaved.header", name));
        themes.install(alert.getDialogPane());
        final var answer = alert.showAndWait().orElse(ButtonType.CANCEL);
        if (answer == save) {
            return Choice.SAVE;
        }
        return answer == discard ? Choice.DISCARD : Choice.CANCEL;
    }
}
