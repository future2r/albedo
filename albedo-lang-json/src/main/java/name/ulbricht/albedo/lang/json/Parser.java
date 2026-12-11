package name.ulbricht.albedo.lang.json;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;

import name.ulbricht.albedo.spi.Severity;

/// Checks the structure of a JSON text: objects, arrays, names and values in their places. It stops at the first
/// error of the structure, since everything after it would only follow from it; it also warns of names that an
/// object has twice. It takes the pieces from the [Lexer] one at a time.
final class Parser {

    /// How deep objects and arrays may be nested; deeper texts are reported instead of read.
    static final int MAX_DEPTH = 1000;

    private final String text;
    private final boolean comments;
    private final Lexer lexer;
    private final List<Problem> problems = new ArrayList<>();
    private Lexeme current;
    private Lexeme last;
    private int lastComment = -1;
    private int lastStart = -1;

    private Parser(final String text, final boolean comments) {
        this.text = text;
        this.comments = comments;
        this.lexer = new Lexer(text, false);
    }

    /// Checks a text.
    ///
    /// @param text the text
    /// @param comments whether comments are allowed
    /// @return the problems, ordered by their offset
    static List<Problem> check(final String text, final boolean comments) {
        final var parser = new Parser(text, comments);
        parser.run();
        return parser.result();
    }

    /// Tells whether the first characters of a text can be the start of JSON: every error lies in the last piece,
    /// where the characters may have been cut off.
    ///
    /// @param head the first characters
    /// @param comments whether comments are allowed
    /// @return `true` if nothing but the end of the head is wrong
    static boolean plausible(final String head, final boolean comments) {
        final var parser = new Parser(head, comments);
        parser.run();
        return parser.lastStart >= 0 && parser.result().stream()
                .allMatch(problem -> problem.severity() != Severity.ERROR || problem.offset() >= parser.lastStart);
    }

    private List<Problem> result() {
        final var found = new ArrayList<>(this.lexer.problems());
        if (this.lexer.openComment()) {
            found.add(Problem.error(this.lastComment, 2, "error.commentOpen"));
        }
        // a piece that is wrong in itself is reported once, not again as the wrong piece at its place
        final var places = new HashSet<Integer>();
        found.forEach(problem -> places.add(problem.offset()));
        for (final var problem : this.problems) {
            if (places.add(problem.offset()) || problem.key().equals("error.comment")) {
                found.add(problem);
            }
        }
        found.sort((a, b) -> Integer.compare(a.offset(), b.offset()));
        return List.copyOf(found);
    }

    /// Thrown at the first error of the structure, which ends the check.
    private static final class Stop extends Exception {

        private static final long serialVersionUID = 1L;

        Stop() {
            super(null, null, false, false);
        }
    }

    private void run() {
        advance();
        if (this.current != null) {
            try {
                value(0);
                if (this.current != null) {
                    throw error(this.current, "error.end");
                }
            } catch (Stop _) {
                // the error is noted
            }
        }
        // the rest is read for the problems of its pieces
        while (this.current != null) {
            advance();
        }
    }

    // moves to the next piece that is not a comment
    private void advance() {
        this.current = null;
        while (this.lexer.hasNext()) {
            final var lexeme = this.lexer.next();
            this.lastStart = lexeme.start();
            if (!lexeme.kind().comment()) {
                this.current = lexeme;
                this.last = lexeme;
                return;
            }
            if (lexeme.kind() == Lexeme.Kind.BLOCK_COMMENT) {
                this.lastComment = lexeme.start();
            }
            if (!this.comments) {
                note(Problem.error(lexeme.start(), lexeme.end() - lexeme.start(), "error.comment"));
            }
        }
    }

    private void value(final int depth) throws Stop {
        final var lexeme = expect("error.value");
        if (depth >= MAX_DEPTH) {
            throw error(lexeme, "error.depth");
        }
        switch (lexeme.kind()) {
            case OPEN_OBJECT -> object(depth);
            case OPEN_ARRAY -> array(depth);
            default -> {
                if (!lexeme.kind().scalar()) {
                    throw error(lexeme, "error.value");
                }
                advance();
            }
        }
    }

    private void object(final int depth) throws Stop {
        advance();
        if (at(Lexeme.Kind.CLOSE_OBJECT)) {
            advance();
            return;
        }
        final var names = new HashSet<String>();
        while (true) {
            final var name = expect("error.name");
            if (name.kind() != Lexeme.Kind.STRING) {
                throw error(name, "error.name");
            }
            final var key = Strings.decode(name.text(this.text));
            if (!names.add(key)) {
                note(Problem.warning(name.start(), name.end() - name.start(), "warning.duplicate",
                        name.text(this.text)));
            }
            advance();
            final var colon = expect("error.colon");
            if (colon.kind() != Lexeme.Kind.COLON) {
                throw error(colon, "error.colon");
            }
            advance();
            value(depth + 1);
            if (!more(Lexeme.Kind.CLOSE_OBJECT, "error.objectEnd")) {
                return;
            }
        }
    }

    private void array(final int depth) throws Stop {
        advance();
        if (at(Lexeme.Kind.CLOSE_ARRAY)) {
            advance();
            return;
        }
        do {
            value(depth + 1);
        } while (more(Lexeme.Kind.CLOSE_ARRAY, "error.arrayEnd"));
    }

    // after an element: true after a comma with another element to come, false after the closing bracket
    private boolean more(final Lexeme.Kind close, final String key) throws Stop {
        final var lexeme = expect(key);
        if (lexeme.kind() == close) {
            advance();
            return false;
        }
        if (lexeme.kind() != Lexeme.Kind.COMMA) {
            throw error(lexeme, key);
        }
        advance();
        if (at(close)) {
            // a comma before the closing bracket: JSON forbids it, JSON with comments only warns
            note(this.comments
                    ? Problem.warning(lexeme.start(), 1, "warning.trailingComma", "")
                    : Problem.error(lexeme.start(), 1, "error.trailingComma"));
            advance();
            return false;
        }
        return true;
    }

    private boolean at(final Lexeme.Kind kind) {
        return this.current != null && this.current.kind() == kind;
    }

    // the current piece; at the end of the text the error with this key, at the last piece
    private Lexeme expect(final String key) throws Stop {
        if (this.current != null) {
            return this.current;
        }
        throw error(this.last, key);
    }

    // notes a problem that does not end the check, up to as many as the lexer notes
    private void note(final Problem problem) {
        if (this.problems.size() < Lexer.MAX_PROBLEMS) {
            this.problems.add(problem);
        }
    }

    private Stop error(final Lexeme lexeme, final String key) {
        this.problems.add(Problem.error(lexeme.start(), lexeme.end() - lexeme.start(), key));
        return new Stop();
    }
}
