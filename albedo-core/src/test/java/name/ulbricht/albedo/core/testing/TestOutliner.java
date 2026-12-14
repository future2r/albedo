package name.ulbricht.albedo.core.testing;

import java.util.ArrayList;
import java.util.List;

import name.ulbricht.albedo.spi.Outline;
import name.ulbricht.albedo.spi.Outliner;
import name.ulbricht.albedo.spi.Symbol;
import name.ulbricht.albedo.spi.SymbolKind;

/// The outliner of [TestLanguage]: a line `[name]` starts a section, which ends where the next one starts, and a
/// line `key=value` is an entry, in the section above it or at the top. A line that starts with `[` but has no `]`
/// makes the outline not complete, and the line `[!]` makes the outliner fail.
final class TestOutliner implements Outliner {

    @Override
    public Outline outline(final String text) {
        final var roots = new ArrayList<Symbol>();
        var complete = true;
        Section section = null;
        var start = 0;
        for (final var line : text.split("\n", -1)) {
            final var end = start + line.length();
            if (line.equals("[!]")) {
                throw new IllegalStateException("Outliner fails at [!]");
            }
            if (line.startsWith("[")) {
                if (section != null) {
                    roots.add(section.symbol(start - 1));
                    section = null;
                }
                final var close = line.indexOf(']');
                if (close < 0) {
                    complete = false;
                } else {
                    section = new Section(line.substring(1, close), start);
                }
            } else {
                final var equals = line.indexOf('=');
                if (equals > 0 && !line.startsWith("!")) {
                    final var entry = Symbol.leaf(line.substring(0, equals), line.substring(equals + 1),
                            SymbolKind.ENTRY, start, end, start);
                    if (section == null) {
                        roots.add(entry);
                    } else {
                        section.entries.add(entry);
                    }
                }
            }
            start = end + 1;
        }
        if (section != null) {
            roots.add(section.symbol(text.length()));
        }
        return new Outline(roots, complete);
    }

    /// A section while its entries are read.
    private static final class Section {

        private final String name;
        private final int start;
        private final List<Symbol> entries = new ArrayList<>();

        Section(final String name, final int start) {
            this.name = name;
            this.start = start;
        }

        Symbol symbol(final int end) {
            return new Symbol(this.name, "", SymbolKind.OBJECT, this.start, Math.max(this.start, end),
                    this.start + 1, this.entries);
        }
    }
}
