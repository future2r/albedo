package name.ulbricht.albedo.lang.html;

import java.util.Optional;
import java.util.function.IntFunction;

import name.ulbricht.albedo.spi.Completer;

/// Completes the end tag after `</`: the name of the element that is open at the caret, as its start tag writes it,
/// and, unless one follows already, the `>`; an end tag on a line of its own gets the indentation of the line of its
/// start tag. Void elements are never open, and an element that may leave out its end tag is open until the next
/// element ends it. It looks back at most [#MAX_LINES] lines and completes nothing inside a comment, a tag or the
/// document type, nor before a name, which the end tag has already.
final class EndTags implements Completer {

    /// How many lines before the caret are looked at for the open element.
    static final int MAX_LINES = 1000;

    // what was typed to start the completion
    private static final String TRIGGER = "</";

    @Override
    public Optional<Result> complete(final IntFunction<String> lines, final int line, final int column) {
        final var current = lines.apply(line);
        if (column < TRIGGER.length() || !current.startsWith(TRIGGER, column - TRIGGER.length())
                || column < current.length() && Markup.isLetter(current.charAt(column))) {
            return Optional.empty();
        }
        final var text = new StringBuilder();
        for (var index = Math.max(0, line - MAX_LINES); index < line; index++) {
            text.append(lines.apply(index)).append('\n');
        }
        text.append(current, 0, column - TRIGGER.length());
        final var before = text.toString();
        final var tree = Tree.of(before);
        if (!tree.items().isEmpty() && !tree.items().getLast().ended() || tree.open().isEmpty()) {
            return Optional.empty();
        }
        final var open = tree.open().getLast().startTag();
        final var name = open.name();
        return Optional.of(new Result(current.startsWith(">", column) ? name : name + ">",
                Optional.of(indentation(before, open.start()))));
    }

    /// Returns the spaces and tabs at the start of the line that holds an index.
    private static String indentation(final String text, final int index) {
        final var start = text.lastIndexOf('\n', index - 1) + 1;
        var end = start;
        while (end < index && (text.charAt(end) == ' ' || text.charAt(end) == '\t')) {
            end++;
        }
        return text.substring(start, end);
    }
}
