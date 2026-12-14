package name.ulbricht.albedo.lang.xml;

import java.util.ArrayDeque;
import java.util.Optional;
import java.util.function.IntFunction;

import name.ulbricht.albedo.spi.Completer;

/// Completes the end tag after `</`: the name of the element that is open at the caret and, unless one follows
/// already, the `>`; an end tag on a line of its own gets the indentation of the line of its start tag. It looks
/// back at most [#MAX_LINES] lines and completes nothing inside a comment, a CDATA section, an instruction or a tag.
final class EndTags implements Completer {

    /// How many lines before the caret are looked at for the open element.
    static final int MAX_LINES = 1000;

    // what was typed to start the completion
    private static final String TRIGGER = "</";

    @Override
    public Optional<Result> complete(final IntFunction<String> lines, final int line, final int column) {
        final var current = lines.apply(line);
        if (column < TRIGGER.length() || !current.startsWith(TRIGGER, column - TRIGGER.length())) {
            return Optional.empty();
        }
        final var text = new StringBuilder();
        for (var index = Math.max(0, line - MAX_LINES); index < line; index++) {
            text.append(lines.apply(index)).append('\n');
        }
        text.append(current, 0, column - TRIGGER.length());
        return openElement(text.toString()).map(open -> new Result(
                current.startsWith(">", column) ? open.name() : open.name() + ">", Optional.of(open.indentation())));
    }

    /// Returns the element that is open at the end of a text.
    private static Optional<Open> openElement(final String text) {
        final var open = new ArrayDeque<Open>();
        final var items = Markup.items(text);
        if (!items.isEmpty() && !complete(items.getLast().text(text), items.getLast().kind())) {
            return Optional.empty();
        }
        for (final var item : items) {
            switch (item.kind()) {
                case START -> {
                    final var name = name(text, item.start() + 1);
                    if (!name.isEmpty()) {
                        open.push(new Open(name, indentation(text, item.start())));
                    }
                }
                case END -> {
                    final var name = name(text, item.start() + 2);
                    // an element without its end tag ends with its parent
                    if (open.stream().anyMatch(element -> element.name().equals(name))) {
                        var closed = open.pop();
                        while (!closed.name().equals(name)) {
                            closed = open.pop();
                        }
                    }
                }
                default -> {
                    // text, comments and the rest open and close nothing
                }
            }
        }
        return Optional.ofNullable(open.peek());
    }

    /// Tells whether an item is complete, so the caret after it is in the content of an element.
    private static boolean complete(final String item, final Markup.Kind kind) {
        return switch (kind) {
            case TEXT -> true;
            case COMMENT -> item.length() >= "<!---->".length() && item.endsWith("-->");
            case CDATA -> item.endsWith("]]>");
            case INSTRUCTION -> item.length() >= "<??>".length() && item.endsWith("?>");
            default -> item.endsWith(">");
        };
    }

    private static String name(final String text, final int start) {
        return text.substring(start, Names.end(text, start));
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

    /// An open element.
    ///
    /// @param name its name
    /// @param indentation the indentation of the line of its start tag
    private record Open(String name, String indentation) {
    }
}
