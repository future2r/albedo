package name.ulbricht.albedo.editor;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import jfx.incubator.scene.control.richtext.model.CodeTextModel;

/// A change of a whole text, reduced to the lines that differ; it is found in the background with
/// [#of(List, String)] and applied with [EditorView#apply(TextEdit)].
///
/// A small change replaces the differing lines as one edit that can be undone. A change of more than [#LARGE]
/// characters or [#MANY] lines would keep the thread of the user interface busy for long, so its text is put into a
/// new model in the background instead, which the editor shows without undo history.
///
/// @param first the index of the first line that differs
/// @param last the index of the last old line that differs
/// @param replacement the new lines in place of the lines from `first` to `last`, joined with `\n`
/// @param model the whole new text, if the change is large
public record TextEdit(int first, int last, String replacement, Optional<CodeTextModel> model) {

    /// How many characters a change may have and still be applied as an edit that can be undone.
    public static final int LARGE = 1 << 20;

    /// How many lines a change may replace, or put in their place, and still be applied as an edit that can be undone.
    public static final int MANY = 100_000;

    /// Finds the lines in which a new text differs from the old one; it may be called on any thread and should be
    /// called in the background.
    ///
    /// @param lines the lines of the old text
    /// @param text the new text with `\n` as line separator
    /// @return the edit, empty if the texts are equal
    public static Optional<TextEdit> of(final List<String> lines, final String text) {
        final var updated = List.of(text.split("\n", -1));
        if (updated.equals(lines)) {
            return Optional.empty();
        }
        // at least one line on each side stays in the range, so the range is never empty
        final var shorter = Math.min(lines.size(), updated.size());
        var first = 0;
        while (first < shorter - 1 && lines.get(first).equals(updated.get(first))) {
            first++;
        }
        var same = 0;
        while (same < shorter - 1 - first
                && lines.get(lines.size() - 1 - same).equals(updated.get(updated.size() - 1 - same))) {
            same++;
        }
        final var replacement = String.join("\n", updated.subList(first, updated.size() - same));
        final var edit = new TextEdit(first, lines.size() - 1 - same, replacement, Optional.empty());
        return Optional.of(edit.isLarge(updated.size() - same - first) ? edit.with(text) : edit);
    }

    // tells whether the edit, which puts that many lines in place of the old ones, needs a new model
    private boolean isLarge(final int newLines) {
        return this.replacement.length() > LARGE || newLines > MANY || this.last - this.first + 1 > MANY;
    }

    private TextEdit with(final String text) {
        return new TextEdit(this.first, this.last, this.replacement, Optional.of(EditorView.model(text)));
    }

    /// Replaces some lines of a text by other lines; the range may be empty to insert lines, and so may the new
    /// lines to delete some. It may be called on any thread and should be called in the background for a large
    /// text.
    ///
    /// @param lines the lines of the text, at least one
    /// @param from the index of the first line to replace
    /// @param to the index after the last line to replace; equal to `from` to insert before that line
    /// @param newLines the lines to put in their place
    /// @return the edit, empty if nothing changes
    public static Optional<TextEdit> replace(final List<String> lines, final int from, final int to,
            final List<String> newLines) {
        if (from < 0 || to < from || to > lines.size() || lines.isEmpty()) {
            throw new IndexOutOfBoundsException("lines " + from + ".." + to + " of " + lines.size());
        }
        if (lines.subList(from, to).equals(newLines)) {
            return Optional.empty();
        }
        final var size = lines.size();
        final var inserted = String.join("\n", newLines);
        // a range of whole lines needs a line on one side of it, so its line separator goes with it
        final TextEdit edit;
        if (newLines.isEmpty()) {
            if (to < size) {
                edit = new TextEdit(from, to, lines.get(to), Optional.empty());
            } else if (from > 0) {
                edit = new TextEdit(from - 1, to - 1, lines.get(from - 1), Optional.empty());
            } else {
                edit = new TextEdit(0, size - 1, "", Optional.empty());
            }
        } else if (from == to) {
            edit = from < size ? new TextEdit(from, from, inserted + "\n" + lines.get(from), Optional.empty())
                    : new TextEdit(size - 1, size - 1, lines.get(size - 1) + "\n" + inserted, Optional.empty());
        } else {
            edit = new TextEdit(from, to - 1, inserted, Optional.empty());
        }
        if (!edit.isLarge(newLines.size())) {
            return Optional.of(edit);
        }
        final var updated = new ArrayList<String>(size - (to - from) + newLines.size());
        updated.addAll(lines.subList(0, from));
        updated.addAll(newLines);
        updated.addAll(lines.subList(to, size));
        return Optional.of(edit.with(String.join("\n", updated)));
    }
}
