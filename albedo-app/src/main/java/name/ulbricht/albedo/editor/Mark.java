package name.ulbricht.albedo.editor;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

import name.ulbricht.albedo.spi.Diagnostic;
import name.ulbricht.albedo.spi.Severity;

/// A problem marked in one line of the editor, with a wavy line below its characters.
///
/// @param line the index of the line
/// @param start the index of the first marked character in the line
/// @param end the index after the last marked character; equal to `start` marks a position
/// @param severity how serious the problem is
/// @param message the description
public record Mark(int line, int start, int end, Severity severity, String message) {

    /// How many marks an editor shows at most.
    public static final int MAX = 1000;

    /// Returns the style class of the wavy line.
    ///
    /// @return `mark-error` or `mark-warning`
    public String styleClass() {
        return "mark-" + this.severity.name().toLowerCase(Locale.ROOT);
    }

    /// Returns the marks of the problems in a text; a problem that spans lines is marked in each of them. It may
    /// be called on any thread.
    ///
    /// @param diagnostics the problems, in any order
    /// @param lines the lines of the text that was checked
    /// @return at most [#MAX] marks, ordered by line
    public static List<Mark> of(final List<Diagnostic> diagnostics, final List<String> lines) {
        // the lines are walked once from the top, so the problems must come in their order
        final var sorted = diagnostics.stream().sorted(Comparator.comparingInt(Diagnostic::offset)).toList();
        final var marks = new ArrayList<Mark>();
        var line = 0;
        var lineStart = 0;
        for (final var diagnostic : sorted) {
            if (marks.size() >= MAX) {
                break;
            }
            // the diagnostics are ordered, so the line of the next one is never above
            while (line < lines.size() - 1 && diagnostic.offset() > lineStart + lines.get(line).length()) {
                lineStart += lines.get(line).length() + 1;
                line++;
            }
            var current = line;
            var currentStart = lineStart;
            var from = Math.min(diagnostic.offset() - currentStart, lines.get(current).length());
            final var stop = diagnostic.offset() + diagnostic.length();
            while (true) {
                final var length = lines.get(current).length();
                final var to = Math.min(stop - currentStart, length);
                marks.add(new Mark(current, from, Math.max(from, to), diagnostic.severity(), diagnostic.message()));
                if (stop <= currentStart + length || current == lines.size() - 1 || marks.size() >= MAX) {
                    break;
                }
                currentStart += length + 1;
                current++;
                from = 0;
            }
        }
        return List.copyOf(marks);
    }
}
