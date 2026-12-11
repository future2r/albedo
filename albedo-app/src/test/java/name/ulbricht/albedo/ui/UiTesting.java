package name.ulbricht.albedo.ui;

import javafx.scene.control.DialogPane;

import name.ulbricht.albedo.core.language.LanguageRegistry;

/// Access for tests to parts of the user interface that are not public.
public final class UiTesting {

    private UiTesting() {
    }

    /// Loads the pane of the about dialog without showing the dialog.
    ///
    /// @param languages the languages to list
    /// @return the dialog pane
    public static DialogPane about(final LanguageRegistry languages) {
        return AboutDialog.pane(languages);
    }
}
