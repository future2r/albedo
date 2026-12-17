package name.ulbricht.albedo.core.outline;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import name.ulbricht.albedo.spi.Outline;
import name.ulbricht.albedo.spi.Outliner;
import name.ulbricht.albedo.spi.Symbol;

/// The structure of a document, ready to be shown: every part with its path and its line and column, and a way to
/// find the parts at a position. It is made in the background, where the [Outliner] of the language runs, and does
/// not change; it knows no file format.
///
/// At most [#MAX] parts are taken, in the order of the text, and none deeper than [#MAX_DEPTH]; an outline with more
/// counts as not complete.
public final class OutlineIndex {

    /// How many parts an index holds at most.
    public static final int MAX = Outline.MAX_SYMBOLS;

    /// How many levels of parts an index holds at most, so that whoever walks through them one inside the other does
    /// not run out of stack.
    public static final int MAX_DEPTH = 500;

    /// An index without any part, for a document whose language has no outliner.
    public static final OutlineIndex EMPTY =
            new OutlineIndex(List.of(), List.of(), true, false, false, new int[] {0});

    /// An index without any part yet, for a document whose language has an outliner that is still at work.
    public static final OutlineIndex PENDING =
            new OutlineIndex(List.of(), List.of(), true, true, true, new int[] {0});

    private final List<Node> roots;
    private final List<Node> nodes;
    private final boolean complete;
    private final boolean available;
    private final boolean pending;
    // the index of the first character of each line in the text
    private final int[] lineStarts;

    private OutlineIndex(final List<Node> roots, final List<Node> nodes, final boolean complete,
            final boolean available, final boolean pending, final int[] lineStarts) {
        this.roots = roots;
        this.nodes = nodes;
        this.complete = complete;
        this.available = available;
        this.pending = pending;
        this.lineStarts = lineStarts;
    }

    /// A part of the structure with what the user interface needs to show it.
    ///
    /// @param symbol the part
    /// @param path its path, as the outliner writes it
    /// @param line the index of the line where the caret goes to show it
    /// @param column the column there
    /// @param depth how deep it lies; 0 for the parts at the top
    /// @param children the parts inside it that the index holds
    public record Node(Symbol symbol, String path, int line, int column, int depth, List<Node> children) {

        /// Copies the children.
        ///
        /// @param symbol the part
        /// @param path its path
        /// @param line the index of the line
        /// @param column the column
        /// @param depth how deep it lies
        /// @param children the parts inside it
        public Node {
            children = List.copyOf(children);
        }
    }

    /// Makes the index of the structure of a text. It calls the outliner for the paths, so it should run where the
    /// outliner ran.
    ///
    /// @param outline the structure the outliner found
    /// @param outliner the outliner, for the paths of the parts
    /// @param lines the lines of the text the structure was found in
    /// @return the index
    public static OutlineIndex of(final Outline outline, final Outliner outliner, final List<String> lines) {
        final var starts = new int[Math.max(1, lines.size())];
        var start = 0;
        for (var i = 0; i < lines.size(); i++) {
            starts[i] = start;
            start += lines.get(i).length() + 1;
        }
        final var builder = new Builder(outliner, starts);
        final var roots = builder.nodes(outline.roots(), new ArrayList<>());
        return new OutlineIndex(roots, Collections.unmodifiableList(builder.all), outline.complete() && !builder.full,
                true, false, starts);
    }

    /// Returns the parts at the top.
    ///
    /// @return the parts, ordered by their start
    public List<Node> roots() {
        return this.roots;
    }

    /// Returns every part, the parts inside one following it.
    ///
    /// @return the parts in the order of the text
    public List<Node> nodes() {
        return this.nodes;
    }

    /// Tells whether no part of the structure is missing.
    ///
    /// @return `false` if the text has an error or has more or deeper parts than the index holds
    public boolean complete() {
        return this.complete;
    }

    /// Tells whether the language of the document finds a structure at all.
    ///
    /// @return `false` for [#EMPTY], `true` for an index made by an outliner, even one without parts
    public boolean available() {
        return this.available;
    }

    /// Tells whether the structure is still being found for the first time.
    ///
    /// @return `true` for [#PENDING] only
    public boolean pending() {
        return this.pending;
    }

    /// Returns the parts at a position: the part at the top that holds it, the part inside that holds it, and so on.
    /// A position at the end of a part still belongs to it, unless the next part starts there.
    ///
    /// @param line the index of the line
    /// @param column the column
    /// @return the parts from the top down to the innermost one; empty if no part holds the position
    public List<Node> chainAt(final int line, final int column) {
        final var offset = offset(line, column);
        final var chain = new ArrayList<Node>();
        var level = this.roots;
        while (true) {
            final var node = holding(level, offset);
            if (node == null) {
                return List.copyOf(chain);
            }
            chain.add(node);
            level = node.children();
        }
    }

    // the last part of a level that starts at or before the offset, if it holds the offset
    private static Node holding(final List<Node> level, final int offset) {
        var low = 0;
        var high = level.size() - 1;
        Node found = null;
        while (low <= high) {
            final var middle = (low + high) >>> 1;
            final var node = level.get(middle);
            if (node.symbol().start() <= offset) {
                found = node;
                low = middle + 1;
            } else {
                high = middle - 1;
            }
        }
        return found != null && offset <= found.symbol().end() ? found : null;
    }

    private int offset(final int line, final int column) {
        final var index = Math.clamp(line, 0, this.lineStarts.length - 1);
        return this.lineStarts[index] + Math.max(0, column);
    }

    /// Walks the structure once, depth first, and stops taking parts at [#MAX] and [#MAX_DEPTH].
    private static final class Builder {

        private final Outliner outliner;
        private final int[] starts;
        private final List<Node> all = new ArrayList<>();
        private boolean full;

        Builder(final Outliner outliner, final int[] starts) {
            this.outliner = outliner;
            this.starts = starts;
        }

        List<Node> nodes(final List<Symbol> symbols, final List<Symbol> chain) {
            final var result = new ArrayList<Node>();
            for (final var symbol : symbols) {
                if (this.all.size() >= MAX || chain.size() >= MAX_DEPTH) {
                    this.full = true;
                    break;
                }
                chain.add(symbol);
                final var line = line(symbol.offset());
                final var index = this.all.size();
                // the place in the list is taken before the children, so the list keeps the order of the text
                this.all.add(null);
                final var children = nodes(symbol.children(), chain);
                final var node = new Node(symbol, this.outliner.path(List.copyOf(chain)), line,
                        symbol.offset() - this.starts[line], chain.size() - 1, children);
                this.all.set(index, node);
                result.add(node);
                chain.removeLast();
            }
            return result;
        }

        private int line(final int offset) {
            var low = 0;
            var high = this.starts.length - 1;
            while (low < high) {
                final var middle = (low + high + 1) >>> 1;
                if (this.starts[middle] <= offset) {
                    low = middle;
                } else {
                    high = middle - 1;
                }
            }
            return low;
        }
    }
}
