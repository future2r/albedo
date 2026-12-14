package name.ulbricht.albedo.lang.json;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;

import name.ulbricht.albedo.spi.Outline;
import name.ulbricht.albedo.spi.Outliner;
import name.ulbricht.albedo.spi.Symbol;
import name.ulbricht.albedo.spi.SymbolKind;

/// Finds the members and elements of a JSON text, with or without comments.
///
/// The parts are the members of the outermost object, or the elements of the outermost array, and in them the
/// members and elements of every object and array. A member is named by its name, an element by its index in
/// brackets, such as `[2]`; a short preview of a string, a number or a literal is its detail. A member starts at its
/// name, and the caret goes into the name; an element starts at its value, and the caret goes there.
///
/// An error does not stop the search: what comes before it is kept, and an object or array that is not closed ends
/// with the text. The outline is not complete where parts may be missing: a bracket that is not closed or closes
/// nothing, a value without a name or without a comma before it, a word or character that JSON does not know, a
/// string that does not end, more than [#MAX_CHILDREN] parts in one object or array, or more than
/// [Outline#MAX_SYMBOLS] parts in all. An error that loses no part, such as a comma before a closing bracket, leaves
/// it complete.
final class JsonOutliner implements Outliner {

    /// How many members or elements of one object or array are shown at most.
    static final int MAX_CHILDREN = 1000;

    private static final int PREVIEW = 40;

    /// An object or array that is not closed yet, or the text around the outermost value.
    private static final class Frame {

        private final boolean object;
        private final Place place;
        private final SymbolKind kind;
        // false for the text around the outermost value and for the parts that are left out
        private final boolean shown;
        private final List<Symbol> children = new ArrayList<>();
        // the name of the member of an object and where it starts, or null between members
        private String member;
        private int memberStart;
        // whether the member or element after the last comma has its value
        private boolean valued;
        private int index;
        // whether this is the outermost object or array, whose parts go to the text around it
        private boolean outermost;

        Frame(final boolean object, final Place place, final SymbolKind kind, final boolean shown) {
            this.object = object;
            this.place = place;
            this.kind = kind;
            this.shown = shown;
        }
    }

    /// The name and the start of a value that begins in an object or an array.
    ///
    /// @param name the name of the member, or the index of the element in brackets
    /// @param start where the name of the member, or the element, starts
    /// @param member whether it is a member of an object, whose caret goes into its name
    private record Place(String name, int start, boolean member) {

        // where the caret goes: into the name of a member, onto the start of an element
        int offset() {
            return this.member ? this.start + 1 : this.start;
        }
    }

    /// One search through a text.
    private static final class Walk {

        private final String text;
        private final Deque<Frame> frames = new ArrayDeque<>();
        // the text around the outermost value holds it like an array of one element without a name
        private final Frame top = new Frame(false, new Place("", 0, false), SymbolKind.OTHER, false);
        private boolean complete = true;
        private boolean outermost = true;
        // how many parts are shown
        private int count;

        Walk(final String text) {
            this.text = text;
            this.frames.addLast(this.top);
        }

        Outline run() {
            final var lexer = new Lexer(this.text, false);
            while (lexer.hasNext()) {
                final var lexeme = lexer.next();
                if (!lexeme.kind().comment()) {
                    take(lexeme);
                }
            }
            while (this.frames.size() > 1) {
                close(this.text.length());
                this.complete = false;
            }
            return new Outline(this.top.children, this.complete);
        }

        private void take(final Lexeme lexeme) {
            final var frame = this.frames.peekLast();
            switch (lexeme.kind()) {
                case OPEN_OBJECT, OPEN_ARRAY -> open(frame, lexeme);
                case CLOSE_OBJECT, CLOSE_ARRAY -> {
                    final var object = lexeme.kind() == Lexeme.Kind.CLOSE_OBJECT;
                    if (this.frames.stream().skip(1).anyMatch(open -> open.object == object)) {
                        // brackets that are not closed end before the one that closes
                        while (this.frames.peekLast().object != object) {
                            close(lexeme.start());
                            this.complete = false;
                        }
                        close(lexeme.end());
                    } else {
                        this.complete = false;
                    }
                }
                case COMMA -> {
                    frame.member = null;
                    frame.valued = false;
                    frame.index++;
                }
                case COLON -> {
                    // the name before it is already kept
                }
                default -> scalar(frame, lexeme);
            }
        }

        private void open(final Frame frame, final Lexeme lexeme) {
            final var object = lexeme.kind() == Lexeme.Kind.OPEN_OBJECT;
            final var kind = object ? SymbolKind.OBJECT : SymbolKind.ARRAY;
            if (frame == this.top) {
                // the outermost object or array is not a part itself: its members and elements are; a second value
                // after it is an error and left out
                final var around = new Frame(object, new Place("", lexeme.start(), false), kind, false);
                around.outermost = this.outermost;
                this.complete &= this.outermost;
                this.outermost = false;
                this.frames.addLast(around);
                return;
            }
            final var place = place(frame, lexeme);
            final var shown = place != null && room(frame);
            if (shown) {
                this.count++;
            }
            this.frames.addLast(new Frame(object, place == null ? new Place("", lexeme.start(), false) : place, kind,
                    shown));
        }

        private void scalar(final Frame frame, final Lexeme lexeme) {
            final var value = lexeme.text(this.text);
            if (lexeme.kind() == Lexeme.Kind.WORD || lexeme.kind() == Lexeme.Kind.UNEXPECTED
                    || lexeme.kind() == Lexeme.Kind.STRING && (value.length() < 2 || !value.endsWith("\""))) {
                // something JSON does not know may hide a part
                this.complete = false;
            }
            if (lexeme.kind() == Lexeme.Kind.STRING && frame.object && frame.member == null) {
                frame.member = Strings.decode(value);
                frame.memberStart = lexeme.start();
            } else if (frame == this.top) {
                this.complete &= this.outermost;
                this.outermost = false;
            } else {
                final var place = place(frame, lexeme);
                if (place != null && room(frame)) {
                    this.count++;
                    frame.children.add(Symbol.leaf(place.name(), preview(value), SymbolKind.PROPERTY, place.start(),
                            lexeme.end(), place.offset()));
                }
            }
        }

        /// Returns the place of a value that begins, and marks that the member or element has its value.
        ///
        /// @return its place; `null` for a value without a name in an object, or a second one without a comma, which
        ///     makes the outline incomplete
        private Place place(final Frame frame, final Lexeme lexeme) {
            if (frame.valued || frame.object && frame.member == null) {
                this.complete = false;
                return null;
            }
            frame.valued = true;
            return frame.object ? new Place(frame.member, frame.memberStart, true)
                    : new Place("[" + frame.index + "]", lexeme.start(), false);
        }

        // whether the frame shows another part; if not, the outline is not complete
        private boolean room(final Frame frame) {
            final var room = frame.children.size() < MAX_CHILDREN && this.count < Outline.MAX_SYMBOLS;
            this.complete &= room;
            return room;
        }

        // closes the innermost frame and adds it to the one around if it is shown
        private void close(final int end) {
            final var frame = this.frames.removeLast();
            final var outer = this.frames.peekLast();
            if (frame.shown) {
                outer.children.add(new Symbol(frame.place.name(), "", frame.kind, frame.place.start(), end,
                        frame.place.offset(), frame.children));
            } else if (frame.outermost) {
                // the outermost object or array gives its parts to the text around it
                outer.children.addAll(frame.children);
            }
        }
    }

    @Override
    public Outline outline(final String text) {
        return new Walk(text).run();
    }

    private static String preview(final String value) {
        return value.length() <= PREVIEW ? value : value.substring(0, PREVIEW - 1) + "…";
    }

    /// Writes the path as [JsonPath] does, such as `$.servers[2].name`. A member is told from an element by where the
    /// caret goes: into its name, after its start.
    @Override
    public String path(final List<Symbol> chain) {
        final var path = new StringBuilder("$");
        for (final var symbol : chain) {
            path.append(symbol.offset() == symbol.start() ? symbol.name() : JsonPath.segment(symbol.name()));
        }
        return path.toString();
    }
}
