package name.ulbricht.albedo.dialog;

import java.util.List;
import java.util.Optional;

import javafx.scene.control.DialogPane;

import name.ulbricht.albedo.Views;
import name.ulbricht.albedo.dialog.SettingsDialog.Values;
import name.ulbricht.albedo.editor.EditorView;

/// Access for tests to dialogs whose parts are not public.
public final class DialogTesting {

    private DialogTesting() {
    }

    /// Loads the pane of the settings dialog without showing the dialog; the fonts are the chosen one only.
    ///
    /// @param current the values to show
    /// @param languages the languages whose formatter has options
    /// @param page the identifier of a language to show its options; empty for the settings of the editor
    /// @return the dialog pane
    public static DialogPane settings(final Values current, final List<SettingsDialog.LanguagePage> languages,
            final Optional<String> page) {
        final var font = EditorView.defaultFont();
        final var model = new SettingsViewModel(current, languages, font.getFamily(), font.getSize(),
                EditorView.defaultTabSize());
        return Views.load(SettingsDialog.class, new SettingsController(model, page));
    }
}
