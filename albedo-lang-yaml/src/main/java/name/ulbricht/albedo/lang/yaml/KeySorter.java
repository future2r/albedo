package name.ulbricht.albedo.lang.yaml;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.PriorityQueue;
import java.util.Set;

import name.ulbricht.albedo.spi.FormatException;

/// Sorts the keys of block mappings by their names, either of every mapping of a text or only of the innermost one at
/// a position. What a program reads does not change, only the order of the keys.
///
/// An entry moves as whole lines: its key, its value, the comments right above it, and those below it that are indented
/// deeper than its key. A blank line ends a group of entries, and each group is sorted on its own; the comments above
/// the first entry of a mapping stay where they are.
/// Names are sorted without regard to case; names that differ only in case are ordered by their characters, upper case
/// first, and entries with the same name keep their order; an entry with an alias stays below the entry that defines
/// its anchor and above one that defines the name of the anchor again. Flow mappings in braces and mappings that start
/// on the line of a `-`, such as `- name: x`, keep their order, but the mappings inside them are sorted. Blank lines
/// after a block scalar that keeps them (`|+`) are part of its value: they end no group and move with their entry. A
/// text with an error is not sorted, and neither is one that would have an error or another value after sorting.
final class KeySorter {

    private static final Comparator<String> NAMES =
            String.CASE_INSENSITIVE_ORDER.thenComparing(Comparator.naturalOrder());

    private final Parser.Result result;
    private final List<String> lines;
    private final boolean nested;

    private KeySorter(final Parser.Result result, final boolean nested) {
        this.result = result;
        this.lines = List.of(result.text().split("\n", -1));
        this.nested = nested;
    }

    /// Sorts the keys of every block mapping of a text.
    ///
    /// @param text the text; lines are separated by `\n`
    /// @return the sorted text
    /// @throws FormatException if the text has an error
    static String sortAll(final String text) throws FormatException {
        final var result = parse(text);
        final var mappings = new ArrayList<Node.Mapping>();
        for (final var document : result.documents()) {
            collect(document.root(), mappings);
        }
        return new KeySorter(result, true).sorted(mappings);
    }

    /// Sorts the keys of the innermost mapping that holds a position, but not of the mappings in it. One that keeps
    /// its order is refused: sorting a mapping around it instead would change what the user did not mean.
    ///
    /// @param text the text; lines are separated by `\n`
    /// @param caret the index of the position
    /// @return the sorted text
    /// @throws FormatException if the text has an error or no mapping that can be sorted holds the position
    static String sortAt(final String text, final int caret) throws FormatException {
        final var result = parse(text);
        Node.Mapping innermost = null;
        for (final var document : result.documents()) {
            var node = document.root();
            while (node != null) {
                if (node instanceof final Node.Mapping mapping && mapping.start() <= caret
                        && caret <= mapping.end()) {
                    innermost = mapping;
                }
                node = child(node, caret);
            }
        }
        if (innermost == null) {
            throw new FormatException(Texts.get("error.noMapping"), -1);
        }
        if (!sortable(innermost)) {
            throw new FormatException(Texts.get("error.keepsOrder"), -1);
        }
        return new KeySorter(result, false).sorted(List.of(innermost));
    }

    private static Parser.Result parse(final String text) throws FormatException {
        final var result = Parser.parse(text);
        final var error = result.error();
        if (error.isPresent()) {
            throw new FormatException(error.get().message(), error.get().offset());
        }
        return result;
    }

    // the text with the keys of the mappings sorted, if it reads without an error and with the same values as the text
    // before; a block scalar could get lines that follow its new place, or the line break at the end of the text
    private String sorted(final List<Node.Mapping> mappings) throws FormatException {
        final var sorted = splice(mappings);
        final var after = Parser.parse(sorted);
        if (after.error().isPresent()
                || !YamlFormatter.fingerprint(after, false).equals(YamlFormatter.fingerprint(this.result, false))) {
            throw new FormatException(Texts.get("error.sort"), -1);
        }
        return sorted;
    }

    // the number of lines, without the empty piece after the last line separator
    private static int lineCount(final Parser.Result result) {
        final var count = result.lines().size();
        return result.text().isEmpty() || result.text().endsWith("\n") ? count - 1 : count;
    }

    // the value of the entry or item that holds a position
    private static Node child(final Node node, final int caret) {
        return switch (node) {
            case Node.Mapping mapping -> mapping.entries().stream()
                    .filter(entry -> entry.start() <= caret && caret <= entry.end())
                    .reduce((first, second) -> second).map(Node.Entry::value).orElse(null);
            case Node.Sequence sequence -> sequence.items().stream()
                    .filter(item -> item.start() <= caret && caret <= item.end())
                    .reduce((first, second) -> second).map(Node.Item::value).orElse(null);
            default -> null;
        };
    }

    // whether the entries of a mapping can move as whole lines
    private static boolean sortable(final Node.Mapping mapping) {
        return !mapping.flow() && !mapping.entries().isEmpty()
                && mapping.entries().stream().allMatch(Node.Entry::first);
    }

    // the outermost mappings that can be sorted, in a node and the nodes in it
    private static void collect(final Node node, final List<Node.Mapping> mappings) {
        switch (node) {
            case Node.Mapping mapping when sortable(mapping) -> mappings.add(mapping);
            case Node.Mapping mapping when !mapping.flow() ->
                mapping.entries().forEach(entry -> collect(entry.value(), mappings));
            case Node.Sequence sequence when !sequence.flow() ->
                sequence.items().forEach(item -> collect(item.value(), mappings));
            case null, default -> {
                // scalars, aliases and flow collections hold no block mapping
            }
        }
    }

    // the text with the lines of the mappings sorted
    private String splice(final List<Node.Mapping> mappings) {
        final var output = new ArrayList<String>();
        var line = 0;
        for (final var mapping : mappings) {
            final var first = firstLine(mapping);
            output.addAll(this.lines.subList(line, first));
            output.addAll(render(mapping));
            line = lastLine(mapping) + 1;
        }
        output.addAll(this.lines.subList(line, this.lines.size()));
        return String.join("\n", output);
    }

    // the lines of a mapping, from the key of its first entry to the end of its last one, sorted
    private List<String> render(final Node.Mapping mapping) {
        final var entries = mapping.entries();
        final var output = new ArrayList<String>();
        final var group = new ArrayList<Unit>();
        var previousEnd = -1;
        for (final var entry : entries) {
            final var key = this.result.line(entry.start());
            final var end = lastLine(entry);
            var start = key;
            if (previousEnd >= 0) {
                while (start - 1 > previousEnd && comment(start - 1)) {
                    start--;
                }
                if (start > previousEnd + 1) {
                    // a blank line ends the group; the lines between stay
                    flush(group, output);
                    output.addAll(this.lines.subList(previousEnd + 1, start));
                }
            }
            final var anchors = new HashSet<String>();
            final var aliases = new HashSet<String>();
            references(entry.key(), anchors, aliases);
            references(entry.value(), anchors, aliases);
            group.add(new Unit(YamlPath.name(this.result.text(), entry.key()), lines(start, end, entry.value()),
                    anchors, aliases));
            previousEnd = end;
        }
        flush(group, output);
        return output;
    }

    // writes a group by the names of its keys, but entries of which one defines an anchor that the other defines or
    // uses too in the order of the text, so every alias keeps its meaning
    private static void flush(final List<Unit> group, final List<String> output) {
        final var below = below(group);
        // how many entries still have to be written before each one
        final var above = new int[group.size()];
        below.forEach(indexes -> indexes.forEach(index -> above[index]++));
        final var ready = new PriorityQueue<Integer>(Comparator
                .comparing((Integer index) -> group.get(index).key(), NAMES).thenComparing(Comparator.naturalOrder()));
        for (var index = 0; index < above.length; index++) {
            if (above[index] == 0) {
                ready.add(index);
            }
        }
        while (!ready.isEmpty()) {
            final var next = ready.remove();
            output.addAll(group.get(next).lines());
            for (final var index : below.get(next)) {
                if (--above[index] == 0) {
                    ready.add(index);
                }
            }
        }
        group.clear();
    }

    // for each entry of a group the indexes of those that have to stay below it. Only neighbours are linked, so there
    // are no more links than anchors and aliases: an alias stays below the entry that defined its anchor last, and an
    // entry that defines the anchor again below that one and the aliases since.
    private static List<List<Integer>> below(final List<Unit> group) {
        final var below = new ArrayList<List<Integer>>();
        final var definer = new HashMap<String, Integer>();
        final var users = new HashMap<String, List<Integer>>();
        for (var index = 0; index < group.size(); index++) {
            final var unit = group.get(index);
            below.add(new ArrayList<>());
            for (final var alias : unit.aliases()) {
                if (definer.containsKey(alias)) {
                    below.get(definer.get(alias)).add(index);
                }
            }
            for (final var anchor : unit.anchors()) {
                if (definer.containsKey(anchor)) {
                    below.get(definer.get(anchor)).add(index);
                }
                for (final var user : users.getOrDefault(anchor, List.of())) {
                    below.get(user).add(index);
                }
                users.remove(anchor);
                definer.put(anchor, index);
            }
            for (final var alias : unit.aliases()) {
                if (!unit.anchors().contains(alias)) {
                    users.computeIfAbsent(alias, _ -> new ArrayList<>()).add(index);
                }
            }
        }
        return below;
    }

    // the anchors a node and the nodes in it define, and the aliases they use
    private static void references(final Node node, final Set<String> anchors, final Set<String> aliases) {
        switch (node) {
            case Node.Mapping mapping -> {
                anchors.add(mapping.anchor());
                mapping.entries().forEach(entry -> {
                    references(entry.key(), anchors, aliases);
                    references(entry.value(), anchors, aliases);
                });
            }
            case Node.Sequence sequence -> {
                anchors.add(sequence.anchor());
                sequence.items().forEach(item -> references(item.value(), anchors, aliases));
            }
            case Node.Scalar scalar -> anchors.add(scalar.anchor());
            case Node.Alias alias -> aliases.add(alias.name());
            case null, default -> {
                // nothing to find
            }
        }
        anchors.remove("");
    }

    // the lines of an entry, with the mappings in its value sorted
    private List<String> lines(final int start, final int end, final Node value) {
        final var inner = new ArrayList<Node.Mapping>();
        if (this.nested) {
            collect(value, inner);
        }
        final var output = new ArrayList<String>();
        var line = start;
        for (final var mapping : inner) {
            final var first = firstLine(mapping);
            output.addAll(this.lines.subList(line, first));
            output.addAll(render(mapping));
            line = lastLine(mapping) + 1;
        }
        output.addAll(this.lines.subList(line, end + 1));
        return output;
    }

    private boolean comment(final int line) {
        final var lexemes = this.result.lines().get(line);
        return lexemes.size() == 1 && lexemes.getFirst().kind() == Lexeme.Kind.COMMENT;
    }

    private int firstLine(final Node.Mapping mapping) {
        return this.result.line(mapping.entries().getFirst().start());
    }

    private int lastLine(final Node.Mapping mapping) {
        return lastLine(mapping.entries().getLast());
    }

    // the last line of an entry, with the blank lines that belong to a block scalar at its end and the comments below
    // that are indented deeper than its key
    private int lastLine(final Node.Entry entry) {
        var line = this.result.line(Math.max(entry.start(), entry.end() - 1));
        if (keepsBlankLines(entry)) {
            final var count = lineCount(this.result);
            while (line + 1 < count && this.lines.get(line + 1).isBlank()) {
                line++;
            }
        }
        final var column = column(entry.start());
        for (var next = line + 1; next < this.lines.size(); next++) {
            final var lexemes = this.result.lines().get(next);
            if (lexemes.isEmpty()) {
                continue;
            }
            if (!comment(next) || column(lexemes.getFirst().start()) <= column) {
                break;
            }
            line = next;
        }
        return line;
    }

    private int column(final int offset) {
        return offset - this.result.lineStarts()[this.result.line(offset)];
    }

    // whether an entry ends with a block scalar whose header has a `+`
    private boolean keepsBlankLines(final Node.Entry entry) {
        var last = entry.value() != null ? entry.value() : entry.key();
        while (true) {
            switch (last) {
                case Node.Mapping mapping when !mapping.flow() -> {
                    final var inner = mapping.entries().getLast();
                    last = inner.value() != null ? inner.value() : inner.key();
                }
                case Node.Sequence sequence when !sequence.flow() -> last = sequence.items().getLast().value();
                case Node.Scalar scalar when scalar.style() == Node.Style.LITERAL
                        || scalar.style() == Node.Style.FOLDED -> {
                    final var header = this.result.header(scalar);
                    return this.result.text().substring(header.start(), header.end()).indexOf('+') >= 0;
                }
                case null, default -> {
                    return false;
                }
            }
        }
    }

    /// An entry that moves: the comments right above it, its key, its value and the comments that belong to it below.
    ///
    /// @param key the name of its key
    /// @param lines the lines as written
    /// @param anchors the anchors it defines
    /// @param aliases the aliases it uses
    private record Unit(String key, List<String> lines, Set<String> anchors, Set<String> aliases) {
    }
}
