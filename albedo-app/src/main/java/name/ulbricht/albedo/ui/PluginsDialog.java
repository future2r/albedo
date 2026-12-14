package name.ulbricht.albedo.ui;

import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.function.Consumer;

import javafx.scene.control.Dialog;
import javafx.scene.control.DialogPane;
import javafx.scene.input.Clipboard;
import javafx.scene.input.ClipboardContent;
import javafx.stage.Window;

import name.ulbricht.albedo.Messages;
import name.ulbricht.albedo.Views;
import name.ulbricht.albedo.core.language.Plugin;
import name.ulbricht.albedo.theme.ThemeManager;
import name.ulbricht.albedo.ui.PluginsViewModel.Filter;

/// The dialog "Plugins": every plugin Albedo found at its start with its state, the details of its languages, and a
/// switch to leave it out at the next start. The layout is `PluginsDialog.fxml`, the state the [PluginsViewModel].
final class PluginsDialog {

    private PluginsDialog() {
    }

    /// Shows the dialog and waits until it is closed; then passes on which plugins are switched off, if the user
    /// changed that.
    ///
    /// @param owner the window that owns the dialog
    /// @param themes the theme manager, for the colours of the dialog
    /// @param request what the dialog shows and where its changes go
    static void show(final Window owner, final ThemeManager themes, final Request request) {
        final var model = new PluginsViewModel(request.plugins(), request.disabled());
        model.filterProperty().set(request.filter());
        final var dialog = new Dialog<Void>();
        dialog.initOwner(owner);
        dialog.setTitle(Messages.get("plugins.title"));
        dialog.setResizable(true);
        final var pane = pane(model, request.openFolder());
        dialog.setDialogPane(pane);
        themes.install(pane);
        dialog.showAndWait();
        final var chosen = model.disabled();
        if (!chosen.equals(request.disabled())) {
            request.save().accept(chosen);
        }
    }

    /// Loads the pane of the dialog.
    ///
    /// @param model the view model
    /// @param openFolder opens the plugin folder; empty if there is none
    /// @return the dialog pane
    static DialogPane pane(final PluginsViewModel model, final Optional<Runnable> openFolder) {
        return Views.load(PluginsDialog.class, new PluginsController(model, openFolder, text -> {
            final var content = new ClipboardContent();
            content.putString(text);
            Clipboard.getSystemClipboard().setContent(content);
        }));
    }

    /// What the dialog shows and where its changes go.
    ///
    /// @param plugins the plugins Albedo found at its start
    /// @param disabled the file names of the plugins that are switched off, as stored
    /// @param filter which plugins are shown first
    /// @param openFolder opens the plugin folder; empty if there is none
    /// @param save takes the file names of the plugins to switch off, if they changed
    record Request(List<Plugin> plugins, Set<String> disabled, Filter filter, Optional<Runnable> openFolder,
            Consumer<Set<String>> save) {
    }
}
