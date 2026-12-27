package name.ulbricht.albedo.lang.json;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.function.Predicate;

import name.ulbricht.albedo.spi.FormatException;
import name.ulbricht.albedo.spi.Severity;

/// Sorts the members of objects by their names, either of every object of a text or only of the innermost one at a
/// position. What a program reads does not change, only the order of the members.
///
/// The text keeps its layout: the members move between the places of the members before, so the indentation, the
/// line breaks and the commas stay where they were. A blank line ends a group of members, and each group is sorted on
/// its own. Comments before a member, and a comment that ends its line, move with it; a comment that ends the line of
/// the opening bracket and comments before the closing bracket stay. Names are sorted alphabetically by the characters
/// they stand for, without regard to case; names that differ only in case are ordered by their characters, upper case
/// first, and members with the same name keep their order. A text with an error is not sorted.
final class KeySorter {

    // alphabetically without regard to case, names that differ only in case by their characters
    private static final Comparator<String> NAMES =
            String.CASE_INSENSITIVE_ORDER.thenComparing(Comparator.naturalOrder());

    private final String text;
    private final List<Lexeme> lexemes;
    private int index;

    private KeySorter(final String text) {
        this.text = text;
        this.lexemes = Lexer.scan(text, false).lexemes();
    }

    /// Sorts the members of every object of a text; the elements of arrays keep their order.
    ///
    /// @param text the text
    /// @param comments whether comments are allowed
    /// @return the sorted text
    /// @throws FormatException if the text has an error
    static String sortAll(final String text, final boolean comments) throws FormatException {
        check(text, comments);
        final var sorter = new KeySorter(text);
        if (sorter.empty()) {
            return text;
        }
        return sorter.splice(0, text.length(), List.of(sorter.root()), _ -> true);
    }

    /// Sorts the members of the innermost object that holds a position, but not of the objects in it.
    ///
    /// @param text the text
    /// @param comments whether comments are allowed
    /// @param caret the index of the position
    /// @return the sorted text
    /// @throws FormatException if the text has an error or no object holds the position
    static String sortAt(final String text, final boolean comments, final int caret) throws FormatException {
        check(text, comments);
        final var sorter = new KeySorter(text);
        final var root = sorter.empty() ? Optional.<Node>empty() : Optional.of(sorter.root());
        final var target = root.flatMap(node -> innermost(node, caret))
                .orElseThrow(() -> new FormatException(Texts.get("error.noObject"), -1));
        return sorter.splice(0, text.length(), List.of(root.get()), node -> node == target);
    }

    private static void check(final String text, final boolean comments) throws FormatException {
        final var error = Parser.check(text, comments).stream()
                .filter(problem -> problem.severity() == Severity.ERROR).findFirst();
        if (error.isPresent()) {
            throw new FormatException(error.get().message(), error.get().offset());
        }
    }

    // whether the text has no value, only white space and comments
    private boolean empty() {
        return this.lexemes.stream().allMatch(lexeme -> lexeme.kind().comment());
    }

    /// A value of the text, with the index of its first character and the index after its last one.
    private sealed interface Node {

        int start();

        int end();
    }

    private record Scalar(int start, int end) implements Node {
    }

    private record ArrayNode(int start, int end, List<Node> elements) implements Node {
    }

    private record ObjectNode(int start, int end, List<Member> members) implements Node {
    }

    /// A member of an object; the comma after it is missing after the last member, unless it is a trailing comma.
    private record Member(Lexeme name, String key, Node value, Optional<Lexeme> comma) {
    }

    // the value the text consists of; the text has no errors, so it is complete
    private Node root() {
        return value();
    }

    private Node value() {
        final var first = next();
        return switch (first.kind()) {
            case OPEN_OBJECT -> {
                final var members = new ArrayList<Member>();
                while (peek().kind() != Lexeme.Kind.CLOSE_OBJECT) {
                    final var name = next();
                    next(); // the colon
                    final var value = value();
                    final var comma = peek().kind() == Lexeme.Kind.COMMA
                            ? Optional.of(next())
                            : Optional.<Lexeme>empty();
                    members.add(new Member(name, Strings.decode(name.text(this.text)), value, comma));
                }
                yield new ObjectNode(first.start(), next().end(), List.copyOf(members));
            }
            case OPEN_ARRAY -> {
                final var elements = new ArrayList<Node>();
                while (peek().kind() != Lexeme.Kind.CLOSE_ARRAY) {
                    elements.add(value());
                    if (peek().kind() == Lexeme.Kind.COMMA) {
                        next();
                    }
                }
                yield new ArrayNode(first.start(), next().end(), List.copyOf(elements));
            }
            default -> new Scalar(first.start(), first.end());
        };
    }

    // the next piece that is not a comment, without moving past it
    private Lexeme peek() {
        while (this.lexemes.get(this.index).kind().comment()) {
            this.index++;
        }
        return this.lexemes.get(this.index);
    }

    private Lexeme next() {
        final var lexeme = peek();
        this.index++;
        return lexeme;
    }

    private static Optional<Node> innermost(final Node node, final int caret) {
        if (node.start() >= caret || caret >= node.end()) {
            return Optional.empty();
        }
        final List<Node> children = switch (node) {
            case ObjectNode object -> object.members().stream().map(Member::value).toList();
            case ArrayNode array -> array.elements();
            case Scalar _ -> List.of();
        };
        return children.stream().map(child -> innermost(child, caret)).flatMap(Optional::stream).findFirst()
                .or(() -> node instanceof ObjectNode ? Optional.of(node) : Optional.empty());
    }

    // the text of a value with the members of the objects that the test accepts sorted
    private String sorted(final Node node, final Predicate<Node> sort) {
        return switch (node) {
            case Scalar scalar -> this.text.substring(scalar.start(), scalar.end());
            case ArrayNode array -> splice(array.start(), array.end(), array.elements(), sort);
            case ObjectNode object -> sort.test(object) && object.members().size() > 1
                    ? sortMembers(object, sort)
                    : splice(object.start(), object.end(), object.members().stream().map(Member::value).toList(),
                            sort);
        };
    }

    // the text from start to end, with the values in it sorted in their places
    private String splice(final int start, final int end, final List<Node> children, final Predicate<Node> sort) {
        final var out = new StringBuilder(end - start);
        var position = start;
        for (final var child : children) {
            out.append(this.text, position, child.start()).append(sorted(child, sort));
            position = child.end();
        }
        return out.append(this.text, position, end).toString();
    }

    /// A member that moves: its comments before it, the member itself up to its comma, and the comments after its
    /// comma that end its line; whether the last of them is a comment to the end of the line.
    private record Unit(String key, String body, String trailing, boolean lineComment) {
    }

    /// The place of a member, which stays: the white space before it, its comma, whether a line break follows it, and
    /// where the member in it starts.
    private record Slot(String before, String comma, boolean endsLine, int start) {
    }

    private String sortMembers(final ObjectNode object, final Predicate<Node> sort) {
        final var slots = new ArrayList<Slot>();
        final var units = new ArrayList<Unit>();
        final var groups = new ArrayList<Integer>();
        var boundary = lineCommentsEnd(object.start() + 1);
        final var head = this.text.substring(object.start() + 1, boundary);
        for (final var member : object.members()) {
            final var name = member.name().start();
            final var lead = firstAt(boundary).filter(lexeme -> lexeme.kind().comment() && lexeme.start() < name)
                    .map(Lexeme::start).orElse(name);
            final var before = this.text.substring(boundary, lead);
            if (!units.isEmpty() && before.chars().filter(c -> c == '\n').count() > 1) {
                groups.add(units.size());
            }
            final var value = member.value();
            final var coreEnd = member.comma().map(Lexeme::start).orElse(value.end());
            final var body = this.text.substring(lead, value.start()) + sorted(value, sort)
                    + this.text.substring(value.end(), coreEnd);
            final var afterComma = member.comma().map(Lexeme::end).orElse(value.end());
            boundary = lineCommentsEnd(afterComma);
            final var end = boundary;
            final var endsLine = firstAt(end).map(next -> !sameLine(end, next.start())).orElse(true);
            final var lineComment = boundary > afterComma
                    && lastBefore(boundary).kind() == Lexeme.Kind.LINE_COMMENT;
            slots.add(new Slot(before, member.comma().isPresent() ? "," : "", endsLine, lead));
            units.add(new Unit(member.key(), body, this.text.substring(afterComma, boundary), lineComment));
        }
        groups.add(units.size());
        var from = 0;
        for (final var to : groups) {
            units.subList(from, to).sort(Comparator.comparing(Unit::key, NAMES));
            from = to;
        }
        return "{" + head + fill(object, slots, units) + this.text.substring(boundary, object.end());
    }

    // writes the members into the places of the object
    private String fill(final ObjectNode object, final List<Slot> slots, final List<Unit> units) {
        final var out = new StringBuilder(object.end() - object.start());
        for (var i = 0; i < slots.size(); i++) {
            final var slot = slots.get(i);
            final var unit = units.get(i);
            out.append(slot.before()).append(unit.body());
            if (slot.endsLine() || unit.trailing().isEmpty()) {
                out.append(slot.comma()).append(unit.trailing());
            } else if (unit.lineComment()) {
                // a comment to the end of the line needs a line of its own there, or it would hide what follows
                // the next member keeps the indentation of its place, the closing bracket that of the object
                final var indent = indent(i < slots.size() - 1 ? slot.start() : object.start());
                out.append(slot.comma()).append(unit.trailing()).append('\n').append(indent);
            } else {
                // in the middle of a line the comment stays before the comma, so it stays with its member
                out.append(unit.trailing()).append(slot.comma());
            }
        }
        return out.toString();
    }

    // the white space at the start of the line of a position
    private String indent(final int position) {
        final var start = this.text.lastIndexOf('\n', position - 1) + 1;
        var end = start;
        while (end < position && (this.text.charAt(end) == ' ' || this.text.charAt(end) == '\t')) {
            end++;
        }
        return this.text.substring(start, end);
    }

    // the last piece that starts before a position; there is one
    private Lexeme lastBefore(final int position) {
        return this.lexemes.get(indexAt(position) - 1);
    }

    // the index after the comments that follow a position on the same line, or the position itself; the comments
    // count only if they end the line or the object, otherwise they belong to the member that follows them
    private int lineCommentsEnd(final int position) {
        var end = position;
        var next = firstAt(end);
        while (next.isPresent() && next.get().kind().comment() && sameLine(end, next.get().start())) {
            end = next.get().end();
            next = firstAt(end);
        }
        final var endsLine = next.isEmpty() || next.get().kind() == Lexeme.Kind.CLOSE_OBJECT
                || !sameLine(end, next.get().start());
        return endsLine ? end : position;
    }

    private boolean sameLine(final int start, final int end) {
        return this.text.substring(start, end).indexOf('\n') < 0;
    }

    // the first piece that starts at or after a position
    private Optional<Lexeme> firstAt(final int position) {
        final var index = indexAt(position);
        return index < this.lexemes.size() ? Optional.of(this.lexemes.get(index)) : Optional.empty();
    }

    // the index of the first piece that starts at or after a position, the number of pieces if there is none
    private int indexAt(final int position) {
        var low = 0;
        var high = this.lexemes.size();
        while (low < high) {
            final var middle = (low + high) >>> 1;
            if (this.lexemes.get(middle).start() < position) {
                low = middle + 1;
            } else {
                high = middle;
            }
        }
        return low;
    }
}
