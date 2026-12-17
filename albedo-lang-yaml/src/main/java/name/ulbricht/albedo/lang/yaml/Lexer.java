package name.ulbricht.albedo.lang.yaml;

import java.util.ArrayList;
import java.util.List;

import name.ulbricht.albedo.spi.Highlighter;

/// Splits a YAML text into [Lexeme]s, one line at a time, so the highlighter and the parser read it alike.
///
/// A line is read from the state at its start, which the line before passed on: inside a flow collection, inside a
/// quoted scalar that goes on, or inside the content of a block scalar. Whether a scalar is the key of an entry is
/// decided within its line, since YAML allows only keys that fit on one line without `?`.
///
/// A line that goes on with a plain scalar of the line before is text, whatever it starts with: in `key: run\n  "x" y`
/// the quotes are part of the value. A key with its `:` and an item after `- ` still start an entry there. YAML would
/// read the item as text too, but whoever writes it means an item, and the wrong indentation is worth a message.
final class Lexer {

    /// How many open brackets the state keeps; deeper ones are only counted.
    static final int MAX_KEPT = 200;

    /// The [State#plain] of a line that does not go on with a plain scalar.
    static final int NO_PLAIN = -2;

    private Lexer() {
    }

    /// What a line continues.
    enum Mode {
        /// Nothing: the line starts fresh.
        NORMAL,
        /// A scalar in single quotes.
        SINGLE,
        /// A scalar in double quotes.
        DOUBLE,
        /// The content of a block scalar.
        BLOCK
    }

    /// Where a line starts.
    ///
    /// @param mode what the line continues
    /// @param parent in a block scalar, or after a line that ends before a value, such as `key:` or `key: &anchor`, the
    ///     indentation of the node it belongs to; -1 at the top of a document and elsewhere
    /// @param indent in a block scalar, the indentation of its content; -1 while no line of it was found
    /// @param flow the open brackets, `[` and `{`, from the outermost one
    /// @param deeper how many more brackets are open beyond the kept ones
    /// @param plain after a line that ends with a plain scalar, the indentation that a line going on with it must
    ///     exceed; [#NO_PLAIN] otherwise
    record State(Mode mode, int parent, int indent, String flow, int deeper, int plain)
            implements Highlighter.State {

        /// The start of a text.
        static final State TEXT = new State(Mode.NORMAL, -1, -1, "", 0, NO_PLAIN);

        /// Tells whether the line starts inside a flow collection.
        ///
        /// @return `true` if a bracket is open
        boolean inFlow() {
            return !this.flow.isEmpty() || this.deeper > 0;
        }
    }

    /// The pieces of one line and the state of the next one.
    ///
    /// @param lexemes the pieces, in the order of the line
    /// @param next the state at the start of the next line
    /// @param continued whether the line only goes on with a plain scalar of the line before, such as `two` in
    ///     `key: one\n  two`
    record Line(List<Lexeme> lexemes, State next, boolean continued) {
    }

    /// Reads one line.
    ///
    /// @param text the text
    /// @param start the index of the first character of the line
    /// @param end the index of its end, before the line separator
    /// @param state the state at its start
    /// @return the pieces and the state of the next line
    static Line line(final String text, final int start, final int end, final State state) {
        return new Run(text, start, end, state).read();
    }

    /// Lexes every line of a text.
    ///
    /// @param text the text; lines are separated by `\n`
    /// @return the pieces of each line, by the index of the line
    static List<List<Lexeme>> lines(final String text) {
        final var lines = new ArrayList<List<Lexeme>>();
        var state = State.TEXT;
        var start = 0;
        while (true) {
            final var newline = text.indexOf('\n', start);
            final var end = newline < 0 ? text.length() : newline;
            final var line = line(text, start, end, state);
            lines.add(line.lexemes());
            state = line.next();
            if (newline < 0) {
                return lines;
            }
            start = newline + 1;
        }
    }

    /// Tells whether a character separates pieces: a space or a tab.
    ///
    /// @param character the character
    /// @return `true` for white space within a line
    static boolean white(final char character) {
        return character == ' ' || character == '\t';
    }

    /// Tells whether a character ends a plain scalar inside a flow collection.
    ///
    /// @param character the character
    /// @return `true` for `,`, `[`, `]`, `{` and `}`
    static boolean flowIndicator(final char character) {
        return character == ',' || character == '[' || character == ']' || character == '{' || character == '}';
    }

    /// One reading of a line.
    private static final class Run {

        private final String text;
        private final int start;
        private final int end;
        private final State state;
        private final List<Lexeme> lexemes = new ArrayList<>();
        private final StringBuilder flow;
        private int deeper;
        private int position;
        // the indentation of the node a block scalar on this line would belong to
        private int parent;
        // the state of the next line, if this line leaves a quoted or a block scalar open
        private State next;

        Run(final String text, final int start, final int end, final State state) {
            this.text = text;
            this.start = start;
            this.end = end;
            this.state = state;
            this.flow = new StringBuilder(state.flow());
            this.deeper = state.deeper();
            this.position = start;
        }

        Line read() {
            var mode = this.state.mode();
            if (mode == Mode.BLOCK) {
                final var block = block();
                if (block != null) {
                    return block;
                }
                mode = Mode.NORMAL;
            }
            if (mode == Mode.SINGLE || mode == Mode.DOUBLE) {
                skipWhite();
                if (this.position == this.end) {
                    return new Line(List.of(), this.state, false);
                }
                final var single = mode == Mode.SINGLE;
                quoted(single, this.position, single ? Lexeme.Kind.SINGLE_MORE : Lexeme.Kind.DOUBLE_MORE);
            } else {
                indentation();
                continuation();
            }
            while (this.next == null && this.position < this.end) {
                piece();
            }
            if (this.next != null) {
                return new Line(this.lexemes, this.next, false);
            }
            final var continued = continued();
            final int plain;
            if (this.lexemes.isEmpty()) {
                // a blank line keeps a plain scalar going
                plain = this.state.mode() == Mode.NORMAL ? this.state.plain() : NO_PLAIN;
            } else if (inFlow() || this.lexemes.getLast().kind() != Lexeme.Kind.PLAIN
                    || this.lexemes.getLast().key()) {
                plain = NO_PLAIN;
            } else {
                plain = continued ? this.state.plain() : this.parent;
            }
            return new Line(this.lexemes, new State(Mode.NORMAL, awaiting(), -1, this.flow.toString(), this.deeper,
                    plain), continued);
        }

        // the indentation of the node whose value the next line may start
        private int awaiting() {
            if (inFlow()) {
                return -1;
            }
            final var last = this.lexemes.reversed().stream().map(Lexeme::kind)
                    .filter(kind -> kind != Lexeme.Kind.COMMENT).findFirst();
            if (last.isEmpty()) {
                return this.state.mode() == Mode.NORMAL ? this.state.parent() : -1;
            }
            return switch (last.get()) {
                case VALUE, ENTRY, KEY, ANCHOR, TAG, DOCUMENT_START -> this.parent;
                default -> -1;
            };
        }

        // reads a line that goes on with the plain scalar of the line before as text, whatever it starts with; leaves
        // a line that starts an entry or a comment as it is
        private void continuation() {
            final var first = this.position;
            if (this.state.mode() != Mode.NORMAL || this.state.plain() == NO_PLAIN || !this.lexemes.isEmpty()
                    || first == this.end || first - this.start <= this.state.plain()) {
                return;
            }
            final var character = this.text.charAt(first);
            final var alone = first + 1 == this.end || white(this.text.charAt(first + 1));
            if (character == '#' || (character == '-' || character == ':') && alone) {
                return;
            }
            plain(Lexeme.Kind.PLAIN);
            skipWhite();
            if (this.position < this.end && this.text.charAt(this.position) == ':') {
                // a key, which is read piece by piece
                this.lexemes.clear();
                this.position = first;
            }
        }

        // whether the line is only the next line of a plain scalar that the line before started
        private boolean continued() {
            if (this.state.mode() != Mode.NORMAL || this.state.plain() == NO_PLAIN || this.state.inFlow()
                    || inFlow()) {
                return false;
            }
            final var pieces = this.lexemes.stream().filter(lexeme -> lexeme.kind() != Lexeme.Kind.COMMENT)
                    .toList();
            return pieces.size() == 1 && pieces.getFirst().kind() == Lexeme.Kind.PLAIN && !pieces.getFirst().key()
                    && pieces.getFirst().start() - this.start > this.state.plain();
        }

        // a line of a block scalar, or null if the block ended before this line
        private Line block() {
            var indent = 0;
            while (this.start + indent < this.end && this.text.charAt(this.start + indent) == ' ') {
                indent++;
            }
            final var known = this.state.indent();
            if (this.text.substring(this.start + indent, this.end).isBlank()
                    && (known < 0 || indent < known || this.start + known >= this.end)) {
                // white space beyond the indentation is content instead
                return new Line(List.of(), this.state, false);
            }
            if (indent == 0 && (marker("---") || marker("..."))) {
                // a marker ends the document, and the block with it
                return null;
            }
            var content = known;
            if (content < 0 && indent > this.state.parent()) {
                content = indent;
            }
            if (content < 0 || indent < content) {
                return null;
            }
            return new Line(List.of(new Lexeme(Lexeme.Kind.BLOCK, this.start + content, this.end)),
                    new State(Mode.BLOCK, this.state.parent(), content, this.state.flow(), this.state.deeper(),
                    NO_PLAIN), false);
        }

        private void indentation() {
            var index = this.start;
            while (index < this.end && this.text.charAt(index) == ' ') {
                index++;
            }
            if (index < this.end && this.text.charAt(index) == '\t') {
                var after = index;
                while (after < this.end && white(this.text.charAt(after))) {
                    after++;
                }
                if (after < this.end && this.text.charAt(after) != '#' && !inFlow()) {
                    this.lexemes.add(new Lexeme(Lexeme.Kind.TAB, index, after));
                }
                index = after;
            }
            this.position = index;
            // until a key or an indicator starts a node on this line
            this.parent = this.state.mode() == Mode.NORMAL ? this.state.parent() : -1;
            if (index != this.start || inFlow()) {
                return;
            }
            if (marker("---")) {
                this.lexemes.add(new Lexeme(Lexeme.Kind.DOCUMENT_START, index, index + 3));
                this.position = index + 3;
                this.parent = -1;
            } else if (marker("...")) {
                this.lexemes.add(new Lexeme(Lexeme.Kind.DOCUMENT_END, index, index + 3));
                this.position = index + 3;
            } else if (index < this.end && this.text.charAt(index) == '%') {
                final var comment = commentStart(index);
                var last = comment;
                while (last > index && white(this.text.charAt(last - 1))) {
                    last--;
                }
                this.lexemes.add(new Lexeme(Lexeme.Kind.DIRECTIVE, index, last));
                this.position = last;
            }
        }

        private boolean marker(final String marker) {
            return this.text.startsWith(marker, this.start) && this.start + 3 <= this.end
                    && (this.start + 3 == this.end || white(this.text.charAt(this.start + 3)));
        }

        // the index of the # that starts a comment, or the end of the line
        private int commentStart(final int from) {
            for (var index = from; index < this.end; index++) {
                if (this.text.charAt(index) == '#' && (index == this.start || white(this.text.charAt(index - 1)))) {
                    return index;
                }
            }
            return this.end;
        }

        private void piece() {
            final var character = this.text.charAt(this.position);
            if (white(character)) {
                this.position++;
                return;
            }
            final var at = this.position;
            final var following = at + 1 < this.end ? this.text.charAt(at + 1) : ' ';
            final var separated = white(following) || inFlow() && flowIndicator(following);
            switch (character) {
                case '#' -> {
                    if (at == this.start || white(this.text.charAt(at - 1))) {
                        this.lexemes.add(new Lexeme(Lexeme.Kind.COMMENT, at, this.end));
                        this.position = this.end;
                    } else {
                        plain(Lexeme.Kind.RESERVED);
                    }
                }
                case '[', '{' -> {
                    open(character);
                    add(Lexeme.Kind.OPEN, at, at + 1);
                }
                case ']', '}' -> {
                    close();
                    add(Lexeme.Kind.CLOSE, at, at + 1);
                }
                case ',' -> {
                    if (inFlow()) {
                        add(Lexeme.Kind.COMMA, at, at + 1);
                    } else {
                        plain(Lexeme.Kind.PLAIN);
                    }
                }
                case '-' -> {
                    if (!inFlow() && white(following)) {
                        this.parent = at - this.start;
                        add(Lexeme.Kind.ENTRY, at, at + 1);
                    } else {
                        plain(Lexeme.Kind.PLAIN);
                    }
                }
                case '?' -> {
                    if (separated) {
                        this.parent = at - this.start;
                        add(Lexeme.Kind.KEY, at, at + 1);
                    } else {
                        plain(Lexeme.Kind.PLAIN);
                    }
                }
                case ':' -> {
                    if (separated || inFlow() && afterQuoted()) {
                        value(at);
                    } else {
                        plain(Lexeme.Kind.PLAIN);
                    }
                }
                case '&' -> add(Lexeme.Kind.ANCHOR, at, word(at + 1));
                case '*' -> add(Lexeme.Kind.ALIAS, at, word(at + 1));
                case '!' -> add(Lexeme.Kind.TAG, at, word(verbatim(at + 1)));
                case '|', '>' -> {
                    if (inFlow()) {
                        plain(Lexeme.Kind.RESERVED);
                    } else {
                        header(at);
                    }
                }
                case '"' -> quoted(false, at + 1, Lexeme.Kind.DOUBLE);
                case '\'' -> quoted(true, at + 1, Lexeme.Kind.SINGLE);
                case '@', '`', '%' -> plain(Lexeme.Kind.RESERVED);
                default -> plain(Lexeme.Kind.PLAIN);
            }
        }

        private void add(final Lexeme.Kind kind, final int from, final int to) {
            this.lexemes.add(new Lexeme(kind, from, to));
            this.position = to;
        }

        private boolean inFlow() {
            return !this.flow.isEmpty() || this.deeper > 0;
        }

        private void open(final char bracket) {
            if (this.deeper == 0 && this.flow.length() < MAX_KEPT) {
                this.flow.append(bracket);
            } else {
                this.deeper++;
            }
        }

        private void close() {
            if (this.deeper > 0) {
                this.deeper--;
            } else if (!this.flow.isEmpty()) {
                this.flow.setLength(this.flow.length() - 1);
            }
        }

        // whether the piece before is a quoted scalar or a closed collection, after which `:` needs no space
        private boolean afterQuoted() {
            if (this.lexemes.isEmpty()) {
                return false;
            }
            final var last = this.lexemes.getLast();
            return last.kind() == Lexeme.Kind.CLOSE
                    || (last.kind() == Lexeme.Kind.SINGLE || last.kind() == Lexeme.Kind.DOUBLE) && !last.open();
        }

        private void value(final int at) {
            if (!this.lexemes.isEmpty()) {
                final var last = this.lexemes.getLast();
                final var kind = last.kind();
                if (kind == Lexeme.Kind.PLAIN || kind == Lexeme.Kind.RESERVED || kind == Lexeme.Kind.ALIAS
                        || (kind == Lexeme.Kind.SINGLE || kind == Lexeme.Kind.DOUBLE) && !last.open()) {
                    var first = this.lexemes.size() - 1;
                    this.lexemes.set(first, last.asKey());
                    // an anchor or a tag of the key starts the entry
                    while (first > 0 && (this.lexemes.get(first - 1).kind() == Lexeme.Kind.ANCHOR
                            || this.lexemes.get(first - 1).kind() == Lexeme.Kind.TAG)) {
                        first--;
                    }
                    this.parent = this.lexemes.get(first).start() - this.start;
                }
            } else {
                // the value of an explicit key
                this.parent = at - this.start;
            }
            add(Lexeme.Kind.VALUE, at, at + 1);
        }

        // the end of the part of a tag in angle brackets, which may hold flow indicators; the same index if there is
        // none or if it is not closed before the next white space
        private int verbatim(final int from) {
            if (from < this.end && this.text.charAt(from) == '<') {
                for (var index = from; index < this.end && !white(this.text.charAt(index)); index++) {
                    if (this.text.charAt(index) == '>') {
                        return index + 1;
                    }
                }
            }
            return from;
        }

        // the end of the name of an anchor, an alias or a tag
        private int word(final int from) {
            var index = from;
            while (index < this.end && !white(this.text.charAt(index)) && !flowIndicator(this.text.charAt(index))) {
                index++;
            }
            return index;
        }

        private void header(final int at) {
            var index = at + 1;
            var digit = 0;
            while (index < this.end && index < at + 3) {
                final var indicator = this.text.charAt(index);
                if (indicator >= '1' && indicator <= '9' && digit == 0) {
                    digit = indicator - '0';
                } else if (indicator != '+' && indicator != '-') {
                    break;
                }
                index++;
            }
            add(Lexeme.Kind.HEADER, at, index);
            skipWhite();
            final var comment = commentStart(this.position);
            if (comment > this.position) {
                var last = comment;
                while (white(this.text.charAt(last - 1))) {
                    last--;
                }
                add(Lexeme.Kind.JUNK, this.position, last);
            }
            if (comment < this.end) {
                add(Lexeme.Kind.COMMENT, comment, this.end);
            }
            final var indent = digit > 0 ? Math.max(this.parent, 0) + digit : -1;
            this.next = new State(Mode.BLOCK, this.parent, indent, this.flow.toString(), this.deeper, NO_PLAIN);
        }

        private void quoted(final boolean single, final int from, final Lexeme.Kind kind) {
            var index = from;
            var closed = false;
            while (index < this.end) {
                final var character = this.text.charAt(index);
                if (single && character == '\'') {
                    if (index + 1 < this.end && this.text.charAt(index + 1) == '\'') {
                        index += 2;
                        continue;
                    }
                    closed = true;
                    index++;
                    break;
                }
                if (!single && character == '\\') {
                    index += 2;
                    continue;
                }
                if (!single && character == '"') {
                    closed = true;
                    index++;
                    break;
                }
                index++;
            }
            index = Math.min(index, this.end);
            final var start = kind == Lexeme.Kind.SINGLE || kind == Lexeme.Kind.DOUBLE ? from - 1 : from;
            var last = index;
            if (!closed) {
                while (last > start + 1 && white(this.text.charAt(last - 1))) {
                    last--;
                }
            }
            this.lexemes.add(new Lexeme(kind, start, last, false, !closed));
            this.position = index;
            if (!closed) {
                this.next = new State(single ? Mode.SINGLE : Mode.DOUBLE, -1, -1, this.flow.toString(),
                        this.deeper, NO_PLAIN);
            }
        }

        private void plain(final Lexeme.Kind kind) {
            final var from = this.position;
            var index = from;
            var last = from;
            final var flowing = inFlow();
            while (index < this.end) {
                final var character = this.text.charAt(index);
                if (character == ':') {
                    final var following = index + 1 < this.end ? this.text.charAt(index + 1) : ' ';
                    if (white(following) || flowing && flowIndicator(following)) {
                        break;
                    }
                } else if (character == '#' && index > from && white(this.text.charAt(index - 1))) {
                    break;
                } else if (flowing && flowIndicator(character) && index > from) {
                    break;
                }
                index++;
                if (!white(character)) {
                    last = index;
                }
            }
            add(kind, from, Math.max(last, from + 1));
        }

        private void skipWhite() {
            while (this.position < this.end && white(this.text.charAt(this.position))) {
                this.position++;
            }
        }
    }
}
