package name.ulbricht.albedo.dialog;

import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;

import javafx.application.Platform;
import javafx.event.ActionEvent;
import javafx.scene.control.ButtonType;
import javafx.scene.control.Dialog;
import javafx.scene.control.DialogPane;
import javafx.stage.Window;

import name.ulbricht.albedo.Errors;
import name.ulbricht.albedo.Messages;
import name.ulbricht.albedo.Views;
import name.ulbricht.albedo.core.log.Log;
import name.ulbricht.albedo.core.settings.EditorSettings;
import name.ulbricht.albedo.core.task.TaskService;
import name.ulbricht.albedo.editor.EditorView;
import name.ulbricht.albedo.spi.FormatOption;
import name.ulbricht.albedo.spi.FormatSettings;
import name.ulbricht.albedo.theme.Theme;
import name.ulbricht.albedo.theme.ThemeManager;

/// The settings of Albedo: the font, the width of a tab, the indentation and the line separator of new files for
/// every editor, the theme, and the options of the formatter of every language. Apply and OK pass the values on, so
/// they take effect at once; Cancel keeps what was applied. The layout is `SettingsDialog.fxml`, the state the
/// [SettingsViewModel].
public final class SettingsDialog {

    private SettingsDialog() {
    }

    /// Shows the dialog and waits until it is closed.
    ///
    /// @param owner the window that owns the dialog
    /// @param themes the theme manager, for the colours of the dialog
    /// @param tasks finds the fonts to offer in the background
    /// @param current the values in use
    /// @param languages the languages whose formatter has options
    /// @param page the identifier of a language to show its options first; empty to show the settings of the editor
    /// @param apply takes the values the user applies, on the JavaFX thread
    public static void show(final Window owner, final ThemeManager themes, final TaskService tasks,
            final Values current, final List<LanguagePage> languages, final Optional<String> page,
            final Consumer<Values> apply) {
        final var font = EditorView.defaultFont();
        final var model = new SettingsViewModel(current, languages, font.getFamily(), font.getSize(),
                EditorView.defaultTabSize());
        final var controller = new SettingsController(model, page);
        final DialogPane pane = Views.load(SettingsDialog.class, controller);
        final var dialog = new Dialog<Void>();
        dialog.initOwner(owner);
        dialog.setTitle(Messages.get("settings.title"));
        dialog.setDialogPane(pane);
        themes.install(pane);
        final var applyButton = pane.lookupButton(ButtonType.APPLY);
        // what is typed into a number field counts before the field takes it
        applyButton.disableProperty().bind(model.dirtyProperty().or(model.typedProperty()).not());
        applyButton.addEventFilter(ActionEvent.ACTION, event -> {
            // the dialog stays open
            event.consume();
            controller.commit();
            apply.accept(model.apply());
        });
        dialog.setResultConverter(button -> {
            if (button == ButtonType.OK) {
                controller.commit();
                if (model.dirtyProperty().get()) {
                    apply.accept(model.apply());
                }
            }
            return null;
        });
        final var closed = new AtomicBoolean();
        tasks.submit(() -> Fonts.monospaced(closed::get)).thenAcceptAsync(model::fonts, Platform::runLater)
                .exceptionally(error -> {
                    // the dialog still offers the font chosen so far
                    Log.application().warning(Fonts.class.getName(), "The fonts could not be listed",
                            Errors.cause(error));
                    return null;
                });
        dialog.showAndWait();
        closed.set(true);
    }

    /// The values of the dialog.
    ///
    /// @param editor what the user chose for every editor
    /// @param theme the theme
    /// @param wrap whether long lines wrap
    /// @param whitespace whether spaces and tabs are drawn
    /// @param formats the values of the options of the formatter of each language, by its identifier
    public record Values(EditorSettings editor, Theme theme, boolean wrap, boolean whitespace,
            Map<String, FormatSettings> formats) {

        /// Checks and copies the values.
        ///
        /// @param editor what the user chose for every editor
        /// @param theme the theme
        /// @param wrap whether long lines wrap
        /// @param whitespace whether spaces and tabs are drawn
        /// @param formats the values of the options of the formatters
        public Values {
            Objects.requireNonNull(editor, "editor");
            Objects.requireNonNull(theme, "theme");
            formats = Map.copyOf(formats);
        }
    }

    /// A language whose formatter has options.
    ///
    /// @param id the identifier of the language
    /// @param name the name of the language
    /// @param options the options of its formatter
    /// @param current the values the user chose so far
    /// @param documentIndent `true` if the selected document has this language and the status bar or its
    ///     `.editorconfig` files prescribe its indentation, which then takes the place of an option for it
    public record LanguagePage(String id, String name, List<FormatOption<?>> options, FormatSettings current,
            boolean documentIndent) {

        /// Checks and copies the values.
        ///
        /// @param id the identifier of the language
        /// @param name the name of the language
        /// @param options the options of its formatter
        /// @param current the values the user chose so far
        /// @param documentIndent `true` if the status bar or the `.editorconfig` files prescribe the indentation of
        ///     the selected document, which has this language
        public LanguagePage {
            Objects.requireNonNull(id, "id");
            Objects.requireNonNull(name, "name");
            Objects.requireNonNull(current, "current");
            options = List.copyOf(options);
        }
    }
}
