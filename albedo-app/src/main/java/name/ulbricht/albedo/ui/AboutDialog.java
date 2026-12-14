package name.ulbricht.albedo.ui;

import java.util.concurrent.atomic.AtomicBoolean;

import javafx.scene.control.Dialog;
import javafx.scene.control.DialogPane;
import javafx.stage.Window;

import name.ulbricht.albedo.Messages;
import name.ulbricht.albedo.Views;
import name.ulbricht.albedo.core.language.LanguageRegistry;
import name.ulbricht.albedo.theme.ThemeManager;

/// The dialog "About Albedo": version, versions of Java and JavaFX, how many languages and plugins there are, and a
/// link to the dialog "Plugins". The layout is `AboutDialog.fxml`, the texts come from the [AboutViewModel].
final class AboutDialog {

    private AboutDialog() {
    }

    /// Shows the dialog and waits until it is closed. The link to the plugins closes it and then shows the plugins.
    ///
    /// @param owner the window that owns the dialog
    /// @param themes the theme manager, for the colours of the dialog
    /// @param languages the languages and plugins to count
    /// @param plugins shows the plugins, after the dialog is closed
    static void show(final Window owner, final ThemeManager themes, final LanguageRegistry languages,
            final Runnable plugins) {
        final var dialog = new Dialog<Void>();
        dialog.initOwner(owner);
        dialog.setTitle(Messages.get("about.title"));
        final var requested = new AtomicBoolean();
        final var pane = pane(languages, () -> {
            requested.set(true);
            dialog.close();
        });
        dialog.setDialogPane(pane);
        themes.install(pane);
        dialog.showAndWait();
        if (requested.get()) {
            plugins.run();
        }
    }

    /// Loads the pane of the dialog.
    ///
    /// @param languages the languages and plugins to count
    /// @param plugins what the link to the plugins does
    /// @return the dialog pane
    static DialogPane pane(final LanguageRegistry languages, final Runnable plugins) {
        return Views.load(AboutDialog.class, new AboutController(new AboutViewModel(languages), plugins));
    }
}
