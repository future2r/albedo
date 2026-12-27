package name.ulbricht.albedo.lang.json;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.NoSuchElementException;
import java.util.regex.Pattern;

import name.ulbricht.albedo.spi.Fix;

/// Splits a JSON text into [Lexeme]s, one at a time, and notes the problems of single pieces, such as a string
/// without its closing quote. It reads a whole text or a single line; a block comment may go on over several lines.
///
/// A large text is read piece by piece, so its pieces are never all kept at once.
final class Lexer implements Iterator<Lexeme> {

    /// How many problems are noted at most; the IDE shows no more than that anyway.
    static final int MAX_PROBLEMS = 1000;

    private static final Pattern NUMBER = Pattern.compile("-?(?:0|[1-9][0-9]*)(?:\\.[0-9]+)?(?:[eE][+-]?[0-9]+)?");

    private final String text;
    private final List<Problem> problems = new ArrayList<>();
    private int index;
    private boolean inComment;
    private boolean openComment;
    private Lexeme next;

    /// Creates a lexer.
    ///
    /// @param text the text
    /// @param inComment whether the text starts inside a block comment
    Lexer(final String text, final boolean inComment) {
        this.text = text;
        this.inComment = inComment;
    }

    /// The pieces of a short text, such as a line.
    ///
    /// @param lexemes the pieces, in the order of the text
    /// @param problems the problems of single pieces, in the order of the text
    /// @param openComment whether the text ends inside a block comment
    record Result(List<Lexeme> lexemes, List<Problem> problems, boolean openComment) {
    }

    /// Splits a short text into pieces and keeps them all.
    ///
    /// @param text the text
    /// @param inComment whether the text starts inside a block comment
    /// @return the pieces
    static Result scan(final String text, final boolean inComment) {
        final var lexer = new Lexer(text, inComment);
        final var lexemes = new ArrayList<Lexeme>();
        lexer.forEachRemaining(lexemes::add);
        return new Result(lexemes, lexer.problems(), lexer.openComment());
    }

    @Override
    public boolean hasNext() {
        if (this.next == null) {
            this.next = read();
        }
        return this.next != null;
    }

    @Override
    public Lexeme next() {
        if (!hasNext()) {
            throw new NoSuchElementException();
        }
        final var lexeme = this.next;
        this.next = null;
        return lexeme;
    }

    /// Returns the problems of the pieces read so far.
    ///
    /// @return the problems, in the order of the text
    List<Problem> problems() {
        return List.copyOf(this.problems);
    }

    /// Tells whether the text ends inside a block comment; known once every piece is read.
    ///
    /// @return `true` if the last block comment has no end
    boolean openComment() {
        return this.openComment;
    }

    // the next piece, or null at the end of the text
    private Lexeme read() {
        if (this.inComment) {
            this.inComment = false;
            final var comment = blockComment(0);
            if (comment != null) {
                return comment;
            }
        }
        while (this.index < this.text.length()) {
            final var start = this.index;
            final var c = this.text.charAt(start);
            switch (c) {
                case ' ', '\t', '\n', '\r' -> this.index++;
                case '{' -> {
                    return single(Lexeme.Kind.OPEN_OBJECT);
                }
                case '}' -> {
                    return single(Lexeme.Kind.CLOSE_OBJECT);
                }
                case '[' -> {
                    return single(Lexeme.Kind.OPEN_ARRAY);
                }
                case ']' -> {
                    return single(Lexeme.Kind.CLOSE_ARRAY);
                }
                case ':' -> {
                    return single(Lexeme.Kind.COLON);
                }
                case ',' -> {
                    return single(Lexeme.Kind.COMMA);
                }
                case '"' -> {
                    return string();
                }
                default -> {
                    return other(start, c);
                }
            }
        }
        return null;
    }

    private Lexeme other(final int start, final char c) {
        if (this.text.startsWith("//", start)) {
            final var end = this.text.indexOf('\n', start);
            this.index = end < 0 ? this.text.length() : end;
            return new Lexeme(Lexeme.Kind.LINE_COMMENT, start, this.index);
        }
        if (this.text.startsWith("/*", start)) {
            this.index = start + 2;
            return blockComment(start);
        }
        if (c == '-' || c >= '0' && c <= '9') {
            return number();
        }
        if (Character.isLetter(c) || c == '_' || c == '$') {
            return word();
        }
        this.index += Character.charCount(this.text.codePointAt(start));
        problem(Problem.error(start, this.index - start, "error.character", this.text.substring(start, this.index)));
        return new Lexeme(Lexeme.Kind.UNEXPECTED, start, this.index);
    }

    private Lexeme single(final Lexeme.Kind kind) {
        this.index++;
        return new Lexeme(kind, this.index - 1, this.index);
    }

    private void problem(final Problem problem) {
        if (this.problems.size() < MAX_PROBLEMS) {
            this.problems.add(problem);
        }
    }

    // goes on from the index to the end of a block comment that starts at start; null if it would be empty
    private Lexeme blockComment(final int start) {
        final var end = this.text.indexOf("*/", this.index);
        this.index = end < 0 ? this.text.length() : end + 2;
        this.openComment = end < 0;
        return this.index > start ? new Lexeme(Lexeme.Kind.BLOCK_COMMENT, start, this.index) : null;
    }

    private Lexeme string() {
        final var start = this.index;
        this.index++;
        // whether the string ends with a backslash that escapes nothing; the fix escapes it before the quote
        var dangling = false;
        while (this.index < this.text.length()) {
            final var c = this.text.charAt(this.index);
            if (c == '"') {
                this.index++;
                return new Lexeme(Lexeme.Kind.STRING, start, this.index);
            }
            if (lineBreak(c)) {
                break;
            }
            if (c == '\\') {
                final var length = Strings.escapeLength(this.text, this.index);
                if (length >= 0) {
                    dangling = false;
                    this.index += length;
                } else {
                    // a malformed escape takes the character after the backslash along, unless it ends the line
                    dangling = this.index + 1 == this.text.length() || lineBreak(this.text.charAt(this.index + 1));
                    final var malformed = dangling ? 1 : 2;
                    problem(Problem.error(this.index, malformed, "error.escape"));
                    this.index += malformed;
                }
            } else {
                if (c < ' ') {
                    problem(Problem.error(this.index, 1, "error.control")
                            .withFixes(Fix.replace(Texts.get("fix.escape"), this.index, 1, escape(c))));
                }
                this.index++;
            }
        }
        problem(Problem.error(start, this.index - start, "error.string")
                .withFixes(Fix.insert(Texts.get("fix.closeQuote"), this.index, dangling ? "\\\"" : "\"")));
        return new Lexeme(Lexeme.Kind.STRING, start, this.index);
    }

    // a control character as an escape; line breaks end a string before they get here
    private static String escape(final char c) {
        return switch (c) {
            case '\t' -> "\\t";
            case '\b' -> "\\b";
            case '\f' -> "\\f";
            default -> String.format(Locale.ROOT, "\\u%04x", (int) c);
        };
    }

    private static boolean lineBreak(final char c) {
        return c == '\n' || c == '\r';
    }

    private Lexeme number() {
        final var start = this.index;
        while (this.index < this.text.length() && partOfNumber(this.text.charAt(this.index))) {
            this.index++;
        }
        if (!NUMBER.matcher(this.text).region(start, this.index).matches()) {
            problem(Problem.error(start, this.index - start, "error.number", this.text.substring(start, this.index)));
        }
        return new Lexeme(Lexeme.Kind.NUMBER, start, this.index);
    }

    private static boolean partOfNumber(final char c) {
        return Character.isLetterOrDigit(c) || c == '.' || c == '+' || c == '-' || c == '_';
    }

    private Lexeme word() {
        final var start = this.index;
        while (this.index < this.text.length() && (Character.isLetterOrDigit(this.text.charAt(this.index))
                || this.text.charAt(this.index) == '_' || this.text.charAt(this.index) == '$')) {
            this.index++;
        }
        final var word = this.text.substring(start, this.index);
        if (word.equals("true") || word.equals("false") || word.equals("null")) {
            return new Lexeme(Lexeme.Kind.LITERAL, start, this.index);
        }
        final var lower = word.toLowerCase(Locale.ROOT);
        final var problem = Problem.error(start, this.index - start, "error.word", word);
        // a literal in other letters, such as True or NULL, is written as JSON knows it
        problem(lower.equals("true") || lower.equals("false") || lower.equals("null")
                ? problem.withFixes(Fix.replace(Texts.format("fix.literal", lower), start, word.length(), lower))
                : problem);
        return new Lexeme(Lexeme.Kind.WORD, start, this.index);
    }
}
