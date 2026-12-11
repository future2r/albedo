package name.ulbricht.albedo.dialog;

import java.util.Locale;
import java.util.Optional;

import javafx.scene.control.Alert;
import javafx.scene.control.ButtonBar.ButtonData;
import javafx.scene.control.ButtonType;
import javafx.scene.control.Label;
import javafx.scene.layout.VBox;
import javafx.stage.Window;

import name.ulbricht.albedo.Messages;
import name.ulbricht.albedo.core.io.UnmappableException;
import name.ulbricht.albedo.core.text.Unmappable;
import name.ulbricht.albedo.theme.ThemeManager;

/// Lists the characters a charset cannot hold and asks whether to save them as substitutes, or, if the language of
/// the document has a way to, to escape them.
public final class UnmappableDialog {

    /// How many characters the dialog lists.
    static final int SHOWN = 10;

    /// What the user wants.
    public enum Answer {

        /// Save the characters as substitutes of the charset.
        SUBSTITUTE,

        /// Escape the characters in the way of the language, then save.
        ESCAPE,

        /// Do not save.
        CANCEL
    }

    private UnmappableDialog() {
    }

    /// Asks the user and waits for the answer.
    ///
    /// @param owner the window that owns the dialog
    /// @param themes the theme manager, for the colours of the dialog
    /// @param name the name of the document
    /// @param problem the charset and the characters it cannot hold
    /// @param escape the label of the button that escapes the characters, if the language has a way to
    /// @return the answer
    public static Answer ask(final Window owner, final ThemeManager themes, final String name,
            final UnmappableException problem, final Optional<String> escape) {
        final var replace = new ButtonType(Messages.get("unmappable.replace"), ButtonData.OK_DONE);
        final var escaping = escape.map(label -> new ButtonType(label, ButtonData.OTHER));
        final var alert = new Alert(Alert.AlertType.WARNING, "", replace, ButtonType.CANCEL);
        escaping.ifPresent(button -> alert.getButtonTypes().addFirst(button));
        alert.initOwner(owner);
        alert.setTitle(Messages.get("app.title"));
        alert.setHeaderText(Messages.format("unmappable.header", name, problem.charset().name()));
        final var list = new VBox();
        list.getStyleClass().add("unmappable-list");
        problem.characters().stream().limit(SHOWN).map(UnmappableDialog::describe).map(Label::new)
                .forEach(list.getChildren()::add);
        if (problem.characters().size() > SHOWN) {
            list.getChildren().add(new Label(Messages.get("unmappable.more")));
        }
        list.getChildren().add(new Label(Messages.get("unmappable.text")));
        alert.getDialogPane().setContent(list);
        themes.install(alert.getDialogPane());
        final var answer = alert.showAndWait();
        if (answer.filter(replace::equals).isPresent()) {
            return Answer.SUBSTITUTE;
        }
        return answer.isPresent() && answer.equals(escaping) ? Answer.ESCAPE : Answer.CANCEL;
    }

    /// Describes a character: its position, the character and its code point.
    ///
    /// @param character the character
    /// @return the description
    static String describe(final Unmappable character) {
        return Messages.format("unmappable.character", String.valueOf(character.line()),
                String.valueOf(character.column()), Character.toString(character.codePoint()),
                String.format(Locale.ROOT, "%04X", character.codePoint()));
    }
}
