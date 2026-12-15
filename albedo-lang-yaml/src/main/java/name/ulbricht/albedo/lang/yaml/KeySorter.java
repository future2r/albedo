package name.ulbricht.albedo.lang.yaml;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import name.ulbricht.albedo.spi.FormatException;

/// Sorts the keys of block mappings by their names, either of every mapping of a text or only of the innermost one at
/// a position. What a program reads does not change, only the order of the keys.
///
/// An entry moves as whole lines: its key, its value and the comments right above it. A blank line ends a group of
/// entries, and each group is sorted on its own; the comments above the first entry of a mapping stay where they are.
/// Names are sorted without regard to case; names that differ only in case are ordered by their characters, upper case
/// first, and entries with the same name keep their order; an entry with an alias stays below the entry that defines
/// its anchor and above one that defines the name of the anchor again. Flow mappings in braces and mappings that start
/// on the line of a `-`, such as `- name: x`, keep their order, but the mappings inside them are sorted. A text with an
/// error is not sorted, and neither is one that would have an error after sorting.
final class KeySorter {

    private static final Comparator<String> NAMES =
            String.CASE_INSENSITIVE_ORDER.thenComparing(Comparator.naturalOrder());

    private final Parser.Result result;
    private final String[] lines;
    private final boolean nested;

    private KeySorter(final Parser.Result result, final boolean nested) {
        this.result = result;
        this.lines = result.text().split("\n", -1);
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
        return checked(new KeySorter(result, true).splice(mappings));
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
        return checked(new KeySorter(result, false).splice(List.of(innermost)));
    }

    private static Parser.Result parse(final String text) throws FormatException {
        final var result = Parser.parse(text);
        final var error = result.error();
        if (error.isPresent()) {
            throw new FormatException(error.get().message(), error.get().offset());
        }
        return result;
    }

    // the sorted text, if it reads without an error as the text before did
    private static String checked(final String sorted) throws FormatException {
        if (Parser.parse(sorted).error().isPresent()) {
            throw new FormatException(Texts.get("error.sort"), -1);
        }
        return sorted;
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
            output.addAll(List.of(this.lines).subList(line, first));
            output.addAll(render(mapping));
            line = lastLine(mapping) + 1;
        }
        output.addAll(List.of(this.lines).subList(line, this.lines.length));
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
            final var end = this.result.line(Math.max(entry.start(), entry.end() - 1));
            var start = key;
            if (previousEnd >= 0) {
                while (start - 1 > previousEnd && comment(start - 1)) {
                    start--;
                }
                if (start > previousEnd + 1) {
                    // a blank line ends the group; the lines between stay
                    flush(group, output);
                    output.addAll(List.of(this.lines).subList(previousEnd + 1, start));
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
        final var waiting = new ArrayList<>(group);
        if (waiting.stream().allMatch(unit -> unit.anchors().isEmpty())) {
            // without an anchor no entry depends on another one
            waiting.stream().sorted(Comparator.comparing(Unit::key, NAMES))
                    .forEach(unit -> output.addAll(unit.lines()));
            waiting.clear();
        }
        while (!waiting.isEmpty()) {
            var next = 0;
            for (var index = 1; index < waiting.size(); index++) {
                final var unit = waiting.get(index);
                if (NAMES.compare(unit.key(), waiting.get(next).key()) < 0
                        && waiting.subList(0, index).stream().noneMatch(unit::dependsOn)) {
                    next = index;
                }
            }
            output.addAll(waiting.remove(next).lines());
        }
        group.clear();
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
            output.addAll(List.of(this.lines).subList(line, first));
            output.addAll(render(mapping));
            line = lastLine(mapping) + 1;
        }
        output.addAll(List.of(this.lines).subList(line, end + 1));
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
        final var last = mapping.entries().getLast();
        return this.result.line(Math.max(last.start(), last.end() - 1));
    }

    /// An entry that moves: the comments right above it, its key and its value.
    ///
    /// @param key the name of its key
    /// @param lines the lines as written
    /// @param anchors the anchors it defines
    /// @param aliases the aliases it uses
    private record Unit(String key, List<String> lines, Set<String> anchors, Set<String> aliases) {

        /// Tells whether this entry has to stay below one that is above it in the text.
        ///
        /// @param above the entry above
        /// @return `true` if one of them defines an anchor that the other defines or uses
        boolean dependsOn(final Unit above) {
            return !Collections.disjoint(this.anchors, above.anchors)
                    || !Collections.disjoint(this.aliases, above.anchors)
                    || !Collections.disjoint(this.anchors, above.aliases);
        }
    }
}
