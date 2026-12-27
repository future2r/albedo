package name.ulbricht.albedo.lang.json;

import java.util.Iterator;
import java.util.List;

import name.ulbricht.albedo.spi.FormatException;
import name.ulbricht.albedo.spi.FormatOption;
import name.ulbricht.albedo.spi.FormatSettings;
import name.ulbricht.albedo.spi.Formatter;
import name.ulbricht.albedo.spi.Severity;

/// Writes a JSON text with one member or element per line, indented by its depth, and a space after each colon;
/// or, compact, all on one line without spaces. Empty objects and arrays stay `{}` and `[]`, a blank line between
/// members stays, and comments stay where they were: at the end of a line or on a line of their own.
///
/// @param comments whether comments are allowed; a text with an error is not formatted
record JsonFormatter(boolean comments) implements Formatter {

    /// How many spaces one level is indented.
    static final FormatOption<Integer> INDENT = FormatOption.number("indent", Texts.get("option.indent"), 2, 1, 32);

    /// Whether the text is written on one line without spaces.
    static final FormatOption<Boolean> COMPACT = FormatOption.flag("compact", Texts.get("option.compact"), false);

    @Override
    public List<FormatOption<?>> options() {
        return List.of(INDENT, COMPACT);
    }

    @Override
    public String format(final String text, final FormatSettings settings) throws FormatException {
        if (text.isBlank()) {
            return text;
        }
        final var error = Parser.check(text, this.comments).stream()
                .filter(problem -> problem.severity() == Severity.ERROR).findFirst();
        if (error.isPresent()) {
            throw new FormatException(error.get().message(), error.get().offset());
        }
        final var writer = new Writer(text, settings.get(COMPACT), settings.indentUnit(INDENT));
        writer.write(new Lexer(text, false));
        return writer.result(text.endsWith("\n"));
    }

    /// Writes the pieces of a text that has no errors.
    private static final class Writer {

        private final String text;
        private final boolean compact;
        private final String unit;
        private final StringBuilder out = new StringBuilder();
        private int depth;
        private boolean lineBreak;
        private boolean forcedBreak;
        private boolean space;
        private boolean afterOpen;

        Writer(final String text, final boolean compact, final String unit) {
            this.text = text;
            this.compact = compact;
            this.unit = unit;
        }

        void write(final Iterator<Lexeme> lexemes) {
            Lexeme previous = null;
            var lexeme = nextOf(lexemes);
            while (lexeme != null) {
                var next = nextOf(lexemes);
                piece(previous, lexeme);
                if (closes(lexeme, next)) {
                    // the brackets of an empty container stay together
                    this.out.append(next.text(this.text));
                    lexeme = next;
                    next = nextOf(lexemes);
                } else {
                    follow(lexeme, next);
                }
                previous = lexeme;
                lexeme = next;
            }
        }

        private static Lexeme nextOf(final Iterator<Lexeme> lexemes) {
            return lexemes.hasNext() ? lexemes.next() : null;
        }

        // writes a piece with what separates it from the one before
        private void piece(final Lexeme previous, final Lexeme lexeme) {
            final var kind = lexeme.kind();
            final var follows = previous != null && newLines(previous.end(), lexeme.start()) == 0;
            if (kind.comment() && follows) {
                // a comment at the end of the line of the piece before stays there
                if (adjoins()) {
                    this.out.append(' ');
                }
            } else {
                final var close = kind == Lexeme.Kind.CLOSE_OBJECT || kind == Lexeme.Kind.CLOSE_ARRAY;
                if (close) {
                    this.depth--;
                }
                if (close || kind.comment() && previous != null) {
                    this.lineBreak = true;
                }
                separate(previous == null ? 0 : previous.end(), lexeme, close);
                this.afterOpen = false;
            }
            this.out.append(lexeme.text(this.text));
            this.space = false;
        }

        // notes what a piece asks for before the next one
        private void follow(final Lexeme lexeme, final Lexeme next) {
            switch (lexeme.kind()) {
                case OPEN_OBJECT, OPEN_ARRAY -> {
                    this.depth++;
                    this.lineBreak = true;
                    this.afterOpen = true;
                }
                case COMMA -> this.lineBreak = true;
                case COLON -> this.space = !this.compact;
                case LINE_COMMENT -> this.forcedBreak = true;
                case BLOCK_COMMENT -> {
                    this.space = true;
                    if (next != null && newLines(lexeme.end(), next.start()) > 0) {
                        this.lineBreak = true;
                    }
                }
                default -> {
                    // nothing follows from a value
                }
            }
        }

        // the line break, blank line or space before a piece that starts a line or follows on one
        private void separate(final int gapStart, final Lexeme lexeme, final boolean close) {
            final var kind = lexeme.kind();
            if (this.forcedBreak || this.lineBreak && !this.compact) {
                this.out.append('\n');
                if (!this.compact) {
                    // a blank line between members stays, but not right inside brackets
                    if (!close && !this.afterOpen && newLines(gapStart, lexeme.start()) > 1) {
                        this.out.append('\n');
                    }
                    this.out.append(this.unit.repeat(Math.max(0, this.depth)));
                }
            } else if (kind.comment() ? adjoins()
                    : this.space && kind != Lexeme.Kind.COMMA && kind != Lexeme.Kind.COLON) {
                this.out.append(' ');
            }
            this.lineBreak = false;
            this.forcedBreak = false;
        }

        // whether a piece written now would stand right behind the one before
        private boolean adjoins() {
            return !this.out.isEmpty() && !Character.isWhitespace(this.out.charAt(this.out.length() - 1));
        }

        // an opening bracket that the next piece closes, with nothing between
        private static boolean closes(final Lexeme opening, final Lexeme closing) {
            if (closing == null) {
                return false;
            }
            final var open = opening.kind();
            final var next = closing.kind();
            return open == Lexeme.Kind.OPEN_OBJECT && next == Lexeme.Kind.CLOSE_OBJECT
                    || open == Lexeme.Kind.OPEN_ARRAY && next == Lexeme.Kind.CLOSE_ARRAY;
        }

        private int newLines(final int start, final int end) {
            var count = 0;
            for (var i = start; i < end; i++) {
                if (this.text.charAt(i) == '\n') {
                    count++;
                }
            }
            return count;
        }

        String result(final boolean lineAtEnd) {
            if (lineAtEnd || this.forcedBreak) {
                this.out.append('\n');
            }
            return this.out.toString();
        }
    }
}
