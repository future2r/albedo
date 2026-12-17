package name.ulbricht.albedo.core.edit;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import name.ulbricht.albedo.spi.EditingRules;
import name.ulbricht.albedo.spi.EditingRules.BlockComment;

/// Comments lines out or in again, with the line comment of the language or else its block comment.
public final class Comments {

    private Comments() {
    }

    /// Toggles the comment of whole lines: lines that are all commented out are commented in again, otherwise they
    /// are commented out. Blank lines stay as they are.
    ///
    /// @param lines the lines
    /// @param rules the rules of the language
    /// @return the new lines, empty if the language has no comments
    public static Optional<List<String>> toggle(final List<String> lines, final EditingRules rules) {
        if (rules.lineComment().isPresent()) {
            return Optional.of(lineComments(lines, rules.lineComment().get()));
        }
        return rules.blockComment().map(comment -> blockComment(lines, comment));
    }

    private static List<String> lineComments(final List<String> lines, final String start) {
        final var filled = lines.stream().filter(line -> !line.isBlank()).toList();
        if (filled.isEmpty()) {
            return lines;
        }
        final var result = new ArrayList<String>(lines.size());
        if (filled.stream().allMatch(line -> line.startsWith(start, Indentation.indentation(line)))) {
            for (final var line : lines) {
                if (line.isBlank()) {
                    result.add(line);
                } else {
                    final var at = Indentation.indentation(line);
                    var end = at + start.length();
                    if (end < line.length() && line.charAt(end) == ' ') {
                        end++;
                    }
                    result.add(line.substring(0, at) + line.substring(end));
                }
            }
            return result;
        }
        // at the smallest indentation, so the comment starts line up
        final var column = filled.stream().mapToInt(Indentation::indentation).min().orElse(0);
        for (final var line : lines) {
            result.add(line.isBlank() ? line : line.substring(0, column) + start + " " + line.substring(column));
        }
        return result;
    }

    private static List<String> blockComment(final List<String> lines, final BlockComment comment) {
        var first = 0;
        while (first < lines.size() && lines.get(first).isBlank()) {
            first++;
        }
        if (first == lines.size()) {
            return lines;
        }
        var last = lines.size() - 1;
        while (lines.get(last).isBlank()) {
            last--;
        }
        final var result = new ArrayList<>(lines);
        final var head = lines.get(first);
        final var tail = lines.get(last).stripTrailing();
        final var at = Indentation.indentation(head);
        // one comment from the first filled line to the last, not two that happen to start and end there
        final var enclosed = String.join("\n", lines.subList(first, last + 1)).stripTrailing();
        final var commented = head.startsWith(comment.open(), at)
                && enclosed.indexOf(comment.close(), at + comment.open().length())
                        == enclosed.length() - comment.close().length();
        if (commented) {
            var end = at + comment.open().length();
            if (end < head.length() && head.charAt(end) == ' ') {
                end++;
            }
            result.set(first, head.substring(0, at) + head.substring(end));
            final var changedTail = first == last ? result.get(first).stripTrailing() : tail;
            var cut = changedTail.length() - comment.close().length();
            if (cut > 0 && changedTail.charAt(cut - 1) == ' ') {
                cut--;
            }
            result.set(last, changedTail.substring(0, cut));
        } else {
            result.set(first, head.substring(0, at) + comment.open() + " " + head.substring(at));
            result.set(last, result.get(last).stripTrailing() + " " + comment.close());
        }
        return result;
    }
}
