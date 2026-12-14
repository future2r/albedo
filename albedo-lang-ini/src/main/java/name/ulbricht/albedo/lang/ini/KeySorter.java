package name.ulbricht.albedo.lang.ini;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/// Sorts the keys of an INI text by their names, without regard to case. A block, that is entries and comments
/// without a blank line, a section or a line that is not valid between them, is sorted on its own, so sections never
/// mix and blank lines stay where they are. An entry moves with the lines its value goes on in and with the comments
/// right above it; but the comments that start a block right after the head of a section, or at the start of the text,
/// describe the block and stay at its start, and comments after the last entry of a block stay at its end. The sort is
/// stable, so of a key that a section has twice the last one still counts.
final class KeySorter {

    private KeySorter() {
    }

    /// Sorts the keys of every block.
    ///
    /// @param text the text; lines are separated by `\n`
    /// @param dialect the dialect
    /// @return the sorted text
    static String sort(final String text, final Dialect dialect) {
        final var lines = Lines.parse(text, dialect);
        final var raw = text.split("\n", -1);
        final var result = new ArrayList<String>(raw.length);
        var index = 0;
        while (index < lines.size()) {
            if (!inBlock(lines.get(index))) {
                result.add(raw[index]);
                index++;
                continue;
            }
            final var heading = index == 0 || lines.get(index - 1) instanceof Lines.Section;
            final var units = new ArrayList<Unit>();
            var pending = new ArrayList<String>();
            while (index < lines.size() && inBlock(lines.get(index))) {
                final var line = lines.get(index);
                pending.add(raw[index]);
                if (line instanceof final Lines.Entry entry) {
                    if (heading && units.isEmpty()) {
                        // the comments that start the block stay where they are
                        pending.removeLast();
                        result.addAll(pending);
                        pending = new ArrayList<>(List.of(raw[index]));
                    }
                    units.add(new Unit(Lines.normalize(entry.key()), pending));
                    pending = new ArrayList<>();
                } else if (line instanceof Lines.Continuation && !units.isEmpty()) {
                    // the value of the last entry goes on, with the comments between
                    units.getLast().lines().addAll(pending);
                    pending = new ArrayList<>();
                }
                index++;
            }
            units.sort(Comparator.comparing(Unit::key));
            units.forEach(unit -> result.addAll(unit.lines()));
            result.addAll(pending);
        }
        return String.join("\n", result);
    }

    private static boolean inBlock(final Lines.Line line) {
        return line instanceof Lines.Entry || line instanceof Lines.Comment || line instanceof Lines.Continuation;
    }

    /// An entry with the comments right above it and the lines its value goes on in.
    ///
    /// @param key the key as it is compared
    /// @param lines the comments, the entry and its value, as written
    private record Unit(String key, List<String> lines) {
    }
}
