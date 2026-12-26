package name.ulbricht.albedo.editor;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

import name.ulbricht.albedo.spi.Diagnostic;
import name.ulbricht.albedo.spi.Fix;
import name.ulbricht.albedo.spi.Severity;

/// A problem marked in one line of the editor, with a wavy line below its characters.
///
/// @param line the index of the line
/// @param start the index of the first marked character in the line
/// @param end the index after the last marked character; equal to `start` marks a position
/// @param severity how serious the problem is
/// @param message the description
/// @param fixes the corrections of the problem; they refer to the text that was checked
/// @param continued whether the problem starts in an earlier line and has a mark there, too
public record Mark(int line, int start, int end, Severity severity, String message, List<Fix> fixes,
        boolean continued) {

    /// How many marks an editor shows at most.
    public static final int MAX = 1000;

    /// Checks the values.
    ///
    /// @param line the index of the line
    /// @param start the index of the first marked character in the line
    /// @param end the index after the last marked character
    /// @param severity how serious the problem is
    /// @param message the description
    /// @param fixes the corrections of the problem
    /// @param continued whether the problem starts in an earlier line
    public Mark {
        fixes = List.copyOf(fixes);
    }

    /// Creates the mark of a problem in the line in which it starts.
    ///
    /// @param line the index of the line
    /// @param start the index of the first marked character in the line
    /// @param end the index after the last marked character; equal to `start` marks a position
    /// @param severity how serious the problem is
    /// @param message the description
    /// @param fixes the corrections of the problem
    public Mark(final int line, final int start, final int end, final Severity severity, final String message,
            final List<Fix> fixes) {
        this(line, start, end, severity, message, fixes, false);
    }

    /// Creates a mark of a problem without corrections.
    ///
    /// @param line the index of the line
    /// @param start the index of the first marked character in the line
    /// @param end the index after the last marked character; equal to `start` marks a position
    /// @param severity how serious the problem is
    /// @param message the description
    public Mark(final int line, final int start, final int end, final Severity severity, final String message) {
        this(line, start, end, severity, message, List.of());
    }

    /// Returns this mark in another line, with its characters and corrections.
    ///
    /// @param shift how many lines it moves down; negative to move up
    /// @return the moved mark
    public Mark moved(final int shift) {
        return new Mark(this.line + shift, this.start, this.end, this.severity, this.message, this.fixes,
                this.continued);
    }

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
    /// @return at most [#MAX] marks, ordered by line and start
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
                marks.add(new Mark(current, from, Math.max(from, to), diagnostic.severity(), diagnostic.message(),
                        diagnostic.fixes(), current > line));
                // a problem that ends with the line feed marks nothing in the next line
                if (stop <= currentStart + length + 1 || current == lines.size() - 1 || marks.size() >= MAX) {
                    break;
                }
                currentStart += length + 1;
                current++;
                from = 0;
            }
        }
        // a problem may start within another one that goes on in later lines
        marks.sort(Comparator.comparingInt(Mark::line).thenComparingInt(Mark::start));
        return List.copyOf(marks);
    }

    /// Returns one mark for each problem: the one in the line in which it starts.
    ///
    /// @param marks the marks
    /// @return the marks without those that continue a problem, in their order
    public static List<Mark> problems(final List<Mark> marks) {
        return marks.stream().filter(mark -> !mark.continued()).toList();
    }

    /// Returns the mark to go to from a selection: the next one after its start, or the one before it; after the
    /// last mark the first one follows, and before the first one the last.
    ///
    /// @param marks the marks, ordered by line and start
    /// @param line the line of the start of the selection
    /// @param column the column of the start of the selection
    /// @param collapsed `true` if nothing is selected, so a mark that starts at the caret is the next one
    /// @param back `true` for the mark before
    /// @return the mark, empty if there is none
    public static Optional<Mark> next(final List<Mark> marks, final int line, final int column,
            final boolean collapsed, final boolean back) {
        if (marks.isEmpty()) {
            return Optional.empty();
        }
        if (back) {
            return Optional.of(marks.reversed().stream().filter(mark -> compare(mark, line, column) < 0).findFirst()
                    .orElse(marks.getLast()));
        }
        return Optional.of(marks.stream().filter(mark -> {
            final var order = compare(mark, line, column);
            return order > 0 || order == 0 && collapsed && mark.end() > mark.start();
        }).findFirst().orElse(marks.getFirst()));
    }

    /// Returns the marks under a character, as their wavy lines show them: a mark of no characters marks the one
    /// after it, or the last one of the line.
    ///
    /// @param marks the marks of the line
    /// @param column the index of the character
    /// @param length the length of the line
    /// @return the marks of the character, in their order
    public static List<Mark> at(final List<Mark> marks, final int column, final int length) {
        if (length == 0) {
            return List.of();
        }
        return marks.stream().filter(mark -> {
            final var start = Math.min(mark.start(), length - 1);
            final var end = start + Math.max(1, Math.min(mark.end(), length) - start);
            return column >= start && column < end;
        }).toList();
    }

    /// Returns the corrections offered at the caret: those of the marks under the character after it or before it,
    /// otherwise those of every mark of the line.
    ///
    /// @param marks the marks of the line
    /// @param column the index of the character before which the caret stands
    /// @param length the length of the line
    /// @return the corrections, in the order of their marks, each once
    public static List<Fix> fixesAt(final List<Mark> marks, final int column, final int length) {
        var found = at(marks, column, length);
        if (found.isEmpty() && column > 0) {
            found = at(marks, column - 1, length);
        }
        if (found.isEmpty()) {
            found = marks;
        }
        return found.stream().flatMap(mark -> mark.fixes().stream()).distinct().toList();
    }

    private static int compare(final Mark mark, final int line, final int column) {
        return mark.line() != line ? Integer.compare(mark.line(), line) : Integer.compare(mark.start(), column);
    }
}
