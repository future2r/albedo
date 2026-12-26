package name.ulbricht.albedo.log;

import java.util.function.Consumer;

import javafx.scene.control.Dialog;
import javafx.scene.control.DialogPane;
import javafx.scene.input.Clipboard;
import javafx.scene.input.ClipboardContent;
import javafx.stage.Modality;
import javafx.stage.Stage;
import javafx.stage.Window;

import name.ulbricht.albedo.Messages;
import name.ulbricht.albedo.Views;
import name.ulbricht.albedo.theme.ThemeManager;

/// The window of the log. It stays open next to the main window, so the user sees what comes while they work. The
/// layout is `LogDialog.fxml`, the state the [LogViewModel].
public final class LogDialog {

    private final LogViewModel model;
    private final ThemeManager themes;
    // the window while it is open
    private Dialog<Void> dialog;

    /// Creates the window without showing it.
    ///
    /// @param model the view model
    /// @param themes the theme manager, for the colours of the window
    public LogDialog(final LogViewModel model, final ThemeManager themes) {
        this.model = model;
        this.themes = themes;
    }

    /// Shows the window, or brings it to the front if it is open.
    ///
    /// @param owner the window that owns it
    public void show(final Window owner) {
        if (this.dialog != null) {
            final var window = (Stage) this.dialog.getDialogPane().getScene().getWindow();
            window.setIconified(false);
            window.toFront();
            window.requestFocus();
            return;
        }
        final var created = new Dialog<Void>();
        created.initOwner(owner);
        created.initModality(Modality.NONE);
        created.setTitle(Messages.get("log.title"));
        created.setResizable(true);
        final var pane = pane(this.model, text -> {
            final var content = new ClipboardContent();
            content.putString(text);
            Clipboard.getSystemClipboard().setContent(content);
        });
        created.setDialogPane(pane);
        this.themes.install(pane);
        created.setOnHidden(_ -> {
            this.dialog = null;
            this.model.shown(false);
        });
        this.dialog = created;
        this.model.shown(true);
        created.show();
    }

    /// Loads the pane of the window.
    ///
    /// @param model the view model
    /// @param clipboard puts a text into the clipboard
    /// @return the dialog pane
    static DialogPane pane(final LogViewModel model, final Consumer<String> clipboard) {
        return Views.load(LogDialog.class, new LogController(model, clipboard));
    }
}
