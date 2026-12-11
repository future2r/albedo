package name.ulbricht.albedo.core.highlight;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.ArrayList;
import java.util.List;

import name.ulbricht.albedo.core.testing.TestHighlighter;
import name.ulbricht.albedo.spi.Highlighter;
import name.ulbricht.albedo.spi.LineResult;
import name.ulbricht.albedo.spi.Token;
import name.ulbricht.albedo.spi.TokenType;

import org.junit.jupiter.api.Test;

final class IncrementalHighlighterTest {

    private final List<String> text = new ArrayList<>();

    @Test
    void linesAreHighlightedWhenTheyAreAskedFor() {
        lines(1000, "KEY 12 text");
        final var highlighter = highlighter();
        assertEquals(List.of(new Token(0, 3, TokenType.KEYWORD), new Token(4, 2, TokenType.NUMBER)),
                highlighter.tokens(0));
        assertEquals(1, highlighter.highlighted());
        highlighter.tokens(9);
        assertEquals(1 + 8 + 1, highlighter.highlighted(), "the lines between, then the line itself");
        highlighter.tokens(5);
        highlighter.tokens(9);
        assertEquals(10, highlighter.highlighted(), "the tokens of a line are kept");
        assertEquals(10, highlighter.known());
        assertEquals(510, highlighter.advance(500));
        assertEquals(1000, highlighter.advance(5000), "not beyond the last line");
    }

    @Test
    void aChangeHighlightsAtMostALimitedNumberOfLines() {
        lines(10_000, "KEY");
        final var highlighter = highlighter();
        highlighter.tokens(9999);
        final var before = highlighter.highlighted();

        this.text.set(0, "/* open");
        assertEquals(10_000, highlighter.edited(0, 0, 0), "every line below may look different");
        assertEquals(before + IncrementalHighlighter.EAGER_LIMIT, highlighter.highlighted());
        assertEquals(IncrementalHighlighter.EAGER_LIMIT + 1, highlighter.known(), "the lines below are unknown again");
        assertEquals(List.of(new Token(0, 3, TokenType.COMMENT)), highlighter.tokens(9999));
    }

    @Test
    void aChangeInsideALineHighlightsOnlyThatLine() {
        lines(100, "KEY 12 text");
        final var highlighter = highlighter();
        highlighter.tokens(99);
        final var before = highlighter.highlighted();

        this.text.set(50, "OTHER 3");
        assertEquals(51, highlighter.edited(50, 0, 0));
        assertEquals(before + 1, highlighter.highlighted(), "line 50 starts line 51 in the same state as before");
        assertEquals(List.of(new Token(0, 5, TokenType.KEYWORD), new Token(6, 1, TokenType.NUMBER)),
                highlighter.tokens(50));
    }

    @Test
    void anOpenedCommentChangesTheLinesUntilItIsClosed() {
        lines(10, "KEY");
        this.text.set(6, "end */ KEY");
        final var highlighter = highlighter();
        highlighter.tokens(9);

        this.text.set(2, "KEY /* open");
        assertEquals(7, highlighter.edited(2, 0, 0), "lines 2 to 6 look different, line 7 starts as before");
        assertEquals(List.of(new Token(0, 3, TokenType.COMMENT)), highlighter.tokens(4));
        assertEquals(List.of(new Token(0, 6, TokenType.COMMENT), new Token(7, 3, TokenType.KEYWORD)),
                highlighter.tokens(6));
        assertEquals(List.of(new Token(0, 3, TokenType.KEYWORD)), highlighter.tokens(7));
    }

    @Test
    void insertedAndRemovedLinesShiftTheKnownStates() {
        lines(10, "KEY");
        final var highlighter = highlighter();
        highlighter.tokens(9);

        // line 3 is split into three lines
        this.text.set(3, "KEY /* a");
        this.text.add(4, "b");
        this.text.add(5, "c */");
        assertEquals(6, highlighter.edited(3, 0, 2));
        assertEquals(List.of(new Token(0, 1, TokenType.COMMENT)), highlighter.tokens(4));
        assertEquals(List.of(new Token(0, 3, TokenType.KEYWORD)), highlighter.tokens(11));

        // and joined again
        this.text.remove(5);
        this.text.remove(4);
        this.text.set(3, "KEY");
        final var before = highlighter.highlighted();
        assertEquals(4, highlighter.edited(3, 2, 0));
        assertEquals(before + 1, highlighter.highlighted());
        assertEquals(List.of(new Token(0, 3, TokenType.KEYWORD)), highlighter.tokens(9));
    }

    @Test
    void aChangeBelowTheHighlightedLinesCostsNothing() {
        lines(100, "KEY");
        final var highlighter = highlighter();
        highlighter.tokens(10);
        final var before = highlighter.highlighted();
        this.text.set(50, "/*");
        assertEquals(51, highlighter.edited(50, 0, 0));
        assertEquals(before, highlighter.highlighted());
        assertEquals(List.of(new Token(0, 3, TokenType.COMMENT)), highlighter.tokens(51));
    }

    @Test
    void tokensAreCutToTheLineAndDoNotOverlap() {
        lines(1, "abcdef");
        final var sloppy = new Highlighter() {

            @Override
            public State initialState() {
                return TestHighlighter.State.CODE;
            }

            @Override
            public LineResult highlight(final String line, final State state) {
                return new LineResult(List.of(new Token(0, 3, TokenType.NAME), new Token(2, 2, TokenType.STRING),
                        new Token(5, 9, TokenType.NUMBER), new Token(20, 1, TokenType.ERROR)), state);
            }
        };
        final var highlighter = new IncrementalHighlighter(sloppy, lines());
        assertEquals(List.of(new Token(0, 3, TokenType.NAME), new Token(3, 1, TokenType.STRING),
                new Token(5, 1, TokenType.NUMBER)), highlighter.tokens(0));
    }

    @Test
    void aHighlighterThatFailsLeavesTheLinesWithoutColours() {
        lines(3, "KEY");
        final var failing = new Highlighter() {

            @Override
            public State initialState() {
                return TestHighlighter.State.CODE;
            }

            @Override
            public LineResult highlight(final String line, final State state) {
                throw new IllegalStateException("broken highlighter (expected by the test)");
            }
        };
        final var highlighter = new IncrementalHighlighter(failing, lines());
        assertEquals(List.of(), highlighter.tokens(2));
        assertEquals(3, highlighter.known(), "the lines are still known");
    }

    private void lines(final int count, final String line) {
        for (var i = 0; i < count; i++) {
            this.text.add(line);
        }
    }

    private IncrementalHighlighter highlighter() {
        return new IncrementalHighlighter(new TestHighlighter(), lines());
    }

    private IncrementalHighlighter.Lines lines() {
        return new IncrementalHighlighter.Lines() {

            @Override
            public int count() {
                return IncrementalHighlighterTest.this.text.size();
            }

            @Override
            public String line(final int index) {
                return IncrementalHighlighterTest.this.text.get(index);
            }
        };
    }
}
