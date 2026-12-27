package name.ulbricht.albedo.lang.json;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.regex.Pattern;

import name.ulbricht.albedo.spi.FormatException;
import name.ulbricht.albedo.spi.Severity;

/// Finds the path of the member or element at a position of a JSON text, such as `$.servers[2].name`.
///
/// The root is `$`; a name that looks like an identifier follows a dot, any other name stands in brackets and single
/// quotes, as in `$['two words']`, and an index of an array stands in brackets. On a name or a value, also right
/// before its first character, the path leads to its member or element; between them, or after a bracket, it leads to
/// the object or array around. Only the text before the position matters: an error there ends the search, an error
/// after it does not.
final class JsonPath {

    private static final Pattern IDENTIFIER = Pattern.compile("[A-Za-z_][A-Za-z0-9_]*");

    private JsonPath() {
    }

    /// An object or an array that holds the position, and where in it the position is.
    private static final class Frame {

        private final boolean object;
        // the name of the member of an object, or null between members
        private String name;
        // the index of the element of an array
        private int index;
        // whether an element of an array has started since the last comma
        private boolean element;

        Frame(final boolean object) {
            this.object = object;
        }
    }

    /// Returns the path at a position.
    ///
    /// @param text the text
    /// @param comments whether comments are allowed
    /// @param caret the index of the position
    /// @return the path
    /// @throws FormatException if the text has an error before the position
    static String at(final String text, final boolean comments, final int caret) throws FormatException {
        final var error = Parser.check(text, comments).stream()
                .filter(problem -> problem.severity() == Severity.ERROR && problem.offset() < caret).findFirst();
        if (error.isPresent()) {
            throw new FormatException(error.get().message(), error.get().offset());
        }
        final Deque<Frame> frames = new ArrayDeque<>();
        final var lexer = new Lexer(text, false);
        while (lexer.hasNext()) {
            final var lexeme = lexer.next();
            if (lexeme.start() > caret) {
                break;
            }
            if (lexeme.kind().comment()) {
                continue;
            }
            final var frame = frames.peekLast();
            if (lexeme.start() == caret) {
                // a name or a value that starts at the position holds it; a container is not entered yet
                atStart(text, lexeme, frame);
                break;
            }
            switch (lexeme.kind()) {
                case OPEN_OBJECT, OPEN_ARRAY -> {
                    started(frame);
                    frames.addLast(new Frame(lexeme.kind() == Lexeme.Kind.OPEN_OBJECT));
                }
                case CLOSE_OBJECT, CLOSE_ARRAY -> frames.removeLast();
                case COMMA -> {
                    frame.name = null;
                    frame.index++;
                    frame.element = false;
                }
                case STRING -> {
                    if (frame != null && frame.object && frame.name == null) {
                        frame.name = Strings.decode(lexeme.text(text));
                    } else {
                        started(frame);
                    }
                }
                default -> started(frame);
            }
        }
        return written(frames);
    }

    private static String written(final Deque<Frame> frames) {
        final var path = new StringBuilder("$");
        for (final var frame : frames) {
            if (frame.object && frame.name != null) {
                path.append(segment(frame.name));
            } else if (!frame.object && frame.element) {
                path.append('[').append(frame.index).append(']');
            }
        }
        return path.toString();
    }

    // a lexeme starts at the position: a name or a value counts, but not a comma or a bracket that ends a container
    private static void atStart(final String text, final Lexeme lexeme, final Frame frame) {
        switch (lexeme.kind()) {
            case COMMA, COLON, CLOSE_OBJECT, CLOSE_ARRAY -> {
                // the position is still before it
            }
            case STRING -> {
                if (frame != null && frame.object && frame.name == null) {
                    frame.name = Strings.decode(lexeme.text(text));
                } else {
                    started(frame);
                }
            }
            default -> started(frame);
        }
    }

    // a value starts in an array
    private static void started(final Frame frame) {
        if (frame != null && !frame.object) {
            frame.element = true;
        }
    }

    /// Returns how a name of a member continues a path: after a dot or in brackets and quotes.
    ///
    /// @param name the name
    /// @return the part of the path, such as `.name` or `['two words']`
    static String segment(final String name) {
        if (IDENTIFIER.matcher(name).matches()) {
            return "." + name;
        }
        return "['" + name.replace("\\", "\\\\").replace("'", "\\'") + "']";
    }
}
