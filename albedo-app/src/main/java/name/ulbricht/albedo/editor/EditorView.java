package name.ulbricht.albedo.editor;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CopyOnWriteArrayList;

import javafx.beans.property.ReadOnlyBooleanProperty;
import javafx.beans.property.ReadOnlyBooleanWrapper;

import name.ulbricht.albedo.core.task.TaskService;
import name.ulbricht.albedo.spi.Highlighter;

import jfx.incubator.scene.control.richtext.CodeArea;
import jfx.incubator.scene.control.richtext.LineEnding;
import jfx.incubator.scene.control.richtext.TextPos;
import jfx.incubator.scene.control.richtext.model.CodeTextModel;
import jfx.incubator.scene.control.richtext.model.StyledTextModel;

/// The editor of one document: a [CodeArea] with line numbers and the current line highlighted.
///
/// It counts the edits of the text and knows the count at which the text was last loaded or saved, so it can
/// tell whether the text was modified since. The text of a file is put into a model in the background (see
/// [#model(String)]); the editor only switches to it, so a large file does not stop the user interface.
public final class EditorView {

    // how many characters are added to a model at once, rounded up to the end of a line
    private static final int CHUNK = 1 << 20;

    private final CodeArea area = new CodeArea();
    private final ReadOnlyBooleanWrapper modified = new ReadOnlyBooleanWrapper(this, "modified");
    private final StyledTextModel.Listener edits = change -> {
        if (change.isEdit()) {
            this.version++;
            this.modified.set(this.version != this.savedVersion);
            this.editListeners.forEach(Runnable::run);
        }
    };
    private final List<Runnable> editListeners = new CopyOnWriteArrayList<>();
    private Optional<Highlighter> highlighter = Optional.empty();
    private long version;
    private long savedVersion;

    /// Creates an empty editor.
    public EditorView() {
        this.area.getStyleClass().add("editor");
        this.area.setLineEnding(LineEnding.LF);
        this.area.setLineNumbersEnabled(true);
        this.area.setHighlightCurrentParagraph(true);
        // without a caret position an empty editor shows no caret and ignores typing
        this.area.select(TextPos.ZERO);
        this.area.getModel().addListener(this.edits);
        this.area.modelProperty().subscribe((previous, model) -> {
            if (previous != null) {
                previous.removeListener(this.edits);
            }
            if (model != null) {
                model.addListener(this.edits);
            }
        });
    }

    /// Returns the control.
    ///
    /// @return the code area
    public CodeArea area() {
        return this.area;
    }

    /// Creates the model of a text, for [#load(CodeTextModel)]; it may be called on any thread, and a large text
    /// should be put into its model in the background. The text is added in pieces of whole lines; inside a task
    /// this reports the progress and stops when the task was cancelled.
    ///
    /// @param text the text with `\n` as line separator
    /// @return the model with the text
    public static CodeTextModel model(final String text) {
        final var model = new CodeTextModel();
        // the model, not the area, keeps the line ending that its text uses
        model.setLineEnding(LineEnding.LF);
        var start = 0;
        while (start < text.length()) {
            final var newLine = text.indexOf('\n', Math.min(start + CHUNK, text.length()) - 1);
            final var end = newLine < 0 ? text.length() : newLine + 1;
            model.insertText(model.getDocumentEnd(), text.substring(start, end));
            start = end;
            TaskService.progress(start, text.length());
            TaskService.checkCancelled();
        }
        return model;
    }

    /// Replaces the text by the text of a file, without undo history and without a modification.
    ///
    /// @param text the text with `\n` as line separator
    public void load(final String text) {
        load(model(text));
    }

    /// Shows the model with the text of a file, without undo history and without a modification.
    ///
    /// @param model the model, created with [#model(String)] and not shown in another editor
    public void load(final CodeTextModel model) {
        this.area.setModel(model);
        decorate(model);
        this.area.clearUndoRedo();
        this.area.select(TextPos.ZERO);
        saved(this.version);
    }

    /// Shows the text of the file again, when it differs from the text in the editor: after saving with
    /// substitutes or after the file was changed on the disk. The caret stays in its line, the text counts as
    /// saved and the undo history starts anew.
    ///
    /// @param text the text of the file with `\n` as line separator
    public void showFile(final String text) {
        showFile(model(text));
    }

    /// Shows the model with the text of the file again, like [#showFile(String)].
    ///
    /// @param model the model, created with [#model(String)] and not shown in another editor
    public void showFile(final CodeTextModel model) {
        final var caret = this.area.getCaretPosition();
        load(model);
        if (caret != null && caret.index() < this.area.getParagraphCount()) {
            final var line = caret.index();
            this.area.select(TextPos.ofLeading(line, Math.min(caret.offset(), this.area.getPlainText(line).length())));
        }
    }

    /// Returns the text.
    ///
    /// @return the text with `\n` as line separator
    public String text() {
        return this.area.getText();
    }

    /// Returns the lines of the text, quickly enough for a large text on the thread of the user interface: the
    /// model keeps every line as a string, so they are only collected, not joined.
    ///
    /// @return the lines; joined with `\n` they give [#text()]
    public List<String> lines() {
        final var model = this.area.getModel();
        final var lines = new ArrayList<String>(model.size());
        for (var i = 0; i < model.size(); i++) {
            lines.add(model.getPlainText(i));
        }
        return lines;
    }

    /// Returns the number of edits so far; pass it to [#saved(long)] when the text of that moment was saved.
    ///
    /// @return the number of edits
    public long version() {
        return this.version;
    }

    /// Colours the text with the highlighter of a language, or shows it plain.
    ///
    /// @param newHighlighter the highlighter, or empty for plain text
    public void highlighter(final Optional<Highlighter> newHighlighter) {
        this.highlighter = newHighlighter;
        decorate((CodeTextModel) this.area.getModel());
    }

    /// Returns the start of the text, for a language to rate it; quick also for a large text.
    ///
    /// @param length how many characters at most
    /// @return the first characters, with `\n` as line separator
    public String head(final int length) {
        final var model = this.area.getModel();
        final var head = new StringBuilder();
        for (var i = 0; i < model.size() && head.length() < length; i++) {
            if (i > 0) {
                head.append('\n');
            }
            head.append(model.getPlainText(i));
        }
        head.setLength(Math.min(head.length(), length));
        return head.toString();
    }

    /// Adds a listener that is called after every edit of the text, on the thread of the user interface.
    ///
    /// @param listener the listener
    public void addEditListener(final Runnable listener) {
        this.editListeners.add(listener);
    }

    /// Marks the text as modified although the text itself did not change, for example after a new line
    /// separator was chosen.
    public void markModified() {
        this.version++;
        this.modified.set(true);
    }

    /// Records that the text was saved as it was at the given number of edits.
    ///
    /// @param savedAt the number of edits when the saved text was taken
    public void saved(final long savedAt) {
        this.savedVersion = savedAt;
        this.modified.set(this.version != this.savedVersion);
    }

    private void decorate(final CodeTextModel model) {
        model.setDecorator(this.highlighter.map(known -> new HighlightDecorator(known, model)).orElse(null));
    }

    /// Tells whether the text was changed since it was loaded or saved.
    ///
    /// @return the property
    public ReadOnlyBooleanProperty modifiedProperty() {
        return this.modified.getReadOnlyProperty();
    }

    /// Tells whether the text was changed since it was loaded or saved.
    ///
    /// @return `true` if the text was changed
    public boolean isModified() {
        return this.modified.get();
    }
}
