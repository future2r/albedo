package name.ulbricht.albedo.dialog;

import java.util.Optional;

import javafx.application.Platform;
import javafx.beans.binding.Bindings;
import javafx.scene.control.ButtonType;
import javafx.scene.control.Dialog;
import javafx.scene.control.Label;
import javafx.scene.control.TextField;
import javafx.scene.layout.VBox;
import javafx.stage.Window;

import name.ulbricht.albedo.Messages;
import name.ulbricht.albedo.core.workspace.FileOperations;
import name.ulbricht.albedo.theme.ThemeManager;

/// Asks for the name of a file or folder; it accepts only names a file can have.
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
        final var field = new TextField(name);
        field.getStyleClass().add("name-field");
        final var hint = new Label(Messages.get("name.invalid"));
        hint.getStyleClass().add("name-hint");
        final var invalid = Bindings.createBooleanBinding(() -> !FileOperations.isValidName(field.getText()),
                field.textProperty());
        hint.visibleProperty().bind(invalid.and(field.textProperty().isNotEmpty()));

        final var dialog = new Dialog<String>();
        dialog.initOwner(owner);
        dialog.setTitle(Messages.get("app.title"));
        dialog.setHeaderText(header);
        final var pane = dialog.getDialogPane();
        pane.getButtonTypes().setAll(ButtonType.OK, ButtonType.CANCEL);
        pane.setContent(new VBox(6, new Label(Messages.get("name.label")), field, hint));
        pane.lookupButton(ButtonType.OK).disableProperty().bind(invalid.or(field.textProperty().isEqualTo(name)));
        themes.install(pane);
        dialog.setResultConverter(button -> button == ButtonType.OK ? field.getText() : null);
        Platform.runLater(() -> {
            field.requestFocus();
            field.selectRange(0, stem(name));
        });
        return dialog.showAndWait();
    }

    /// Returns the length of a name without its extension; a name that starts with its only dot has none.
    static int stem(final String name) {
        final var dot = name.lastIndexOf('.');
        return dot > 0 ? dot : name.length();
    }
}
