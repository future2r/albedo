package name.ulbricht.albedo.dialog;

import java.util.List;
import java.util.Optional;
import java.util.function.UnaryOperator;

import javafx.scene.control.ButtonType;
import javafx.scene.control.Dialog;
import javafx.scene.control.DialogPane;
import javafx.scene.layout.GridPane;
import javafx.stage.Window;

import name.ulbricht.albedo.Messages;
import name.ulbricht.albedo.Views;
import name.ulbricht.albedo.spi.FormatOption;
import name.ulbricht.albedo.spi.FormatSettings;
import name.ulbricht.albedo.theme.ThemeManager;

/// Asks for the values of the options of a formatter: a check box for an option that is on or off, a number field
/// for a number. The layout is `FormatOptionsDialog.fxml`, the values are in the [FormatOptionsViewModel].
public final class FormatOptionsDialog {

    private FormatOptionsDialog() {
    }

    /// The loaded dialog: its pane, the fields of the options and how to read them.
    ///
    /// @param pane the dialog pane
    /// @param fields the fields, one row for each option
    /// @param values reads the values of the fields into settings
    record Form(DialogPane pane, GridPane fields, UnaryOperator<FormatSettings> values) {
    }

    /// Asks the user and waits for the answer.
    ///
    /// @param owner the window that owns the dialog
    /// @param themes the theme manager, for the colours of the dialog
    /// @param language the name of the language, for the title
    /// @param options the options of the formatter
    /// @param current the values so far
    /// @param indentPrescribed `true` if the user or an EditorConfig file prescribes the indentation of the document;
    ///     the dialog tells that it comes before an option for it
    /// @return the chosen values, empty if the user cancelled
    public static Optional<FormatSettings> choose(final Window owner, final ThemeManager themes, final String language,
            final List<FormatOption<?>> options, final FormatSettings current, final boolean indentPrescribed) {
        final var form = form(options, current, indentPrescribed);
        final var dialog = new Dialog<FormatSettings>();
        dialog.initOwner(owner);
        dialog.setTitle(Messages.format("formatOptions.title", language));
        dialog.setDialogPane(form.pane());
        dialog.setResultConverter(button -> button == ButtonType.OK ? form.values().apply(current) : null);
        themes.install(form.pane());
        return dialog.showAndWait();
    }

    /// Loads the dialog pane with the fields of options.
    ///
    /// @param options the options
    /// @param current the values to show
    /// @param indentPrescribed `true` to tell that the indentation of the document is prescribed
    /// @return the form
    static Form form(final List<FormatOption<?>> options, final FormatSettings current,
            final boolean indentPrescribed) {
        final var model = new FormatOptionsViewModel(options, current, indentPrescribed);
        final var controller = new FormatOptionsController(model);
        final DialogPane pane = Views.load(FormatOptionsDialog.class, controller);
        return new Form(pane, controller.fields(), settings -> {
            controller.commit();
            return model.apply(settings);
        });
    }
}
