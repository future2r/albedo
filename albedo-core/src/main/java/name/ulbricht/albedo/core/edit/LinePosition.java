package name.ulbricht.albedo.core.edit;

import java.util.Optional;
import java.util.regex.Pattern;

/// A line and a column as the user types them to go there: `12`, `12:5` or `12, 5`, counted from 1.
///
/// @param line the line, from 1
/// @param column the column, from 1
public record LinePosition(int line, int column) {

    private static final Pattern POSITION = Pattern.compile("\\s*(\\d{1,9})\\s*(?:[:,]\\s*(\\d{1,9})\\s*)?");
    // a name followed by ":line" and maybe ":column" or ", column"; a separator after them stands before a column that
    // is still to come, or before the message in the output of a compiler
    private static final Pattern SUFFIX = Pattern.compile(
            "(.*?):\\s*(?:(\\d{1,9}\\s*(?:[:,]\\s*\\d{1,9}\\s*)?)(?:[:,]\\s*)?)?");

    /// Checks the line and the column.
    ///
    /// @throws IllegalArgumentException if one of them is less than 1
    public LinePosition {
        if (line < 1 || column < 1) {
            throw new IllegalArgumentException("Line and column start at 1: " + line + ":" + column);
        }
    }

    /// Reads a line and maybe a column.
    ///
    /// @param text what the user typed
    /// @return the position; empty if the text is none or the line or column is 0
    public static Optional<LinePosition> parse(final String text) {
        final var matcher = POSITION.matcher(text);
        if (!matcher.matches()) {
            return Optional.empty();
        }
        final var line = Integer.parseInt(matcher.group(1));
        final var column = matcher.group(2) == null ? 1 : Integer.parseInt(matcher.group(2));
        return line >= 1 && column >= 1 ? Optional.of(new LinePosition(line, column)) : Optional.empty();
    }

    /// Reads a line and maybe a column of a text with a number of lines.
    ///
    /// @param text what the user typed
    /// @param lines how many lines the text has
    /// @return the position; empty if the text is none or the line is not in the text
    public static Optional<LinePosition> parse(final String text, final int lines) {
        return parse(text).filter(position -> position.line() <= lines);
    }

    /// Splits what the user typed into a name and a position after it, such as `Main.java:12:5`. The position starts
    /// at the first colon behind which there is nothing but a position, or nothing at all.
    ///
    /// @param text what the user typed
    /// @return the name and the position; without a colon at the end, the whole text is the name
    public static Suffixed split(final String text) {
        final var matcher = SUFFIX.matcher(text);
        if (!matcher.matches()) {
            return new Suffixed(text, Optional.empty(), false);
        }
        final var position = Optional.ofNullable(matcher.group(2)).flatMap(LinePosition::parse);
        return new Suffixed(matcher.group(1), position, true);
    }

    /// What the user typed, split into a name and a position.
    ///
    /// @param name the name before the position, or the whole text
    /// @param position the position; empty if none was typed yet or it is not valid
    /// @param suffixed `true` if the text ends with a colon and maybe a position, so a position is meant
    public record Suffixed(String name, Optional<LinePosition> position, boolean suffixed) {
    }
}
