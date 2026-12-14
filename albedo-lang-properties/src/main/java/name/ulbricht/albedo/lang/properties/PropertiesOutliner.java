package name.ulbricht.albedo.lang.properties;

import java.util.ArrayList;

import name.ulbricht.albedo.spi.Outline;
import name.ulbricht.albedo.spi.Outliner;
import name.ulbricht.albedo.spi.Symbol;
import name.ulbricht.albedo.spi.SymbolKind;

/// Finds the properties of a Properties text: one part for each key, in the order of the text, with the start of its
/// value as its detail. A part reaches over every line of its property, and the caret goes to its key. Comments and
/// blank lines are no parts. A Properties text has no errors, so the outline is complete unless the text has more
/// than [Outline#MAX_SYMBOLS] keys; the others are left out.
final class PropertiesOutliner implements Outliner {

    private static final int PREVIEW = 40;

    @Override
    public Outline outline(final String text) {
        final var symbols = new ArrayList<Symbol>();
        for (final var entry : Entries.parse(text)) {
            if (entry instanceof final Entries.Property property) {
                if (symbols.size() == Outline.MAX_SYMBOLS) {
                    return new Outline(symbols, false);
                }
                final var start = property.pieces().getFirst().offset();
                final var last = property.pieces().getLast();
                final var value = Syntax.unescape(property.logical().substring(property.valueStart()));
                symbols.add(Symbol.leaf(Syntax.unescape(property.rawKey()), preview(value), SymbolKind.ENTRY, start,
                        last.offset() + last.text().length(), start));
            }
        }
        return new Outline(symbols, true);
    }

    private static String preview(final String value) {
        final var line = value.replace('\n', ' ').replace('\r', ' ');
        return line.length() <= PREVIEW ? line : line.substring(0, PREVIEW - 1) + "…";
    }
}
