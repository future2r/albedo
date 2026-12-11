package name.ulbricht.albedo.spi;

/// Splits the text of a language into tokens, one line at a time.
///
/// A line is highlighted from the state at its start, which the line before passed on, for example "inside a
/// comment". The IDE keeps the state of every line start: after a change it highlights the lines from the change
/// on, and stops as soon as a line starts in the same state as before. So a highlighter must not keep anything
/// between calls, and its states must be values that are compared with `equals`.
public interface Highlighter {

    /// Returns the state at the start of the text.
    ///
    /// @return the state of the first line
    State initialState();

    /// Highlights one line.
    ///
    /// @param line the line, without its line separator
    /// @param state the state at the start of the line
    /// @return the tokens of the line and the state at the start of the next line
    LineResult highlight(String line, State state);

    /// Where a line starts, for example inside a comment; a value object that is compared with `equals`.
    interface State {
    }
}
