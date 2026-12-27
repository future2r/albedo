package name.ulbricht.albedo.editor;

import java.util.Optional;

import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyEvent;

import name.ulbricht.albedo.core.edit.AutoClose;
import name.ulbricht.albedo.core.edit.Indentation;
import name.ulbricht.albedo.spi.EditingRules;

import jfx.incubator.scene.control.richtext.CodeArea;
import jfx.incubator.scene.control.richtext.TextPos;

/// What typing does in an editor beyond the character itself: indentation, and brackets and quotes that are closed.
final class Typing {

    private final EditorView editor;
    private final CodeArea area;
    // whether brackets and quotes are closed as they are typed, and the partners inserted that follow the caret
    private boolean autoClose = true;
    private AutoClose.Closers closers = AutoClose.Closers.NONE;

    /// Creates the behaviour of an editor and listens to its keys.
    ///
    /// @param editor the editor
    Typing(final EditorView editor) {
        this.editor = editor;
        this.area = editor.area();
        this.area.addEventFilter(KeyEvent.KEY_PRESSED, this::keyPressed);
        this.area.addEventFilter(KeyEvent.KEY_TYPED, this::keyTyped);
    }

    /// Closes brackets and quotes as they are typed, or stops it.
    ///
    /// @param closing `true` to close them
    void autoClose(final boolean closing) {
        this.autoClose = closing;
        this.closers = AutoClose.Closers.NONE;
    }

    /// Breaks the line at the caret; the new line gets the indentation the language wants.
    void newLine() {
        final var selection = this.area.getSelection();
        if (selection == null) {
            return;
        }
        final var min = selection.getMin();
        final var max = selection.getMax();
        final var before = this.area.getPlainText(min.index()).substring(0, min.offset());
        final var after = this.area.getPlainText(max.index()).substring(max.offset());
        final var line = min.index();
        final var literal = this.editor.decorator()
                .filter(found -> found.literal(line, this.area.getPlainText(line))).isPresent();
        final var insertion = Indentation.newLine(before, after, () -> textBefore(line, before), rules(), literal);
        final var start = min.offset() - insertion.removed();
        this.area.replaceText(TextPos.ofLeading(min.index(), start), max, insertion.text());
        final var head = insertion.text().substring(0, insertion.caret());
        final var breaks = (int) head.chars().filter(character -> character == '\n').count();
        final var column = breaks == 0 ? start + head.length() : head.length() - head.lastIndexOf('\n') - 1;
        this.area.select(TextPos.ofLeading(min.index() + breaks, column));
    }

    // the text from the start to a place in a line, lines separated by \n
    private String textBefore(final int line, final String before) {
        final var text = new StringBuilder();
        for (var index = 0; index < line; index++) {
            text.append(this.area.getPlainText(index)).append('\n');
        }
        return text.append(before).toString();
    }

    private void keyPressed(final KeyEvent event) {
        if (!this.area.isEditable() || event.isControlDown() || event.isAltDown() || event.isMetaDown()
                || event.isShortcutDown()) {
            return;
        }
        if (event.getCode() == KeyCode.ENTER) {
            newLine();
            event.consume();
        } else if (event.getCode() == KeyCode.BACK_SPACE) {
            if (this.autoClose && deletePair()) {
                event.consume();
            }
        } else if (event.getCode() == KeyCode.TAB) {
            final var selection = this.area.getSelection();
            if (event.isShiftDown() || selection != null && selection.getMin().index() != selection.getMax().index()) {
                this.editor.indent(event.isShiftDown());
            } else if (selection != null) {
                final var min = selection.getMin();
                final var unit = rules().indent().unit();
                this.area.replaceText(min, selection.getMax(), unit);
                this.area.select(TextPos.ofLeading(min.index(), min.offset() + unit.length()));
            }
            event.consume();
        }
    }

    /// Typing completes what the language completes, closes brackets and quotes, types over the partners it
    /// inserted and encloses a selection; a closing bracket typed at the start of a line moves the line one level
    /// back.
    private void keyTyped(final KeyEvent event) {
        final var typed = event.getCharacter();
        final var selection = this.area.getSelection();
        if (!this.area.isEditable() || typed.length() != 1 || selection == null) {
            return;
        }
        final var character = typed.charAt(0);
        if (this.area.hasNonEmptySelection()) {
            final var partner = this.autoClose ? AutoClose.partner(character, rules()) : Optional.<Character>empty();
            partner.ifPresent(close -> {
                enclose(selection.getMin(), selection.getMax(), typed, String.valueOf(close));
                event.consume();
            });
            return;
        }
        final var caret = selection.getCaret();
        final var line = this.area.getPlainText(caret.index());
        final var before = line.substring(0, caret.offset());
        final var after = line.substring(caret.offset());
        if (this.autoClose && autoClose(caret, before, after, character)) {
            event.consume();
            return;
        }
        Indentation.closing(before, character, rules(), this.editor.tabSize()).ifPresent(start -> {
            this.area.replaceText(TextPos.ofLeading(caret.index(), 0), caret, start + typed);
            this.area.select(TextPos.ofLeading(caret.index(), start.length() + 1));
            event.consume();
        });
    }

    /// Completes what the language completes after a typed character, or closes, or types over a bracket or a
    /// quote.
    ///
    /// @return `true` if the character was handled
    private boolean autoClose(final TextPos caret, final String before, final String after, final char typed) {
        final var line = caret.index();
        final var completion = AutoClose.complete(this.area::getPlainText, line, before, after, typed, rules());
        if (completion.isPresent()) {
            final var text = completion.get().lineStart() + completion.get().text();
            this.area.replaceText(TextPos.ofLeading(line, 0), caret, text);
            this.area.select(TextPos.ofLeading(line, text.length()));
            this.closers = AutoClose.Closers.NONE;
            return true;
        }
        final var found = AutoClose.typed(before, after, typed, rules(), inCode(caret),
                this.closers.at(line, after));
        if (found.isEmpty()) {
            return false;
        }
        final var edit = found.get();
        if (edit.remove() != edit.text().length()) {
            this.area.replaceText(caret, TextPos.ofLeading(line, caret.offset() + edit.remove()), edit.text());
        }
        // a partner that is typed over stays as it is, so undo has nothing to take back
        this.area.select(TextPos.ofLeading(line, caret.offset() + edit.caret()));
        this.closers = edit.closersAfter(line, after);
        return true;
    }

    /// Backspace between an opening bracket or a quote and the partner the editor inserted for it deletes both.
    ///
    /// @return `true` if it did
    private boolean deletePair() {
        final var selection = this.area.getSelection();
        if (selection == null || this.area.hasNonEmptySelection()) {
            return false;
        }
        final var caret = selection.getCaret();
        final var line = this.area.getPlainText(caret.index());
        final var after = line.substring(caret.offset());
        final var inserted = this.closers.at(caret.index(), after);
        if (!AutoClose.deletesPair(line.substring(0, caret.offset()), after, rules(), inserted)) {
            return false;
        }
        this.area.replaceText(TextPos.ofLeading(caret.index(), caret.offset() - 1),
                TextPos.ofLeading(caret.index(), caret.offset() + 1), "");
        this.closers = new AutoClose.Closers(caret.index(), inserted.substring(1), this.closers.rest());
        return true;
    }

    /// Encloses the text between two positions and keeps it selected.
    private void enclose(final TextPos start, final TextPos end, final String open, final String close) {
        final var lines = this.editor.lines(new EditorView.LineRange(start.index(), end.index()));
        final var last = lines.size() - 1;
        lines.set(last, lines.get(last).substring(0, end.offset()));
        lines.set(0, lines.get(0).substring(start.offset()));
        this.area.replaceText(start, end, open + String.join("\n", lines) + close);
        final var shift = start.index() == end.index() ? open.length() : 0;
        this.area.select(TextPos.ofLeading(start.index(), start.offset() + open.length()),
                TextPos.ofLeading(end.index(), end.offset() + shift));
        this.closers = AutoClose.Closers.NONE;
    }

    /// Tells whether the caret stands in code: not inside a string or a comment.
    private boolean inCode(final TextPos caret) {
        final var line = caret.index();
        return this.editor.decorator()
                .map(found -> found.inCode(line, caret.offset(), this.area.getPlainText(line).length())).orElse(true);
    }

    private EditingRules rules() {
        return this.editor.editingRules();
    }
}
