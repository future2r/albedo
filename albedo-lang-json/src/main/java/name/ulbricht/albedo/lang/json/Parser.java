package name.ulbricht.albedo.lang.json;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.stream.IntStream;

import name.ulbricht.albedo.spi.Fix;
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
    // the comments read so far, in the order of the text
    private final List<Lexeme> remarks = new ArrayList<>();
    private Lexeme current;
    // the piece before the current one, not a comment
    private Lexeme previous;
    private Lexeme last;
    private int lastComment = -1;
    private int lastStart = -1;
    // the problem that the text ends too early, if it does
    private Problem cutOff;
    // where the line breaks are, once a line number was needed
    private int[] lineBreaks;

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
    /// where the characters may have been cut off, or is that something is missing at the end. Where comments are
    /// allowed, they may stand between the last piece and the end.
    ///
    /// @param head the first characters
    /// @param comments whether comments are allowed
    /// @return `true` if nothing but the end of the head is wrong
    static boolean plausible(final String head, final boolean comments) {
        final var parser = new Parser(head, comments);
        parser.run();
        return parser.lastStart >= 0 && parser.result().stream()
                .allMatch(problem -> problem.severity() != Severity.ERROR || problem.offset() >= parser.lastStart
                        || comments && problem == parser.cutOff);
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
        final var before = this.current;
        this.current = null;
        // also at the end of the text, where no piece follows: the piece before is then the last one
        if (before != null) {
            this.previous = before;
        }
        while (this.lexer.hasNext()) {
            final var lexeme = this.lexer.next();
            this.lastStart = lexeme.start();
            if (!lexeme.kind().comment()) {
                this.current = lexeme;
                this.last = lexeme;
                return;
            }
            this.remarks.add(lexeme);
            if (lexeme.kind() == Lexeme.Kind.BLOCK_COMMENT) {
                this.lastComment = lexeme.start();
            }
            // the removal looks at the whole line, so it is not made for more comments than are noted
            if (!this.comments && this.problems.size() < Lexer.MAX_PROBLEMS) {
                note(Problem.error(lexeme.start(), lexeme.end() - lexeme.start(), "error.comment")
                        .withFixes(removeComment(lexeme)));
            }
        }
    }

    // removes a comment, with its line if nothing else is on it, otherwise with the spaces before it
    private Fix removeComment(final Lexeme comment) {
        final var title = Texts.get("fix.removeComment");
        final var lineStart = this.text.lastIndexOf('\n', comment.start() - 1) + 1;
        final var next = this.text.indexOf('\n', comment.end());
        final var lineEnd = next < 0 ? this.text.length() : next;
        if (this.text.substring(lineStart, comment.start()).isBlank()
                && this.text.substring(comment.end(), lineEnd).isBlank()) {
            if (next >= 0) {
                return Fix.delete(title, lineStart, next + 1 - lineStart);
            }
            final var start = Math.max(0, lineStart - 1);
            return Fix.delete(title, start, lineEnd - start);
        }
        var start = comment.start();
        while (start > lineStart && (this.text.charAt(start - 1) == ' ' || this.text.charAt(start - 1) == '\t')) {
            start--;
        }
        return Fix.delete(title, start, comment.end() - start);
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
        // the members so far, and for each name the first member that has it
        final var members = new ArrayList<Member>();
        final var names = new HashMap<String, Integer>();
        final var duplicates = new ArrayList<Integer>();
        try {
            while (true) {
                final var name = expect("error.name");
                if (name.kind() != Lexeme.Kind.STRING) {
                    throw error(name, "error.name");
                }
                final var written = name.text(this.text);
                final var key = Strings.decode(written);
                // a name without its closing quote may go on, so it is not compared with the others
                final var closed = Strings.isClosed(written);
                final var member = new Member(name, closed ? names.getOrDefault(key, -1) : -1);
                members.add(member);
                if (member.first() >= 0) {
                    duplicates.add(members.size() - 1);
                } else if (closed) {
                    names.put(key, members.size() - 1);
                }
                advance();
                final var colon = expect("error.colon");
                if (colon.kind() != Lexeme.Kind.COLON) {
                    throw error(colon, "error.colon");
                }
                advance();
                value(depth + 1);
                member.end(this.previous.end());
                if (at(Lexeme.Kind.COMMA)) {
                    member.comma(this.current.start());
                }
                if (!more(Lexeme.Kind.CLOSE_OBJECT, "error.objectEnd")) {
                    return;
                }
            }
        } finally {
            // noted when the members around them are known, which their removal needs
            for (final var index : duplicates) {
                if (this.problems.size() >= Lexer.MAX_PROBLEMS) {
                    break;
                }
                note(duplicate(members, index));
            }
        }
    }

    // the warning of a name that an earlier member of the object has, with the removal of either member
    private Problem duplicate(final List<Member> members, final int index) {
        final var name = members.get(index).name();
        final var first = members.get(index).first();
        final var line = String.valueOf(line(members.get(first).name().start()));
        // the message has quotes of its own
        final var warning = Problem.warning(name.start(), name.end() - name.start(), "warning.duplicate",
                this.text.substring(name.start() + 1, name.end() - 1), line);
        final var fixes = new ArrayList<Fix>();
        removal(members, index, Texts.get("fix.removeMember")).ifPresent(fixes::add);
        removal(members, first, Texts.format("fix.removeFirstMember", line)).ifPresent(fixes::add);
        return warning.withFixes(fixes.toArray(Fix[]::new));
    }

    // the number of the line that holds a position, 1 for the first
    private int line(final int position) {
        if (this.lineBreaks == null) {
            this.lineBreaks = IntStream.range(0, this.text.length()).filter(i -> this.text.charAt(i) == '\n')
                    .toArray();
        }
        // the position is no line break, so the search tells how many are before it
        return -Arrays.binarySearch(this.lineBreaks, position);
    }

    // removes a member with its comma and the comments that end its line, but not the comments of other members; the
    // last member takes the comma of the one before along
    private Optional<Fix> removal(final List<Member> members, final int index, final String title) {
        final var member = members.get(index);
        final var start = member.name().start();
        if (index + 1 < members.size()) {
            return Optional.of(Fix.delete(title, start, following(member, members.get(index + 1)) - start));
        }
        if (index == 0 || member.end() < 0) {
            return Optional.empty();
        }
        final var before = members.get(index - 1);
        final var between = remarks(before.comma(), start);
        if (between.isEmpty()) {
            final var from = remarks(before.end(), before.comma()).isEmpty() ? before.end() : before.comma();
            return Optional.of(Fix.delete(title, from, member.end() - from));
        }
        // the comments between stay; what follows the member must not become part of one that ends with its line
        final var last = between.getLast();
        final var next = this.text.indexOf('\n', member.end());
        final var rest = this.text.substring(member.end(), next < 0 ? this.text.length() : next);
        final var from = last.kind() == Lexeme.Kind.LINE_COMMENT && !rest.isBlank() ? start : last.end();
        return Optional.of(new Fix(title, List.of(new Fix.Replacement(before.comma(), 1, ""),
                new Fix.Replacement(from, member.end() - from, ""))));
    }

    // where what follows a member starts: the name of the next member, or the first comment before it that does not
    // end the line of the member
    private int following(final Member member, final Member next) {
        final var name = next.name().start();
        final var between = remarks(member.comma(), name);
        var position = member.comma() + 1;
        for (var index = 0; index <= between.size(); index++) {
            final var start = index < between.size() ? between.get(index).start() : name;
            if (this.text.substring(position, start).indexOf('\n') >= 0) {
                return start;
            }
            if (index < between.size()) {
                position = between.get(index).end();
            }
        }
        // all of it stands on one line, so the comments belong to the next member
        return between.isEmpty() ? name : between.getFirst().start();
    }

    // the comments between two positions
    private List<Lexeme> remarks(final int from, final int to) {
        return this.remarks.subList(remarkAt(from), remarkAt(to));
    }

    // the index of the first comment that starts at or after a position, the number of comments if there is none
    private int remarkAt(final int position) {
        var low = 0;
        var high = this.remarks.size();
        while (low < high) {
            final var middle = (low + high) >>> 1;
            if (this.remarks.get(middle).start() < position) {
                low = middle + 1;
            } else {
                high = middle;
            }
        }
        return low;
    }

    /// A member of an object while it is read.
    private static final class Member {

        private final Lexeme name;
        private final int first;
        private int end = -1;
        private int comma = -1;

        /// Creates a member whose value is not read yet.
        ///
        /// @param name its name
        /// @param first the index of the first member with the same name, -1 if there is none
        Member(final Lexeme name, final int first) {
            this.name = name;
            this.first = first;
        }

        Lexeme name() {
            return this.name;
        }

        int first() {
            return this.first;
        }

        // the index after its value, -1 while the value is not read
        int end() {
            return this.end;
        }

        void end(final int index) {
            this.end = index;
        }

        // the index of the comma after it, -1 if there is none or it is not read yet
        int comma() {
            return this.comma;
        }

        void comma(final int index) {
            this.comma = index;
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
            if (startsElement(close, lexeme.kind()) && this.previous != null) {
                // the next element follows without a comma: it goes after the element before
                throw error(lexeme, key, Fix.insert(Texts.get("fix.insertComma"), this.previous.end(), ","));
            }
            throw error(lexeme, key);
        }
        advance();
        if (at(close)) {
            // a comma before the closing bracket: JSON forbids it, JSON with comments only warns
            final var problem = this.comments
                    ? Problem.warning(lexeme.start(), 1, "warning.trailingComma")
                    : Problem.error(lexeme.start(), 1, "error.trailingComma");
            note(problem.withFixes(Fix.delete(Texts.get("fix.removeComma"), lexeme.start(), 1)));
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
        final var stop = error(this.last, key);
        this.cutOff = this.problems.getLast();
        throw stop;
    }

    // notes a problem that does not end the check, up to as many as the lexer notes
    private void note(final Problem problem) {
        if (this.problems.size() < Lexer.MAX_PROBLEMS) {
            this.problems.add(problem);
        }
    }

    // whether a piece can start the next member of an object or element of an array
    private static boolean startsElement(final Lexeme.Kind close, final Lexeme.Kind kind) {
        if (close == Lexeme.Kind.CLOSE_OBJECT) {
            return kind == Lexeme.Kind.STRING;
        }
        return kind == Lexeme.Kind.OPEN_OBJECT || kind == Lexeme.Kind.OPEN_ARRAY
                || kind.scalar() && kind != Lexeme.Kind.UNEXPECTED;
    }

    private Stop error(final Lexeme lexeme, final String key, final Fix... fixes) {
        this.problems.add(Problem.error(lexeme.start(), lexeme.end() - lexeme.start(), key).withFixes(fixes));
        return new Stop();
    }
}
