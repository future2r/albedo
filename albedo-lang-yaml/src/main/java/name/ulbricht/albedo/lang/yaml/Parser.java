package name.ulbricht.albedo.lang.yaml;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Pattern;

import name.ulbricht.albedo.spi.Diagnostic;
import name.ulbricht.albedo.spi.Fix;
import name.ulbricht.albedo.spi.Preview;
import name.ulbricht.albedo.spi.Severity;

/// Reads a YAML text into documents of [Node]s and finds its problems on the way.
///
/// The parser knows what YAML files in practice hold: block mappings and sequences by their indentation, flow
/// collections in brackets, scalars in every style, block scalars with `|` and `>`, anchors, aliases and tags, explicit
/// keys with `?`, directives and several documents in a stream. An error does not stop it: a line that does not fit
/// is reported and skipped, and the parser goes on with the next one, so the tree holds everything around the error.
/// Only a node nested deeper than [#MAX_DEPTH] ends the reading. A flow collection as the key of a block mapping, such
/// as `[a, b]: c`, is not supported and reported as an error.
final class Parser {

    /// How deep collections may be nested; what works on the tree calls itself for every level.
    static final int MAX_DEPTH = 500;

    private static final int SHOWN = 20;
    private static final Pattern VERSION = Pattern.compile("(\\d+)\\.(\\d+)");

    private final String text;
    private final int[] lineStarts;
    private final List<List<Lexeme>> lines;
    private final boolean[] commented;
    private final List<Lex> lexes = new ArrayList<>();
    private final List<Diagnostic> diagnostics = new ArrayList<>();
    private final Map<String, Integer> anchors = new HashMap<>();
    private int index;
    private boolean lost;
    // how many collections are open, and whether there were too many
    private int depth;
    private boolean stopped;

    private Parser(final String text) {
        this.text = text;
        this.lines = Lexer.lines(text);
        this.lineStarts = new int[this.lines.size()];
        this.commented = new boolean[this.lines.size()];
        var start = 0;
        for (var line = 0; line < this.lines.size(); line++) {
            this.lineStarts[line] = start;
            final var newline = text.indexOf('\n', start);
            start = newline + 1;
            var first = true;
            for (final var lexeme : this.lines.get(line)) {
                if (lexical(lexeme)) {
                    if (lexeme.kind() == Lexeme.Kind.COMMENT) {
                        this.commented[line] = true;
                    }
                    continue;
                }
                this.lexes.add(new Lex(lexeme, line, lexeme.start() - this.lineStarts[line], first));
                first = false;
            }
        }
    }

    /// Reads a text.
    ///
    /// @param text the text; lines are separated by `\n`
    /// @return the documents, the problems and the pieces of every line
    static Result parse(final String text) {
        final var parser = new Parser(text);
        final var documents = parser.run();
        final var diagnostics = new ArrayList<>(parser.diagnostics);
        diagnostics.sort(Comparator.comparingInt(Diagnostic::offset));
        return new Result(text, documents, parser.lines, parser.lineStarts, diagnostics, !parser.lost);
    }

    /// What the parser read.
    ///
    /// @param text the text
    /// @param documents the documents, in their order
    /// @param lines the pieces of each line, by the index of the line, comments included
    /// @param lineStarts the index of the first character of each line
    /// @param diagnostics the problems, ordered by their offset
    /// @param complete `false` if parts of the text were skipped because of an error
    record Result(String text, List<Node.Document> documents, List<List<Lexeme>> lines, int[] lineStarts,
            List<Diagnostic> diagnostics, boolean complete) {

        /// Returns the first error.
        ///
        /// @return the first problem with the severity of an error, if there is one
        Optional<Diagnostic> error() {
            return this.diagnostics.stream().filter(diagnostic -> diagnostic.severity() == Severity.ERROR)
                    .findFirst();
        }

        /// Returns the line that holds an index.
        ///
        /// @param offset the index of a character
        /// @return the index of its line
        int line(final int offset) {
            final var found = Arrays.binarySearch(this.lineStarts, offset);
            return found >= 0 ? found : -found - 2;
        }

        /// Returns the header of a block scalar, which an anchor or a tag may stand before, also on a line above.
        ///
        /// @param scalar a scalar with `|` or `>`
        /// @return the piece of its header
        Lexeme header(final Node.Scalar scalar) {
            var line = line(scalar.start());
            while (true) {
                for (final var lexeme : this.lines.get(line)) {
                    if (lexeme.kind() == Lexeme.Kind.HEADER && lexeme.start() >= scalar.start()) {
                        return lexeme;
                    }
                }
                line++;
            }
        }
    }

    // a piece with its place, as the parser walks through them
    private record Lex(Lexeme lexeme, int line, int column, boolean first) {

        Lexeme.Kind kind() {
            return this.lexeme.kind();
        }

        int start() {
            return this.lexeme.start();
        }

        int end() {
            return this.lexeme.end();
        }
    }

    // anchors and tags before a node
    private record Properties(int start, int end, String anchor) {

        // where a node with its properties starts, which are null if it has none
        static int start(final Properties properties, final Lex node) {
            return properties != null ? properties.start() : node.start();
        }

        // the anchor of a node; empty if it has none
        static String anchor(final Properties properties) {
            return properties != null ? properties.anchor() : "";
        }
    }

    // what stands between two commas of a flow collection; key and value are null where none is written
    private record FlowPart(Node key, Node value, boolean pair, int start, int end) {

        Node.Entry entry() {
            final var name = this.key != null ? this.key
                    : new Node.Scalar(this.start, this.start, "", Node.Style.EMPTY, "");
            return new Node.Entry(name, this.value, this.start, this.end, false);
        }

        // in a sequence, a key with its value is a mapping of its own
        Node.Item item() {
            final var node = this.pair ? new Node.Mapping(this.start, this.end, "", true, List.of(entry())) : this.key;
            return new Node.Item(node, this.start, this.end);
        }
    }

    // where a node stands
    private enum Context {
        // at the top of a document
        ROOT,
        // after the `:` of a key on its line
        VALUE,
        // after the `-` of an item
        ITEM,
        // after the `?` of an explicit key or its `:`
        EXPLICIT
    }

    // the pieces that are checked on their own and that the parser skips
    private boolean lexical(final Lexeme lexeme) {
        switch (lexeme.kind()) {
            case COMMENT -> {
                return true;
            }
            case TAB -> {
                final var whitespace = this.text.substring(lexeme.start(), lexeme.end());
                error(lexeme.start(), lexeme.length(), Texts.get("error.tab"),
                        Fix.replace(Texts.get("fix.spaces"), lexeme.start(), lexeme.length(),
                                whitespace.replace("\t", "  ")));
                return true;
            }
            case JUNK -> {
                error(lexeme.start(), lexeme.length(), Texts.get("error.junk"),
                        Fix.delete(Texts.get("fix.removeText"), lexeme.start(), lexeme.length()));
                return true;
            }
            case RESERVED -> {
                final var written = this.text.substring(lexeme.start(), lexeme.end());
                error(lexeme.start(), 1, Texts.format("error.reserved", written.substring(0, 1)),
                        Fix.replace(Texts.get("fix.quote"), lexeme.start(), lexeme.length(),
                                Scalars.singleQuoted(written)));
                return false;
            }
            case DOUBLE, DOUBLE_MORE -> {
                for (final var escape : Escapes.find(this.text, lexeme.start(), lexeme.end())) {
                    if (!escape.valid()) {
                        error(escape.start(), escape.end() - escape.start(), Texts.format("error.escape",
                                this.text.substring(escape.start(), escape.end())),
                                Fix.insert(Texts.get("fix.escape"), escape.start(), "\\"));
                    }
                }
                return false;
            }
            default -> {
                return false;
            }
        }
    }

    private List<Node.Document> run() {
        final var documents = new ArrayList<Node.Document>();
        while (peek() != null) {
            final var start = peek().start();
            Lex directive = null;
            while (is(Lexeme.Kind.DIRECTIVE)) {
                directive = next();
                directive(directive);
            }
            this.anchors.clear();
            var line = -1;
            if (is(Lexeme.Kind.DOCUMENT_START)) {
                line = next().line();
            } else if (directive != null) {
                final var at = directive.line() + 1 < this.lineStarts.length ? this.lineStarts[directive.line() + 1]
                        : this.text.length();
                error(directive.start(), directive.lexeme().length(), Texts.get("error.directiveEnd"),
                        Fix.insert(Texts.get("fix.documentStart"), at, at < this.text.length() ? "---\n" : "\n---"));
            }
            Node root = null;
            if (inDocument()) {
                root = value(-1, line, Context.ROOT);
            }
            while (inDocument()) {
                unexpected(peek());
                skipLine();
            }
            var end = this.index > 0 ? this.lexes.get(this.index - 1).end() : start;
            if (is(Lexeme.Kind.DOCUMENT_END)) {
                final var marker = next();
                end = marker.end();
                while (peek() != null && peek().line() == marker.line()) {
                    unexpected(peek());
                    skipLine();
                }
            }
            documents.add(new Node.Document(start, Math.max(start, end), root));
        }
        return documents;
    }

    private boolean inDocument() {
        final var next = peek();
        return next != null && !next.kind().marker() && next.kind() != Lexeme.Kind.DIRECTIVE;
    }

    private void directive(final Lex directive) {
        final var words = this.text.substring(directive.start() + 1, directive.end()).strip().split("[ \t]+");
        switch (words[0]) {
            case "YAML" -> {
                final var version = VERSION.matcher(words.length > 1 ? words[1] : "");
                if (!version.matches() || !"1".equals(version.group(1))) {
                    error(directive.start(), directive.lexeme().length(),
                            Texts.format("error.version", words.length > 1 ? words[1] : ""));
                } else if (!version.group(2).matches("0*[0-2]")) {
                    warning(directive.start(), directive.lexeme().length(),
                            Texts.format("warning.version", words[1]));
                }
            }
            case "TAG" -> {
                // the handles of tags are not resolved
            }
            default -> warning(directive.start(), directive.lexeme().length(),
                    Texts.format("warning.directive", "%" + words[0]));
        }
    }

    // the value after an indicator on a line, whose node is indented by n
    private Node value(final int n, final int line, final Context context) {
        if (!inDocument() || tooDeep()) {
            return null;
        }
        this.depth++;
        try {
            return valueHere(n, line, context);
        } finally {
            this.depth--;
        }
    }

    // whether the next piece is nested too deeply, which is reported and ends the reading
    private boolean tooDeep() {
        if (this.depth < MAX_DEPTH) {
            return false;
        }
        final var head = peek();
        error(head.start(), head.lexeme().length(), Texts.get("error.depth"));
        this.lost = true;
        this.stopped = true;
        this.index = this.lexes.size();
        return true;
    }

    private Node valueHere(final int n, final int line, final Context context) {
        if (keyAhead()) {
            return mappingAhead(n, line, context);
        }
        final var properties = properties(true);
        if (!inDocument()) {
            return empty(properties);
        }
        final var start = peek();
        final var sequence = start.kind() == Lexeme.Kind.ENTRY;
        final var mapping = start.kind() == Lexeme.Kind.KEY || keyAhead();
        final var sameLine = start.line() == line;
        if (sameLine && context == Context.VALUE && (sequence || mapping)) {
            mappingHere(start);
            return empty(properties);
        }
        // the items of a sequence may stand right below its key
        final var belowKey = start.column() == n && sequence && context == Context.VALUE;
        if (!sameLine && start.column() <= n && !belowKey) {
            return empty(properties);
        }
        if (sequence) {
            return sequence(start.column(), properties);
        }
        return mapping ? mapping(start.column(), properties) : node(n, properties);
    }

    // the mapping that starts with the key ahead, or `null` if it is no value here
    private Node mappingAhead(final int n, final int line, final Context context) {
        final var head = peek();
        if (head.line() == line && context == Context.VALUE) {
            mappingHere(head);
            return null;
        }
        return head.line() == line || head.column() > n ? mapping(head.column(), null) : null;
    }

    // a mapping or a sequence on the line of a key, as in `a: b: c`
    private void mappingHere(final Lex start) {
        final var line = start.line();
        var end = start.end();
        var at = start;
        final var sequence = start.kind() == Lexeme.Kind.ENTRY;
        for (var ahead = this.index; ahead < this.lexes.size() && this.lexes.get(ahead).line() == line; ahead++) {
            end = this.lexes.get(ahead).end();
            if (at == start && !sequence && this.lexes.get(ahead).kind() == Lexeme.Kind.VALUE) {
                at = this.lexes.get(ahead);
            }
        }
        final var written = this.text.substring(start.start(), end);
        error(at.start(), at.lexeme().length(), Texts.get(sequence ? "error.sequenceHere" : "error.mappingHere"),
                Fix.replace(Texts.get("fix.quote"), start.start(), end - start.start(),
                        Scalars.singleQuoted(written)));
        skipLine();
    }

    private Node node(final int n, final Properties properties) {
        final var start = peek();
        return switch (start.kind()) {
            case OPEN -> flow(properties);
            case ALIAS -> alias(properties);
            case HEADER -> blockScalar(properties);
            case PLAIN, RESERVED -> plain(n, properties, false);
            case SINGLE, DOUBLE -> quoted(properties);
            default -> {
                unexpected(start);
                skipLine();
                yield empty(properties);
            }
        };
    }

    private Node.Mapping mapping(final int column, final Properties properties) {
        final var start = Properties.start(properties, peek());
        final var entries = new ArrayList<Node.Entry>();
        final var removals = new ArrayList<List<Fix.Replacement>>();
        var first = true;
        while (inDocument()) {
            final var head = peek();
            if (!first) {
                if (head.first() && head.column() < column) {
                    break;
                }
                if (misplaced(head, column, entries.isEmpty() ? start : entries.getLast().start())) {
                    continue;
                }
            }
            first = false;
            final var entry = entry(column);
            if (entry == null) {
                expectedKey(head);
                skipLine();
                continue;
            }
            entries.add(entry);
            removals.add(entry.first() ? lines(line(entry.start()), line(entry.end() - 1)) : null);
        }
        duplicates(entries, removals);
        final var end = entries.isEmpty() ? start : Math.max(start, entries.getLast().end());
        return new Node.Mapping(start, end, Properties.anchor(properties), false, entries);
    }

    // an entry of a block mapping; null, and nothing read, if no key starts here
    private Node.Entry entry(final int column) {
        final var head = peek();
        if (keyAhead()) {
            final var key = key();
            final var colon = next();
            final var value = value(column, colon.line(), Context.VALUE);
            return new Node.Entry(key, value, head.start(), value != null ? value.end() : colon.end(), head.first());
        }
        return head.kind() == Lexeme.Kind.KEY ? explicitEntry(column) : null;
    }

    // an entry whose key follows a `?`; its value, after a `:` of its own, may be missing
    private Node.Entry explicitEntry(final int column) {
        final var question = next();
        final var written = value(column, question.line(), Context.EXPLICIT);
        final var key = written != null ? written
                : new Node.Scalar(question.end(), question.end(), "", Node.Style.EMPTY, "");
        final var colon = peek();
        if (colon == null || colon.kind() != Lexeme.Kind.VALUE || colon.first() && colon.column() != column) {
            return new Node.Entry(key, null, question.start(), key.end(), question.first());
        }
        next();
        final var value = value(column, colon.line(), Context.EXPLICIT);
        return new Node.Entry(key, value, question.start(), value != null ? value.end() : colon.end(),
                question.first());
    }

    private Node.Sequence sequence(final int column, final Properties properties) {
        final var start = Properties.start(properties, peek());
        final var items = new ArrayList<Node.Item>();
        var first = true;
        while (inDocument()) {
            final var head = peek();
            if (!first) {
                if (head.first() && head.column() < column) {
                    break;
                }
                if (misplaced(head, column, items.isEmpty() ? start : items.getLast().start())) {
                    continue;
                }
            }
            if (head.kind() != Lexeme.Kind.ENTRY) {
                break;
            }
            first = false;
            final var dash = next();
            final var value = value(column, dash.line(), Context.ITEM);
            items.add(new Node.Item(value, dash.start(), value != null ? value.end() : dash.end()));
        }
        final var end = items.isEmpty() ? start : items.getLast().end();
        return new Node.Sequence(start, end, Properties.anchor(properties), false, items);
    }

    // reports and skips what cannot start the next entry of a block collection: a piece behind others on its line, or
    // one indented deeper than the entries; sibling is the start of the entry before
    private boolean misplaced(final Lex head, final int column, final int sibling) {
        if (!head.first()) {
            unexpected(head);
            skipLine();
            return true;
        }
        if (head.column() > column) {
            badIndentation(head, column, line(sibling));
            return true;
        }
        return false;
    }

    // a key on one line: its properties and a scalar or an alias
    private Node key() {
        final var properties = properties(false);
        final var scalar = peek();
        if (scalar.kind() == Lexeme.Kind.ALIAS) {
            return alias(properties);
        }
        next();
        final var style = switch (scalar.kind()) {
            case SINGLE -> Node.Style.SINGLE;
            case DOUBLE -> Node.Style.DOUBLE;
            default -> Node.Style.PLAIN;
        };
        return new Node.Scalar(Properties.start(properties, scalar), scalar.end(), Properties.anchor(properties),
                style, Scalars.value(this.text, scalar.lexeme()));
    }

    // whether the next pieces on their line, after anchors and tags, are a key and its `:`
    private boolean keyAhead() {
        var ahead = this.index;
        final var line = this.lexes.get(ahead).line();
        while (ahead < this.lexes.size() && this.lexes.get(ahead).line() == line
                && (this.lexes.get(ahead).kind() == Lexeme.Kind.ANCHOR
                        || this.lexes.get(ahead).kind() == Lexeme.Kind.TAG)) {
            ahead++;
        }
        return ahead < this.lexes.size() && this.lexes.get(ahead).line() == line
                && this.lexes.get(ahead).lexeme().key();
    }

    // the anchors and tags before a node; in a block collection, those before a key on a line below belong to the key
    private Properties properties(final boolean block) {
        Properties properties = null;
        while ((is(Lexeme.Kind.ANCHOR) || is(Lexeme.Kind.TAG))
                && !(block && properties != null && peek().first() && keyAhead())) {
            final var property = next();
            var anchor = Properties.anchor(properties);
            if (property.kind() == Lexeme.Kind.ANCHOR) {
                anchor = this.text.substring(property.start() + 1, property.end());
                final var defined = this.anchors.put(anchor, property.line());
                if (defined != null) {
                    warning(property.start(), property.lexeme().length(),
                            Texts.format("warning.anchor", anchor, String.valueOf(defined + 1)));
                }
            }
            properties = new Properties(Properties.start(properties, property), property.end(), anchor);
        }
        return properties;
    }

    private static Node empty(final Properties properties) {
        return properties == null ? null
                : new Node.Scalar(properties.start(), properties.end(), properties.anchor(), Node.Style.EMPTY, "");
    }

    // an alias, which cannot have an anchor or a tag of its own
    private Node.Alias alias(final Properties properties) {
        final var alias = next();
        if (properties != null) {
            error(alias.start(), alias.lexeme().length(), Texts.get("error.aliasProperties"));
        }
        final var name = this.text.substring(alias.start() + 1, alias.end());
        if (!this.anchors.containsKey(name)) {
            error(alias.start(), alias.lexeme().length(), Texts.format("error.alias", name));
        }
        return new Node.Alias(alias.start(), alias.end(), name);
    }

    // a plain scalar with the lines it goes on in: lines indented deeper than n, or any line in a flow collection
    private Node.Scalar plain(final int n, final Properties properties, final boolean flow) {
        final var first = next();
        final var value = new StringBuilder(this.text.substring(first.start(), first.end()));
        var last = first;
        while (goesOn(last, n, flow)) {
            last = next();
            value.append(' ').append(this.text, last.start(), last.end());
        }
        return new Node.Scalar(Properties.start(properties, first), last.end(), Properties.anchor(properties),
                Node.Style.PLAIN, value.toString());
    }

    // whether the next piece goes on with a plain scalar, whose last piece so far is given
    private boolean goesOn(final Lex last, final int n, final boolean flow) {
        final var more = peek();
        if (more == null || more.kind() != Lexeme.Kind.PLAIN || more.lexeme().key() || !more.first()
                || more.line() == last.line()) {
            return false;
        }
        if (!flow && (more.column() <= n || !alone(this.index))) {
            return false;
        }
        // a comment ends the scalar
        for (var line = last.line(); line < more.line(); line++) {
            if (this.commented[line]) {
                return false;
            }
        }
        return true;
    }

    // whether a piece is the only one on its line
    private boolean alone(final int at) {
        final var line = this.lexes.get(at).line();
        return at + 1 >= this.lexes.size() || this.lexes.get(at + 1).line() != line;
    }

    private Node.Scalar quoted(final Properties properties) {
        final var first = next();
        final var value = new StringBuilder(Scalars.value(this.text, first.lexeme()).strip());
        var last = first;
        while (last.lexeme().open() && peek() != null
                && (peek().kind() == Lexeme.Kind.SINGLE_MORE || peek().kind() == Lexeme.Kind.DOUBLE_MORE)) {
            last = next();
            final var more = last.lexeme();
            final var end = more.open() ? more.end() : more.end() - 1;
            final var piece = more.kind() == Lexeme.Kind.SINGLE_MORE
                    ? this.text.substring(more.start(), end).replace("''", "'")
                    : Escapes.decode(this.text, more.start(), end);
            value.append(' ').append(piece.strip());
        }
        final var single = first.kind() == Lexeme.Kind.SINGLE;
        if (last.lexeme().open()) {
            this.lost = true;
            error(first.start(), 1, Texts.get("error.string"),
                    Fix.insert(Texts.get("fix.closeQuote"), first.end(), single ? "'" : closingQuote(first)));
        }
        return new Node.Scalar(Properties.start(properties, first), last.end(), Properties.anchor(properties),
                single ? Node.Style.SINGLE : Node.Style.DOUBLE, value.toString());
    }

    // the double quote that closes a piece; a backslash at its end that would escape the quote is escaped before it
    private String closingQuote(final Lex piece) {
        var backslash = piece.end();
        while (backslash > piece.start() && this.text.charAt(backslash - 1) == '\\') {
            backslash--;
        }
        final var dangling = (piece.end() - backslash) % 2 == 1;
        return dangling ? "\\\"" : "\"";
    }

    private Node.Scalar blockScalar(final Properties properties) {
        final var header = next();
        var end = header.end();
        var value = "";
        while (is(Lexeme.Kind.BLOCK)) {
            final var line = next();
            if (end == header.end()) {
                value = this.text.substring(line.start(), line.end()).strip();
            }
            end = line.end();
        }
        final var style = this.text.charAt(header.start()) == '|' ? Node.Style.LITERAL : Node.Style.FOLDED;
        return new Node.Scalar(Properties.start(properties, header), end, Properties.anchor(properties), style,
                value);
    }

    private Node flow(final Properties properties) {
        if (tooDeep()) {
            return empty(properties);
        }
        this.depth++;
        try {
            return new FlowCollection().read(properties);
        } finally {
            this.depth--;
        }
    }

    /// Reads one flow collection, from its opening bracket on.
    private final class FlowCollection {

        private final Lex open = next();
        private final boolean mapping = Parser.this.text.charAt(this.open.start()) == '{';
        private final String closing = this.mapping ? "}" : "]";
        // the entries of a mapping, each with what removes it from the text
        private final List<Node.Entry> entries = new ArrayList<>();
        private final List<List<Fix.Replacement>> removals = new ArrayList<>();
        // the items of a sequence
        private final List<Node.Item> items = new ArrayList<>();
        // the end of what was read so far
        private int end = this.open.end();
        // the start of the last comma, -1 before the first one
        private int comma = -1;

        Node read(final Properties properties) {
            while (peek() != null && !is(Lexeme.Kind.CLOSE)) {
                part();
            }
            if (peek() == null) {
                // inside brackets a `---` starts no document, so only the end of the text gets here
                Parser.this.lost = true;
                error(this.open.start(), 1,
                        Texts.format("error.unclosed", this.mapping ? "{" : "[", this.closing),
                        Fix.insert(Texts.format("fix.close", this.closing), this.end, this.closing));
            } else {
                close();
            }
            final var start = Properties.start(properties, this.open);
            final var anchor = Properties.anchor(properties);
            if (this.mapping) {
                duplicates(this.entries, this.removals);
                return new Node.Mapping(start, this.end, anchor, true, this.entries);
            }
            return new Node.Sequence(start, this.end, anchor, true, this.items);
        }

        private void close() {
            final var bracket = next();
            this.end = bracket.end();
            if (!Parser.this.text.startsWith(this.closing, bracket.start())) {
                error(bracket.start(), 1, Texts.format("error.mismatch", this.closing),
                        Fix.replace(Texts.format("fix.replace", this.closing), bracket.start(), 1, this.closing));
            }
        }

        // an entry or an item with the comma after it
        private void part() {
            final var head = peek();
            if (head.kind() == Lexeme.Kind.COMMA) {
                next();
                error(head.start(), 1, Texts.get("error.emptyEntry"),
                        Fix.delete(Texts.get("fix.removeComma"), head.start(), 1));
                return;
            }
            final var before = Parser.this.index;
            final var part = flowPart();
            if (Parser.this.index == before) {
                unexpected(head);
                next();
                return;
            }
            if (this.mapping) {
                this.entries.add(part.entry());
                this.removals.add(this.comma >= 0 ? removal(this.comma, this.comma + 1, part.start(), part.end())
                        : List.of(deletion(part.start(), part.end())));
            } else {
                this.items.add(part.item());
            }
            this.end = part.end();
            separator(part);
        }

        private void separator(final FlowPart part) {
            final var separator = peek();
            if (separator == null || separator.kind() == Lexeme.Kind.CLOSE) {
                return;
            }
            if (separator.kind() != Lexeme.Kind.COMMA) {
                error(separator.start(), separator.lexeme().length(), Texts.format("error.flowEnd", this.closing),
                        Fix.insert(Texts.get("fix.insertComma"), part.end(), ","));
                return;
            }
            next();
            this.end = separator.end();
            this.comma = separator.start();
            if (this.mapping) {
                // the comma goes with the entry before it
                this.removals.set(this.removals.size() - 1,
                        removal(part.start(), part.end(), this.comma, spaceAfter(separator)));
            }
        }
    }

    // what stands between two commas of a flow collection: a node, or a key with its value; it reads nothing where
    // neither is
    private FlowPart flowPart() {
        final var head = peek();
        var pair = head.kind() == Lexeme.Kind.KEY;
        if (pair) {
            next();
        }
        final var key = flowNode();
        Node value = null;
        var end = key != null ? key.end() : head.end();
        if (is(Lexeme.Kind.VALUE)) {
            pair = true;
            end = next().end();
            value = flowNode();
            if (value != null) {
                end = value.end();
            }
        }
        return new FlowPart(key, value, pair, head.start(), end);
    }

    // the end of the space after a comma, or of the comma itself if a comment needs the space
    private int spaceAfter(final Lex comma) {
        var after = comma.end();
        while (after < this.text.length() && this.text.charAt(after) == ' ') {
            after++;
        }
        return this.text.startsWith("#", after) ? comma.end() : after;
    }

    // a node inside a flow collection; null where none is, before a `,`, a `:` or a closing bracket
    private Node flowNode() {
        final var properties = properties(false);
        final var start = peek();
        if (start == null) {
            return empty(properties);
        }
        return switch (start.kind()) {
            case OPEN -> flow(properties);
            case ALIAS -> alias(properties);
            case PLAIN, RESERVED -> plain(-1, properties, true);
            case SINGLE, DOUBLE -> quoted(properties);
            default -> empty(properties);
        };
    }

    // removes two ranges of the text and what is between them, but comments there stay
    private List<Fix.Replacement> removal(final int start, final int end, final int nextStart, final int nextEnd) {
        return this.text.substring(end, nextStart).isBlank() ? List.of(deletion(start, nextEnd))
                : List.of(deletion(start, end), deletion(nextStart, nextEnd));
    }

    private static Fix.Replacement deletion(final int start, final int end) {
        return new Fix.Replacement(start, end - start, "");
    }

    // reports the keys of a mapping that appear twice; a removal is what removes an entry from the text
    private void duplicates(final List<Node.Entry> entries, final List<List<Fix.Replacement>> removals) {
        final var seen = new LinkedHashMap<String, Integer>();
        for (var at = 0; at < entries.size(); at++) {
            final var key = entries.get(at).key();
            final var earlier = seen.putIfAbsent(identity(key), at);
            if (earlier == null) {
                continue;
            }
            // without its quotes, since the message has its own
            final var written = this.text.substring(key.start(), key.end())
                    .replaceFirst("(?s)^([\"'])(.*)\\1$", "$2");
            final var line = String.valueOf(line(entries.get(earlier).start()) + 1);
            final var fixes = new ArrayList<Fix>();
            if (removals.get(at) != null) {
                fixes.add(new Fix(Texts.get("fix.removeEntry"), removals.get(at)));
            }
            if (removals.get(earlier) != null) {
                fixes.add(new Fix(Texts.format("fix.removeFirst", line), removals.get(earlier)));
            }
            error(key.start(), Math.max(1, key.end() - key.start()),
                    Texts.format("error.duplicate", Preview.of(written, SHOWN), line), fixes.toArray(Fix[]::new));
        }
    }

    // what makes two keys the same: their value and what a plain one stands for
    private String identity(final Node key) {
        return switch (key) {
            case Node.Scalar scalar when scalar.style() == Node.Style.PLAIN -> Scalars.canonical(scalar.value());
            case Node.Scalar scalar when scalar.style() == Node.Style.EMPTY -> Scalars.canonical("");
            case Node.Scalar scalar -> "s:" + scalar.value();
            case Node.Alias alias -> "*" + alias.name();
            default -> "c:" + this.text.substring(key.start(), key.end()).replaceAll("\\s+", " ");
        };
    }

    // removes whole lines, with their line separator
    private List<Fix.Replacement> lines(final int first, final int last) {
        final var start = this.lineStarts[first];
        if (last + 1 < this.lineStarts.length) {
            return List.of(deletion(start, this.lineStarts[last + 1]));
        }
        return List.of(deletion(Math.max(0, start - 1), this.text.length()));
    }

    private void badIndentation(final Lex head, final int column, final int sibling) {
        final var lineStart = this.lineStarts[head.line()];
        final var fixes = new ArrayList<Fix>();
        if (this.text.substring(lineStart, head.start()).isBlank()) {
            fixes.add(Fix.replace(Texts.format("fix.align", String.valueOf(sibling + 1)), lineStart,
                    head.start() - lineStart, " ".repeat(column)));
        }
        error(head.start(), head.lexeme().length(), Texts.get("error.indentation"), fixes.toArray(Fix[]::new));
        // the lines below that belong to it are left out, without an error of their own
        skipLine();
        while (inDocument() && peek().first() && peek().column() > column) {
            skipLine();
        }
    }

    private void expectedKey(final Lex head) {
        if (head.kind() != Lexeme.Kind.PLAIN && !head.kind().quoted()) {
            unexpected(head);
            return;
        }
        final var fixes = new ArrayList<Fix>();
        final var colon = this.text.indexOf(':', head.start());
        if (head.kind() == Lexeme.Kind.PLAIN && colon >= 0 && colon < head.end() - 1) {
            fixes.add(Fix.insert(Texts.get("fix.space"), colon + 1, " "));
        } else if (alone(this.index)) {
            fixes.add(Fix.insert(Texts.get("fix.colon"), head.end(), ":"));
        }
        error(head.start(), head.lexeme().length(), Texts.get("error.key"), fixes.toArray(Fix[]::new));
    }

    private void unexpected(final Lex lex) {
        this.lost = true;
        if (lex.kind() == Lexeme.Kind.CLOSE) {
            final var bracket = String.valueOf(this.text.charAt(lex.start()));
            error(lex.start(), 1, Texts.format("error.close", bracket),
                    Fix.delete(Texts.format("fix.remove", bracket), lex.start(), 1));
            return;
        }
        error(lex.start(), lex.lexeme().length(),
                Texts.format("error.unexpected", Preview.of(this.text.substring(lex.start(), lex.end()), SHOWN)));
    }

    private int line(final int offset) {
        final var found = Arrays.binarySearch(this.lineStarts, offset);
        return found >= 0 ? found : -found - 2;
    }

    private Lex peek() {
        return this.index < this.lexes.size() ? this.lexes.get(this.index) : null;
    }

    private boolean is(final Lexeme.Kind kind) {
        return this.index < this.lexes.size() && this.lexes.get(this.index).kind() == kind;
    }

    private Lex next() {
        return this.lexes.get(this.index++);
    }

    // skips the rest of the line of the next piece
    private void skipLine() {
        this.lost = true;
        final var line = peek().line();
        while (peek() != null && peek().line() == line) {
            this.index++;
        }
    }

    private void error(final int offset, final int length, final String message, final Fix... fixes) {
        if (this.stopped) {
            // the rest of the text was not read, so what seems to be missing at its end may well be there
            return;
        }
        this.diagnostics.add(new Diagnostic(offset, length, Severity.ERROR, message).withFixes(fixes));
    }

    private void warning(final int offset, final int length, final String message) {
        this.diagnostics.add(new Diagnostic(offset, length, Severity.WARNING, message));
    }
}
