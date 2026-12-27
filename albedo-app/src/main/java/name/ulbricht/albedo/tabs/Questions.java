package name.ulbricht.albedo.tabs;

import java.nio.charset.Charset;
import java.util.Optional;
import java.util.concurrent.CancellationException;
import java.util.function.BiConsumer;
import java.util.function.Function;
import java.util.function.Supplier;

import javafx.stage.Window;

import name.ulbricht.albedo.Errors;
import name.ulbricht.albedo.Messages;
import name.ulbricht.albedo.core.document.Document;
import name.ulbricht.albedo.core.io.UnmappableException;
import name.ulbricht.albedo.dialog.ConfirmDialog;
import name.ulbricht.albedo.dialog.EncodingDialog;
import name.ulbricht.albedo.dialog.ErrorDialog;
import name.ulbricht.albedo.dialog.UnmappableDialog;
import name.ulbricht.albedo.dialog.UnsavedChangesDialog;
import name.ulbricht.albedo.theme.ThemeManager;

/// What the user is asked and told about the open documents, in dialogs.
final class Questions {

    private final Supplier<Window> window;
    private final ThemeManager themes;
    // shows an error with its header and details
    private BiConsumer<String, String> errors;
    // asks what to do with the unsaved changes of a document, by its name
    private Function<String, UnsavedChangesDialog.Choice> unsaved;

    /// Creates the questions.
    ///
    /// @param window tells the window the dialogs belong to, `null` while there is none
    /// @param themes the theme manager, for the colours of the dialogs
    Questions(final Supplier<Window> window, final ThemeManager themes) {
        this.window = window;
        this.themes = themes;
        this.errors = (header, details) -> ErrorDialog.show(window.get(), themes, header, details);
        this.unsaved = name -> UnsavedChangesDialog.ask(window.get(), themes, name);
    }

    /// Answers for unsaved changes in place of a dialog, for tests.
    ///
    /// @param answers gives the answer for the name of a document
    void unsaved(final Function<String, UnsavedChangesDialog.Choice> answers) {
        this.unsaved = answers;
    }

    /// Shows errors in place of a dialog, for tests.
    ///
    /// @param target receives the header and the details of every error
    void errors(final BiConsumer<String, String> target) {
        this.errors = target;
    }

    /// Shows an error.
    void error(final String header, final String details) {
        this.errors.accept(header, details);
    }

    /// Shows an error; a task the user cancelled is no error.
    void failed(final String header, final Throwable error) {
        if (!(Errors.cause(error) instanceof CancellationException)) {
            error(header, Errors.details(error));
        }
    }

    /// Asks what to do with the unsaved changes of a document.
    UnsavedChangesDialog.Choice askUnsaved(final EditorTab tab) {
        return this.unsaved.apply(tab.name());
    }

    /// Asks whether an open document with unsaved changes may be closed, since another one is saved in its file.
    boolean mayReplace(final EditorTab tab) {
        return confirm(Messages.format("replace.open.header", tab.name()), Messages.get("replace.open.text"),
                Messages.get("replace.open.confirm"));
    }

    /// Asks whether the changes of a document may get lost when its file is read again.
    boolean mayReopen(final EditorTab tab) {
        return confirm(Messages.format("reopen.header", tab.name()), Messages.get("reopen.text"),
                Messages.get("reopen.confirm"));
    }

    /// Asks whether a document may be saved although its file does not get back all that was in it: bytes that were
    /// no characters, or line separators of more than one kind.
    boolean maySave(final EditorTab tab) {
        final var document = tab.document();
        return (!document.replacedBytes() || mayLoseBytes(tab.name(), document))
                && (!document.mixedSeparators() || mayUnifySeparators(tab.name(), document));
    }

    private boolean mayLoseBytes(final String name, final Document document) {
        return confirm(Messages.format("replaced.header", name),
                Messages.format("replaced.text", document.encoding().charset().name()),
                Messages.get("replaced.confirm"));
    }

    private boolean mayUnifySeparators(final String name, final Document document) {
        return confirm(Messages.format("mixed.header", name),
                Messages.format("mixed.text", document.lineSeparator().name()), Messages.get("mixed.confirm"));
    }

    private boolean confirm(final String header, final String text, final String action) {
        return ConfirmDialog.ask(this.window.get(), this.themes, header, text, action);
    }

    /// Asks for the charset to read the file of a document in.
    Optional<Charset> charsetToRead(final EditorTab tab) {
        return EncodingDialog.choose(this.window.get(), this.themes, Messages.get("encoding.reopen.title"),
                tab.document().encoding().charset(), false);
    }

    /// Asks for the charset to save a document in.
    Optional<Charset> charsetToSave(final EditorTab tab) {
        return EncodingDialog.choose(this.window.get(), this.themes, Messages.get("encoding.save.title"),
                tab.document().encoding().charset(), true);
    }

    /// Asks what to do with characters that the charset of a document cannot hold.
    ///
    /// @param escape names the action that escapes them, if the language of the document can do that
    UnmappableDialog.Answer askUnmappable(final EditorTab tab, final UnmappableException problem,
            final Optional<String> escape) {
        return UnmappableDialog.ask(this.window.get(), this.themes, tab.name(), problem, escape);
    }
}
