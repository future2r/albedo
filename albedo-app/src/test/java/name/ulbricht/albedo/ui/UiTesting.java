package name.ulbricht.albedo.ui;

import java.util.Set;

import javafx.scene.control.DialogPane;

import name.ulbricht.albedo.core.language.LanguageRegistry;

/// Access for tests to parts of the user interface that are not public.
public final class UiTesting {

    private UiTesting() {
    }

    /// Loads the pane of the about dialog without showing the dialog.
    ///
    /// @param languages the languages and plugins to count
    /// @return the dialog pane
    public static DialogPane about(final LanguageRegistry languages) {
        return AboutDialog.pane(languages, () -> { });
    }

    /// Loads the pane of the plugins dialog without showing the dialog.
    ///
    /// @param languages the plugins to list
    /// @param disabled the file names of the plugins that are switched off, as stored
    /// @return the dialog pane
    public static DialogPane plugins(final LanguageRegistry languages, final Set<String> disabled) {
        return PluginsDialog.pane(new PluginsViewModel(languages.plugins(), disabled),
                languages.pluginFolder().map(_ -> (Runnable) () -> { }));
    }
}
