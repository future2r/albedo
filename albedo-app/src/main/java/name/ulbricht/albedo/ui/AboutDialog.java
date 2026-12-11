package name.ulbricht.albedo.ui;

import javafx.scene.control.Dialog;
import javafx.scene.control.DialogPane;
import javafx.stage.Window;

import name.ulbricht.albedo.Messages;
import name.ulbricht.albedo.Views;
import name.ulbricht.albedo.core.language.LanguageRegistry;
import name.ulbricht.albedo.theme.ThemeManager;

/// The dialog "About Albedo": version, versions of Java and JavaFX, the languages with their extensions, module
/// name, version and plugin, and the plugins that were not loaded. The layout is `AboutDialog.fxml`, the texts come
/// from the [AboutViewModel].
final class AboutDialog {

    private AboutDialog() {
    }

    /// Shows the dialog and waits until it is closed.
    ///
    /// @param owner the window that owns the dialog
    /// @param themes the theme manager, for the colours of the dialog
    /// @param languages the languages to list
    static void show(final Window owner, final ThemeManager themes, final LanguageRegistry languages) {
        final var dialog = new Dialog<Void>();
        dialog.initOwner(owner);
        dialog.setTitle(Messages.get("about.title"));
        final var pane = pane(languages);
        dialog.setDialogPane(pane);
        themes.install(pane);
        dialog.showAndWait();
    }

    /// Loads the pane of the dialog.
    ///
    /// @param languages the languages to list
    /// @return the dialog pane
    static DialogPane pane(final LanguageRegistry languages) {
        return Views.load(AboutDialog.class, new AboutController(new AboutViewModel(languages)));
    }
}
