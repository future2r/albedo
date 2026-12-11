package name.ulbricht.albedo.ui;

import javafx.scene.control.ButtonType;
import javafx.scene.control.DialogPane;

import name.ulbricht.albedo.Messages;
import name.ulbricht.albedo.core.language.LanguageRegistry;

/// Access for tests to parts of the user interface that are not public.
public final class UiTesting {

    private UiTesting() {
    }

    /// Builds the pane of the about dialog without showing the dialog.
    ///
    /// @param languages the languages to list
    /// @return the dialog pane
    public static DialogPane about(final LanguageRegistry languages) {
        final var pane = new DialogPane();
        pane.setHeaderText(null);
        pane.setContent(AboutDialog.content(languages));
        pane.getButtonTypes().add(ButtonType.CLOSE);
        pane.setAccessibleText(Messages.get("about.title"));
        return pane;
    }
}
