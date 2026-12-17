package name.ulbricht.albedo.lang.yaml;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;

import name.ulbricht.albedo.spi.FormatException;
import name.ulbricht.albedo.spi.FormatOption;
import name.ulbricht.albedo.spi.FormatSettings;
import name.ulbricht.albedo.spi.Formatter;

/// Lays a YAML text out by its structure, and changes nothing but white space.
///
/// Every level of a block mapping or sequence is indented by the same number of spaces; a sequence that is the value
/// of a key is indented below it or, if the option is off, stands at the column of the key. Comments take the
/// indentation of the line after them. One space follows each `:` and `-` before a value on the same line, none stands
/// between a key and its `:`, and white space at the end of a line goes. Comments at the end of the text stay in the
/// mapping or sequence they are indented for. Comments after a value, quoted scalars, flow
/// collections in brackets and the content of block scalars keep their layout; the lines of a block scalar move with
/// its key, and the further lines of a scalar or a flow collection with the line they start in.
///
/// The indentation that `.editorconfig` or the user prescribes counts in spaces, since YAML does not allow tabs. A text
/// with an error is not formatted, and the formatter checks that the result means the same as the text.
final class YamlFormatter implements Formatter {

    /// The number of spaces of one level.
    static final FormatOption<Integer> INDENT = FormatOption.number("indent", Texts.get("option.indent"), 2, 1, 32);

    /// Whether a sequence that is the value of a key is indented below it.
    static final FormatOption<Boolean> SEQUENCES = FormatOption.flag("sequences", Texts.get("option.sequences"),
            true);

    @Override
    public List<FormatOption<?>> options() {
        return List.of(INDENT, SEQUENCES);
    }

    @Override
    public String format(final String text, final FormatSettings settings) throws FormatException {
        final var result = Parser.parse(text);
        final var error = result.error();
        if (error.isPresent()) {
            throw new FormatException(error.get().message(), error.get().offset());
        }
        final var unit = settings.indentUnit(INDENT);
        final var width = unit.indexOf('\t') >= 0 ? settings.get(INDENT) : unit.length();
        final var formatted = new Layout(result, width, settings.get(SEQUENCES)).write();
        final var check = Parser.parse(formatted);
        if (check.error().isPresent() || !fingerprint(check, true).equals(fingerprint(result, true))) {
            throw new FormatException(Texts.get("error.format"), -1);
        }
        return formatted;
    }

    /// Describes what a text means: its documents, their nodes and the content of their scalars, without the layout.
    ///
    /// @param result the parsed text
    /// @param ordered whether the order of the keys of a mapping counts
    /// @return the description
    static String fingerprint(final Parser.Result result, final boolean ordered) {
        final var description = new StringBuilder();
        for (final var document : result.documents()) {
            description.append("---");
            describe(result, document.root(), ordered, description);
        }
        return description.toString();
    }

    private static void describe(final Parser.Result result, final Node node, final boolean ordered,
            final StringBuilder description) {
        switch (node) {
            case null -> description.append('~');
            case Node.Mapping mapping -> {
                description.append('{').append(mapping.anchor()).append(' ');
                final var entries = mapping.entries().stream().map(entry -> {
                    final var one = new StringBuilder();
                    describe(result, entry.key(), ordered, one);
                    one.append(':');
                    describe(result, entry.value(), ordered, one);
                    return one.append(',').toString();
                });
                (ordered ? entries : entries.sorted()).forEach(description::append);
                description.append('}');
            }
            case Node.Sequence sequence -> {
                description.append('[').append(sequence.anchor()).append(' ');
                for (final var item : sequence.items()) {
                    describe(result, item.value(), ordered, description);
                    description.append(',');
                }
                description.append(']');
            }
            case Node.Alias alias -> description.append('*').append(alias.name());
            case Node.Scalar scalar -> {
                final var text = result.text();
                description.append(scalar.style()).append('(');
                if (scalar.style() == Node.Style.LITERAL || scalar.style() == Node.Style.FOLDED) {
                    final var header = result.header(scalar);
                    description.append(text.substring(scalar.start(), header.end()).replaceAll("\\s+", " "))
                            .append('\n');
                    content(result, scalar, header, description);
                } else {
                    description.append(text.substring(scalar.start(), scalar.end()).replaceAll("\\s+", " "));
                }
                description.append(')');
            }
        }
    }

    // the lines of a block scalar without their indentation, and the line breaks at its end that its header keeps
    private static void content(final Parser.Result result, final Node.Scalar scalar, final Lexeme header,
            final StringBuilder description) {
        final var text = result.text();
        final var lines = result.lines();
        final var first = result.line(header.start());
        final var last = result.line(scalar.end() - 1);
        for (var line = first + 1; line <= last; line++) {
            for (final var lexeme : lines.get(line)) {
                description.append(text, lexeme.start(), lexeme.end());
            }
            if (line < last) {
                description.append('\n');
            }
        }
        final var indicators = text.substring(header.start(), header.end());
        if (indicators.indexOf('-') >= 0) {
            return;
        }
        if (indicators.indexOf('+') < 0) {
            description.append(last > first && last < lines.size() - 1 ? "\n" : "");
            return;
        }
        var next = last + 1;
        while (next < lines.size() && lines.get(next).isEmpty()) {
            next++;
        }
        description.repeat('\n', Math.max(0, Math.min(next, lines.size() - 1) - last - (last > first ? 0 : 1)));
    }

    /// The new layout of a text, line by line.
    private static final class Layout {

        private final Parser.Result result;
        private final String text;
        private final int width;
        private final boolean sequences;
        private final String[] lines;
        // the spaces before each line, and its new indentation, -1 while not decided
        private final int[] old;
        private final int[] indent;
        // in a block scalar: the indentation of its content, and how far its lines move; otherwise -1 and 0
        private final int[] block;
        private final int[] shift;
        // the white space between pieces of each line that becomes a number of spaces: start, end, spaces
        private final List<List<int[]>> gaps = new ArrayList<>();
        // the old and the new column of each entry and item of the current document, in the order of the text
        private final List<int[]> levels = new ArrayList<>();

        Layout(final Parser.Result result, final int width, final boolean sequences) {
            this.result = result;
            this.text = result.text();
            this.width = width;
            this.sequences = sequences;
            this.lines = this.text.split("\n", -1);
            this.old = new int[this.lines.length];
            this.indent = new int[this.lines.length];
            this.block = new int[this.lines.length];
            this.shift = new int[this.lines.length];
            Arrays.fill(this.indent, -1);
            Arrays.fill(this.block, -1);
            for (var line = 0; line < this.lines.length; line++) {
                var spaces = 0;
                while (spaces < this.lines[line].length() && this.lines[line].charAt(spaces) == ' ') {
                    spaces++;
                }
                this.old[line] = spaces;
                this.gaps.add(new ArrayList<>());
            }
        }

        String write() {
            for (final var document : this.result.documents()) {
                final var root = document.root();
                this.levels.clear();
                if (root != null) {
                    place(root, startsLine(root.start()) ? 0 : oldColumn(root.start()), -1, -1);
                }
            }
            comments();
            final var output = new ArrayList<String>(this.lines.length);
            var delta = 0;
            for (var line = 0; line < this.lines.length; line++) {
                final var raw = this.lines[line];
                if (this.block[line] >= 0) {
                    final var empty = raw.chars().allMatch(c -> c == ' ') && raw.length() <= this.block[line];
                    output.add(empty ? "" : " ".repeat(Math.max(0, this.old[line] + this.shift[line]))
                            + raw.substring(this.old[line]));
                    continue;
                }
                if (raw.isBlank()) {
                    output.add("");
                    continue;
                }
                if (this.indent[line] >= 0) {
                    delta = this.indent[line] - this.old[line];
                } else if (!marker(line)) {
                    // a line the structure does not place moves with the line before
                    this.indent[line] = Math.max(0, this.old[line] + delta);
                }
                final var written = " ".repeat(this.indent[line] >= 0 ? this.indent[line] : this.old[line])
                        + content(line);
                output.add(keep(line) ? written : written.stripTrailing());
            }
            return String.join("\n", output);
        }

        private void place(final Node node, final int column, final int newParent, final int oldParent) {
            if (startsLine(node.start())) {
                set(line(node.start()), column);
            }
            for (var line = line(node.start()) + 1; line < line(contentStart(node)); line++) {
                // a further line with an anchor or a tag
                if (!this.result.lines().get(line).isEmpty()) {
                    set(line, column);
                }
            }
            switch (node) {
                case Node.Mapping mapping when !mapping.flow() -> {
                    for (final var entry : mapping.entries()) {
                        entry(entry, column);
                    }
                }
                case Node.Sequence sequence when !sequence.flow() -> {
                    for (final var item : sequence.items()) {
                        if (startsLine(item.start())) {
                            set(line(item.start()), column);
                        }
                        this.levels.add(new int[] {oldColumn(item.start()), column});
                        child(item.value(), item.start() + 1, column, oldColumn(item.start()), false);
                    }
                }
                case Node.Scalar scalar -> scalar(scalar, newParent, oldParent);
                case Node.Mapping _, Node.Sequence _ -> flow(node, newParent);
                case Node.Alias _ -> {
                    // an alias is one piece
                }
            }
        }

        private void entry(final Node.Entry entry, final int column) {
            if (entry.first()) {
                set(line(entry.start()), column);
            }
            final var key = entry.key();
            final var oldColumn = oldColumn(entry.start());
            this.levels.add(new int[] {oldColumn, column});
            final var colon = colon(key.end(), entry.end());
            if (this.text.charAt(entry.start()) == '?') {
                child(key, entry.start() + 1, column, oldColumn, false);
                if (colon != null) {
                    if (startsLine(colon.start())) {
                        set(line(colon.start()), column);
                    }
                    child(entry.value(), colon.end(), column, oldColumn, false);
                }
                return;
            }
            if (colon != null) {
                gap(key.end(), colon.start(), 0);
                child(entry.value(), colon.end(), column, oldColumn, true);
            }
        }

        // a value after an indicator, on its line or below it
        private void child(final Node value, final int after, final int column, final int oldColumn,
                final boolean ofKey) {
            if (value == null || value.start() == value.end()) {
                // no value, or one that is not written, as the key after a lone `?`
                return;
            }
            final var line = line(after - 1);
            if (line(value.start()) == line) {
                gap(after, value.start(), 1);
            }
            final var content = contentStart(value);
            if (line(content) == line) {
                place(value, newColumn(line, content), column, oldColumn);
                return;
            }
            // at the column of the key an anchor or a tag on a line of its own would not belong to the sequence
            final var level = ofKey && value instanceof final Node.Sequence sequence && !sequence.flow()
                    && !this.sequences && !propertyBetween(line, line(content)) ? column : column + this.width;
            place(value, level, column, oldColumn);
        }

        // whether an anchor or a tag stands on a line between two lines
        private boolean propertyBetween(final int above, final int below) {
            return this.result.lines().subList(above + 1, below).stream().flatMap(List::stream)
                    .anyMatch(lexeme -> lexeme.kind() == Lexeme.Kind.ANCHOR || lexeme.kind() == Lexeme.Kind.TAG);
        }

        private void scalar(final Node.Scalar scalar, final int newParent, final int oldParent) {
            final var last = line(Math.max(scalar.start(), scalar.end() - 1));
            if (scalar.style() == Node.Style.LITERAL || scalar.style() == Node.Style.FOLDED) {
                final var first = line(this.result.header(scalar).start());
                for (var line = line(scalar.start()) + 1; line <= first; line++) {
                    // the header below an anchor or a tag, or one of those; a comment follows the line after it
                    final var lexemes = this.result.lines().get(line);
                    if (!lexemes.isEmpty() && lexemes.getFirst().kind() != Lexeme.Kind.COMMENT) {
                        set(line, Math.max(0, this.old[line] + newParent - oldParent));
                    }
                }
                var content = -1;
                for (var line = first + 1; line <= last && content < 0; line++) {
                    for (final var lexeme : this.result.lines().get(line)) {
                        content = lexeme.start() - this.result.lineStarts()[line];
                    }
                }
                for (var line = first + 1; line <= last; line++) {
                    this.block[line] = Math.max(content, 0);
                    this.shift[line] = newParent - oldParent;
                }
                return;
            }
            for (var line = line(scalar.start()) + 1; line <= last; line++) {
                if (!this.result.lines().get(line).isEmpty()) {
                    set(line, newParent < 0 ? 0 : newParent + this.width);
                }
            }
        }

        // the further lines of a flow collection move with the line it starts in
        private void flow(final Node node, final int newParent) {
            final var first = line(node.start());
            final var delta = newColumn(first, node.start()) - oldColumn(node.start());
            for (var line = first + 1; line <= line(Math.max(node.start(), node.end() - 1)); line++) {
                if (!this.result.lines().get(line).isEmpty()) {
                    set(line, Math.max(this.old[line] + delta, newParent + 1));
                }
            }
        }

        // a comment takes the indentation of the next line with something else; at the end of the text it stays in the
        // collection it is indented for
        private void comments() {
            final var open = open();
            var next = -1;
            for (var line = this.lines.length - 1; line >= 0; line--) {
                final var lexemes = this.result.lines().get(line);
                if (this.block[line] >= 0 || lexemes.isEmpty()) {
                    continue;
                }
                if (lexemes.size() == 1 && lexemes.getFirst().kind() == Lexeme.Kind.COMMENT) {
                    set(line, next >= 0 ? next : within(open, this.old[line]));
                } else {
                    next = this.indent[line] >= 0 ? this.indent[line] : this.old[line];
                }
            }
        }

        // the old and the new columns of the entries and items around the end of the text, from the innermost one
        private List<int[]> open() {
            final var open = new ArrayList<int[]>();
            for (final var level : this.levels.reversed()) {
                if (open.isEmpty() || level[0] < open.getLast()[0]) {
                    open.add(level);
                }
            }
            return open;
        }

        // the new column of a comment at the end of the text: that of the entries it is aligned with, or one level
        // below the entry it is indented deeper than, but no deeper than it was, where a block scalar may be
        private int within(final List<int[]> open, final int column) {
            var limit = Integer.MAX_VALUE;
            for (final var level : open) {
                if (column >= level[0]) {
                    return Math.min(limit, level[1] + Math.min(this.width, column - level[0]));
                }
                limit = level[1];
            }
            return open.isEmpty() ? column : 0;
        }

        // the first `:` after a key
        private Lexeme colon(final int from, final int to) {
            for (var line = line(from); line <= line(Math.max(from, to - 1)); line++) {
                for (final var lexeme : this.result.lines().get(line)) {
                    if (lexeme.kind() == Lexeme.Kind.VALUE && lexeme.start() >= from) {
                        return lexeme;
                    }
                }
            }
            return null;
        }

        private static int contentStart(final Node node) {
            return switch (node) {
                case Node.Mapping mapping when !mapping.flow() && !mapping.entries().isEmpty() ->
                    mapping.entries().getFirst().start();
                case Node.Sequence sequence when !sequence.flow() && !sequence.items().isEmpty() ->
                    sequence.items().getFirst().start();
                default -> node.start();
            };
        }

        // makes the white space between two pieces on a line a number of spaces
        private void gap(final int start, final int end, final int spaces) {
            if (end < start || end - start == spaces || line(start) != line(end)
                    || !this.text.substring(start, end).chars().allMatch(c -> c == ' ')) {
                return;
            }
            this.gaps.get(line(start)).add(new int[] {start, end, spaces});
        }

        private String content(final int line) {
            final var base = this.result.lineStarts()[line] + this.old[line];
            final var content = new StringBuilder(this.lines[line].substring(this.old[line]));
            final var gaps = new ArrayList<>(this.gaps.get(line));
            gaps.sort(Comparator.comparingInt((int[] gap) -> gap[0]).reversed());
            for (final var gap : gaps) {
                content.replace(gap[0] - base, gap[1] - base, " ".repeat(gap[2]));
            }
            return content.toString();
        }

        private int newColumn(final int line, final int offset) {
            var column = (this.indent[line] >= 0 ? this.indent[line] : this.old[line])
                    + offset - this.result.lineStarts()[line] - this.old[line];
            for (final var gap : this.gaps.get(line)) {
                if (gap[1] <= offset) {
                    column += gap[2] - (gap[1] - gap[0]);
                }
            }
            return column;
        }

        private int oldColumn(final int offset) {
            return offset - this.result.lineStarts()[line(offset)];
        }

        private boolean startsLine(final int offset) {
            final var line = line(offset);
            return this.text.substring(this.result.lineStarts()[line], offset).isBlank();
        }

        private void set(final int line, final int column) {
            if (this.indent[line] < 0) {
                this.indent[line] = column;
            }
        }

        private boolean marker(final int line) {
            final var lexemes = this.result.lines().get(line);
            return !lexemes.isEmpty() && (lexemes.getFirst().kind().marker()
                    || lexemes.getFirst().kind() == Lexeme.Kind.DIRECTIVE);
        }

        // whether white space at the end of a line is inside a quoted scalar
        private boolean keep(final int line) {
            final var lexemes = this.result.lines().get(line);
            return !lexemes.isEmpty() && lexemes.getLast().kind().quoted() && lexemes.getLast().open();
        }

        private int line(final int offset) {
            return this.result.line(offset);
        }
    }
}
