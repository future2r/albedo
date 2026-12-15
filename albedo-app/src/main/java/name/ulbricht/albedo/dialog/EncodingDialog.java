package name.ulbricht.albedo.dialog;

import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.TreeMap;

import javafx.scene.control.ChoiceDialog;
import javafx.stage.Window;

import name.ulbricht.albedo.Messages;
import name.ulbricht.albedo.theme.ThemeManager;

/// Asks for a charset: the common ones first, then every charset the runtime knows.
public final class EncodingDialog {

    private static final List<String> COMMON = List.of("UTF-8", "UTF-16LE", "UTF-16BE", "UTF-32LE", "UTF-32BE",
            "windows-1252", "ISO-8859-1", "ISO-8859-15", "US-ASCII");

    private EncodingDialog() {
    }

    /// Asks the user and waits for the answer.
    ///
    /// @param owner the window that owns the dialog
    /// @param themes the theme manager, for the colours of the dialog
    /// @param title the title, which tells what happens with the charset
    /// @param current the charset to preselect; UTF-8 takes its place if it is left out
    /// @param forWriting whether the charset is for writing; some charsets can only be read and are left out then
    /// @return the chosen charset, empty if the user cancelled
    public static Optional<Charset> choose(final Window owner, final ThemeManager themes, final String title,
            final Charset current, final boolean forWriting) {
        final var selected = forWriting && !current.canEncode() ? StandardCharsets.UTF_8 : current;
        final var dialog = new ChoiceDialog<>(selected.name(), names(forWriting));
        dialog.initOwner(owner);
        dialog.setTitle(title);
        dialog.setHeaderText(null);
        dialog.setContentText(Messages.get("encoding.label"));
        themes.install(dialog.getDialogPane());
        return dialog.showAndWait().map(Charset::forName);
    }

    /// Returns the names of the charsets in the order of the dialog.
    ///
    /// @param forWriting whether to leave out the charsets that can only be read
    /// @return the common charsets the runtime knows, then all others in alphabetical order
    static List<String> names(final boolean forWriting) {
        final var available = new TreeMap<>(Charset.availableCharsets());
        available.values().removeIf(charset -> forWriting && !charset.canEncode());
        final var names = new LinkedHashSet<String>();
        COMMON.stream().filter(available::containsKey).forEach(names::add);
        names.add(StandardCharsets.UTF_8.name());
        names.addAll(available.keySet());
        return new ArrayList<>(names);
    }
}
