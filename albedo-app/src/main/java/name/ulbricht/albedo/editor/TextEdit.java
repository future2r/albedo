package name.ulbricht.albedo.editor;

import java.util.List;
import java.util.Optional;

import jfx.incubator.scene.control.richtext.model.CodeTextModel;

/// A change of a whole text, reduced to the lines that differ; it is found in the background with
/// [#of(List, String)] and applied with [EditorView#apply(TextEdit)].
///
/// A small change replaces the differing lines as one edit that can be undone. A change of more than [#LARGE]
/// characters would keep the thread of the user interface busy for long, so its text is put into a new model in
/// the background instead, which the editor shows without undo history.
///
/// @param first the index of the first line that differs
/// @param last the index of the last old line that differs
/// @param replacement the new lines in place of the lines from `first` to `last`, joined with `\n`
/// @param model the whole new text, if the change is large
public record TextEdit(int first, int last, String replacement, Optional<CodeTextModel> model) {

    /// How many characters a change may have and still be applied as an edit that can be undone.
    public static final int LARGE = 1 << 20;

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
        if (replacement.length() > LARGE) {
            return Optional.of(new TextEdit(first, lines.size() - 1 - same, replacement,
                    Optional.of(EditorView.model(text))));
        }
        return Optional.of(new TextEdit(first, lines.size() - 1 - same, replacement, Optional.empty()));
    }
}
