package name.ulbricht.albedo.lang.log;

import name.ulbricht.albedo.spi.Highlighter;
import name.ulbricht.albedo.spi.LineResult;

/// Colours a log: in a header line the time stamp as a number, the level by how serious it is (errors as errors,
/// warnings as warnings, information as a keyword, details for debugging as a comment), threads in brackets as
/// attributes, loggers as names and quoted texts of the message as strings; in a stack trace the frames as comments
/// and the classes of the exceptions as errors. Every line is read on its own, so all lines start in the same state.
final class LogHighlighter implements Highlighter {

    @Override
    public State initialState() {
        return Start.LINE;
    }

    @Override
    public LineResult highlight(final String line, final State state) {
        return new LineResult(LogLines.tokens(line), Start.LINE);
    }

    /// The only state: a line does not depend on the lines above it.
    private enum Start implements State {

        /// The start of any line.
        LINE
    }
}
