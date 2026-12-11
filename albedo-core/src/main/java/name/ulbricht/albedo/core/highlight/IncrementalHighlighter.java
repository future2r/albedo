package name.ulbricht.albedo.core.highlight;

import java.util.ArrayList;
import java.util.List;

import name.ulbricht.albedo.core.language.PluginCalls;
import name.ulbricht.albedo.spi.Highlighter;
import name.ulbricht.albedo.spi.LineResult;
import name.ulbricht.albedo.spi.Token;

/// Highlights a text line by line with the [Highlighter] of a language, and after a change only as far as needed.
///
/// It keeps the state at the start of every line it has seen, from the first line on, and the tokens of the lines
/// it has highlighted; lines further down are highlighted when they are asked for, so a large file costs nothing
/// until it is shown. After a change the lines from the change on are highlighted again until a line starts in the
/// same state as before: from there on nothing changed. A comment that is opened at the top changes every line
/// below, a typed letter only its own.
///
/// The work of one call stays small where the caller asks for it: [#edited(int, int, int)] highlights at most
/// [#EAGER_LIMIT] lines, and a caller that must not wait checks [#known()] and catches up with
/// [#advance(int)] in pieces.
public final class IncrementalHighlighter {

    /// How many lines [#edited(int, int, int)] highlights at most; the lines below are known again on demand.
    public static final int EAGER_LIMIT = 2000;

    /// The lines of a text, as the editor holds them.
    public interface Lines {

        /// Returns the number of lines.
        ///
        /// @return the number of lines, at least 1
        int count();

        /// Returns one line.
        ///
        /// @param index the index of the line
        /// @return the line, without its line separator
        String line(int index);
    }

    private final Highlighter highlighter;
    private final Lines lines;
    // the state at the start of line i, known for every i < starts.size()
    private final List<Highlighter.State> starts = new ArrayList<>();
    // the tokens of line i and the state after it, or null while line i was not highlighted since its last change;
    // as long as starts
    private final List<Line> highlightedLines = new ArrayList<>();
    private long highlighted;

    /// Creates the highlighting of a text.
    ///
    /// @param highlighter the highlighter of the language
    /// @param lines the lines of the text
    public IncrementalHighlighter(final Highlighter highlighter, final Lines lines) {
        this.highlighter = highlighter;
        this.lines = lines;
        this.starts.add(PluginCalls.call(highlighter, "initialState", highlighter::initialState, new Failed()));
        this.highlightedLines.add(null);
    }

    /// The state of a highlighter that could not give its initial state; it highlights nothing then.
    private record Failed() implements Highlighter.State {
    }

    /// Returns how many lines have a known start state; [#tokens(int)] of a line below highlights all lines
    /// between first.
    ///
    /// @return the number of lines from the top whose start state is known
    public int known() {
        return this.starts.size();
    }

    /// Highlights some more lines below the known ones.
    ///
    /// @param count how many lines at most
    /// @return the number of lines whose start state is known now
    public int advance(final int count) {
        ensure(Math.min(this.starts.size() - 1 + count, this.lines.count() - 1));
        return this.starts.size();
    }

    /// Returns the tokens of a line; the lines before it are highlighted first if they are not yet.
    ///
    /// @param index the index of the line
    /// @return the tokens, ordered, without overlaps and inside the line
    public List<Token> tokens(final int index) {
        ensure(index);
        return line(index).tokens();
    }

    /// Takes a change of the text into account: some lines were replaced by others. The text passed at creation
    /// must already hold the change.
    ///
    /// @param first the index of the first changed line
    /// @param removed how many lines after the first one were removed
    /// @param added how many lines after the first one were added
    /// @return the index after the last line whose highlighting may have changed; lines from `first` up to it
    ///     are to be shown again
    public int edited(final int first, final int removed, final int added) {
        final var known = this.starts.size();
        if (first >= known) {
            // no line from here on was highlighted yet
            return first + 1;
        }
        // the old lines after the change, if they were known; their states may still be right
        final var from = Math.min(first + removed + 1, known);
        final var tailStarts = new ArrayList<>(this.starts.subList(from, known));
        final var tailLines = new ArrayList<>(this.highlightedLines.subList(from, known));
        final var tailStart = first + added + 1;
        this.starts.subList(first + 1, known).clear();
        this.highlightedLines.subList(first + 1, known).clear();
        this.highlightedLines.set(first, null);
        if (tailStarts.isEmpty()) {
            return first + 1;
        }
        for (var index = first + 1; index < this.lines.count(); index++) {
            if (index - first > EAGER_LIMIT) {
                // the lines from here on are highlighted again when they are asked for
                return this.lines.count();
            }
            final var next = line(index - 1).next();
            final var old = index - tailStart;
            if (old >= tailStarts.size()) {
                // the lines from here on were never highlighted
                return index;
            }
            if (old >= 0 && next.equals(tailStarts.get(old))) {
                this.starts.addAll(tailStarts.subList(old, tailStarts.size()));
                this.highlightedLines.addAll(tailLines.subList(old, tailLines.size()));
                return index;
            }
            this.starts.add(next);
            this.highlightedLines.add(null);
        }
        return this.lines.count();
    }

    /// Returns how many lines were highlighted so far, for tests that check that a change highlights little.
    ///
    /// @return the number of calls of the highlighter
    long highlighted() {
        return this.highlighted;
    }

    private void ensure(final int index) {
        while (this.starts.size() <= index) {
            this.starts.add(line(this.starts.size() - 1).next());
            this.highlightedLines.add(null);
        }
    }

    /// Returns a line whose start state is known, highlighting it if it was not since its last change.
    private Line line(final int index) {
        final var known = this.highlightedLines.get(index);
        if (known != null) {
            return known;
        }
        this.highlighted++;
        final var text = this.lines.line(index);
        final var state = this.starts.get(index);
        // a highlighter that fails leaves the line without colours and its state unchanged
        final var result = PluginCalls.call(this.highlighter, "highlight",
                () -> this.highlighter.highlight(text, state), new LineResult(List.of(), state));
        final var tokens = new ArrayList<Token>();
        var end = 0;
        for (final var token : result.tokens()) {
            // a token that overlaps the one before or reaches past the line is cut
            final var start = Math.max(token.start(), end);
            final var stop = Math.min(token.end(), text.length());
            if (start < stop) {
                tokens.add(new Token(start, stop - start, token.type()));
                end = stop;
            }
        }
        final var line = new Line(List.copyOf(tokens), result.next());
        this.highlightedLines.set(index, line);
        return line;
    }

    /// A highlighted line.
    ///
    /// @param tokens the tokens, cut to the line
    /// @param next the state at the start of the next line
    private record Line(List<Token> tokens, Highlighter.State next) {
    }
}
