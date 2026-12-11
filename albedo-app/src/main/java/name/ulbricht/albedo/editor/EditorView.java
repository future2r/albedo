package name.ulbricht.albedo.editor;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CopyOnWriteArrayList;

import javafx.beans.property.ReadOnlyBooleanProperty;
import javafx.beans.property.ReadOnlyBooleanWrapper;
import javafx.beans.property.ReadOnlyObjectProperty;
import javafx.beans.property.ReadOnlyObjectWrapper;

import name.ulbricht.albedo.core.task.TaskService;
import name.ulbricht.albedo.spi.Highlighter;

import jfx.incubator.scene.control.richtext.CodeArea;
import jfx.incubator.scene.control.richtext.LineEnding;
import jfx.incubator.scene.control.richtext.TextPos;
import jfx.incubator.scene.control.richtext.model.CodeTextModel;
import jfx.incubator.scene.control.richtext.model.ContentChange;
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
            shiftMarks(change);
            this.editListeners.forEach(Runnable::run);
        }
    };
    private final List<Runnable> editListeners = new CopyOnWriteArrayList<>();
    private Optional<Highlighter> highlighter = Optional.empty();
    private final ReadOnlyObjectWrapper<List<Mark>> marks = new ReadOnlyObjectWrapper<>(this, "marks", List.of());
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
        this.marks.set(List.of());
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

    /// Marks problems in the text, replacing the marks before.
    ///
    /// @param newMarks the marks, ordered by line, of the text as it is now
    public void marks(final List<Mark> newMarks) {
        final var old = this.marks.get();
        this.marks.set(List.copyOf(newMarks));
        repaint(old);
        repaint(newMarks);
    }

    /// Returns the problems marked in the text; they move with the lines when the text is edited, and the marks
    /// of an edited line are removed until the text is checked again.
    ///
    /// @return the property; the marks are ordered by line
    public ReadOnlyObjectProperty<List<Mark>> marksProperty() {
        return this.marks.getReadOnlyProperty();
    }

    /// Moves the caret to a line and a column and shows them.
    ///
    /// @param line the index of the line
    /// @param column the index of the character in the line
    public void moveTo(final int line, final int column) {
        final var index = Math.clamp(line, 0, this.area.getParagraphCount() - 1);
        this.area.select(TextPos.ofLeading(index, Math.clamp(column, 0, this.area.getPlainText(index).length())));
        this.area.requestFocus();
    }

    /// Applies a change of the text that was found with [TextEdit#of(List, String)] for the text as it is now; the
    /// caret stays in its line. A small change is one edit that can be undone; a large one shows the new model and
    /// starts the undo history anew.
    ///
    /// @param edit the change
    public void apply(final TextEdit edit) {
        final var caret = this.area.getCaretPosition();
        if (edit.model().isPresent()) {
            final var model = edit.model().get();
            this.area.setModel(model);
            this.marks.set(List.of());
            decorate(model);
            this.area.clearUndoRedo();
            markModified();
            this.editListeners.forEach(Runnable::run);
        } else {
            final var end = TextPos.ofLeading(edit.last(), this.area.getPlainText(edit.last()).length());
            this.area.replaceText(TextPos.ofLeading(edit.first(), 0), end, edit.replacement());
        }
        moveTo(caret == null ? 0 : caret.index(), caret == null ? 0 : caret.offset());
    }

    private void decorate(final CodeTextModel model) {
        model.setDecorator(new HighlightDecorator(this.highlighter, model, this::marksOf));
    }

    /// Returns the marks of one line, for the decorator.
    private List<Mark> marksOf(final int line) {
        final var all = this.marks.get();
        if (all.isEmpty()) {
            return List.of();
        }
        return all.stream().filter(mark -> mark.line() == line).toList();
    }

    /// Moves the marks below an edit with their lines and removes the marks of the edited lines.
    private void shiftMarks(final ContentChange change) {
        final var old = this.marks.get();
        if (old.isEmpty()) {
            return;
        }
        final var first = change.getStart().index();
        final var last = change.getEnd().index();
        final var shift = change.getLinesAdded() - (last - first);
        final var moved = new ArrayList<Mark>(old.size());
        for (final var mark : old) {
            if (mark.line() < first) {
                moved.add(mark);
            } else if (mark.line() > last) {
                moved.add(new Mark(mark.line() + shift, mark.start(), mark.end(), mark.severity(), mark.message()));
            }
        }
        if (moved.size() != old.size() || shift != 0) {
            this.marks.set(List.copyOf(moved));
        }
    }

    /// Shows the lines of some marks again.
    private void repaint(final List<Mark> changed) {
        if (changed.isEmpty()) {
            return;
        }
        final var model = (CodeTextModel) this.area.getModel();
        final var size = model.size();
        final var from = Math.min(changed.getFirst().line(), size - 1);
        final var to = changed.getLast().line() + 1;
        model.fireStyleChangeEvent(TextPos.ofLeading(from, 0),
                to < size ? TextPos.ofLeading(to, 0) : model.getDocumentEnd());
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
