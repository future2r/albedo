package name.ulbricht.albedo.lang.ini;

import java.util.ArrayList;

import name.ulbricht.albedo.spi.Outline;
import name.ulbricht.albedo.spi.Outliner;
import name.ulbricht.albedo.spi.Symbol;
import name.ulbricht.albedo.spi.SymbolKind;

/// Finds the sections and keys of an INI text. Each section is a part with its keys inside, and the keys before the
/// first section are parts at the top; a key has the start of its value as its detail, with the lines the value goes
/// on in. A key reaches to the end of its value, a section from its `[` to the end of its last key, and the caret goes
/// to the name of a section, `[]` if it has none, or to a key. Lines that are not valid are left out, so
/// the outline is complete unless the text has more than [Outline#MAX_SYMBOLS] parts.
final class IniOutliner implements Outliner {

    private static final int PREVIEW = 40;

    private final Dialect dialect;

    /// Creates an outliner.
    ///
    /// @param dialect the dialect
    IniOutliner(final Dialect dialect) {
        this.dialect = dialect;
    }

    @Override
    public Outline outline(final String text) {
        final var roots = new ArrayList<Symbol>();
        var left = Outline.MAX_SYMBOLS;
        for (final var group : Lines.groups(Lines.parse(text, this.dialect))) {
            if (group.header().isPresent() && left-- == 0) {
                return new Outline(roots, false);
            }
            final var keys = new ArrayList<Symbol>();
            var complete = true;
            final var body = group.body();
            for (var index = 0; index < body.size(); index++) {
                if (!(body.get(index) instanceof final Lines.Entry entry)) {
                    continue;
                }
                if (left-- == 0) {
                    complete = false;
                    break;
                }
                // the value with the lines it goes on in, joined by spaces, as far as the preview shows it
                var end = entry.valueEnd();
                final var value = new StringBuilder(entry.value());
                for (var next = index + 1; next < body.size(); next++) {
                    final var line = body.get(next);
                    if (line instanceof final Lines.Continuation continuation) {
                        end = continuation.contentEnd();
                        if (value.length() <= PREVIEW) {
                            value.append(value.isEmpty() ? "" : " ")
                                    .append(text, continuation.content(), continuation.contentEnd());
                        }
                    } else if (!(line instanceof Lines.Comment)) {
                        break;
                    }
                }
                keys.add(Symbol.leaf(entry.key(), preview(value.toString()), SymbolKind.ENTRY, entry.keyStart(), end,
                        entry.keyStart()));
            }
            if (group.header().isPresent()) {
                final var section = group.header().get();
                final var end = keys.isEmpty() ? section.contentEnd()
                        : Math.max(section.contentEnd(), keys.getLast().end());
                // a section without a name still needs something to show
                final var name = section.name().isBlank() ? "[]" : section.name().strip();
                roots.add(new Symbol(name, "", SymbolKind.OBJECT, section.open(), end, section.nameStart(), keys));
            } else {
                roots.addAll(keys);
            }
            if (!complete) {
                return new Outline(roots, false);
            }
        }
        return new Outline(roots, true);
    }

    private static String preview(final String value) {
        return value.length() <= PREVIEW ? value : value.substring(0, PREVIEW - 1) + "…";
    }
}
