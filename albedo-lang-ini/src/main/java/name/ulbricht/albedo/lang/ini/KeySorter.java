package name.ulbricht.albedo.lang.ini;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/// Sorts the keys of an INI text by their names, without regard to case. A block, that is entries and comments
/// without a blank line, a section or a line that is not valid between them, is sorted on its own, so sections never
/// mix and blank lines stay where they are, except those within a value. An entry moves with the lines its value goes
/// on in and with the comments right above it; but the comments that start a block right after the head of a section,
/// or at the start of the text, describe the block and stay at its start, and comments after the last entry of a block
/// stay at its end. The sort is stable, so of a key that a section has twice the last one still counts. Where
/// indentation lets a value go on, an entry that would be indented deeper than the entry now above it takes the
/// indentation of that one.
final class KeySorter {

    private KeySorter() {
    }

    /// Sorts the keys of every block.
    ///
    /// @param text the text; lines are separated by `\n`
    /// @param dialect the dialect
    /// @return the sorted text
    static String sort(final String text, final Dialect dialect) {
        final var lines = IniLines.parse(text, dialect);
        final var within = withinValue(lines);
        final var raw = text.split("\n", -1);
        final var result = new ArrayList<String>(raw.length);
        var index = 0;
        while (index < lines.size()) {
            if (!inBlock(lines.get(index))) {
                result.add(raw[index]);
                index++;
                continue;
            }
            final var heading = index == 0 || lines.get(index - 1) instanceof IniLines.Section;
            final var units = new ArrayList<Unit>();
            var pending = new ArrayList<String>();
            while (index < lines.size() && (inBlock(lines.get(index)) || within[index])) {
                final var line = lines.get(index);
                pending.add(raw[index]);
                if (line instanceof final IniLines.Entry entry) {
                    if (heading && units.isEmpty()) {
                        // the comments that start the block stay where they are
                        pending.removeLast();
                        result.addAll(pending);
                        pending = new ArrayList<>(List.of(raw[index]));
                    }
                    units.add(new Unit(IniLines.normalize(entry.key()), pending, pending.size() - 1));
                    pending = new ArrayList<>();
                } else if (line instanceof IniLines.Continuation && !units.isEmpty()) {
                    // the value of the last entry goes on, with the comments and blank lines between
                    units.getLast().lines().addAll(pending);
                    pending = new ArrayList<>();
                }
                index++;
            }
            units.sort(Comparator.comparing(Unit::key));
            if (dialect.continues()) {
                alignDeeper(units);
            }
            units.forEach(unit -> result.addAll(unit.lines()));
            result.addAll(pending);
        }
        return String.join("\n", result);
    }

    // an entry indented deeper than the one above it would be read as a part of its value; the lines its own value
    // goes on in are indented deeper still, so they can stay as they are
    private static void alignDeeper(final List<Unit> units) {
        var above = units.isEmpty() ? "" : units.getFirst().indentation();
        for (final var unit : units) {
            final var own = unit.indentation();
            if (own.length() > above.length()) {
                unit.lines().set(unit.entry(), above + unit.lines().get(unit.entry()).substring(own.length()));
            } else {
                above = own;
            }
        }
    }

    // the lines in which a value goes on, and the comments and blank lines before them
    private static boolean[] withinValue(final List<IniLines.Line> lines) {
        final var within = new boolean[lines.size()];
        var goesOn = false;
        for (var index = lines.size() - 1; index >= 0; index--) {
            goesOn = switch (lines.get(index)) {
                case IniLines.Continuation _ -> true;
                case IniLines.Comment _, IniLines.Blank _ -> goesOn;
                default -> false;
            };
            within[index] = goesOn;
        }
        return within;
    }

    private static boolean inBlock(final IniLines.Line line) {
        return line instanceof IniLines.Entry || line instanceof IniLines.Comment
                || line instanceof IniLines.Continuation;
    }

    /// An entry with the comments right above it and the lines its value goes on in.
    ///
    /// @param key the key as it is compared
    /// @param lines the comments, the entry and its value, as written
    /// @param entry the index of the line with the key
    private record Unit(String key, List<String> lines, int entry) {

        /// Returns the white space before the key.
        ///
        /// @return the white space
        String indentation() {
            final var line = this.lines.get(this.entry);
            return line.substring(0, line.length() - line.stripLeading().length());
        }
    }
}
