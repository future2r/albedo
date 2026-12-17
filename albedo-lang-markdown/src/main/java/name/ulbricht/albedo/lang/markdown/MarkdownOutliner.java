package name.ulbricht.albedo.lang.markdown;

import java.util.ArrayList;
import java.util.List;

import name.ulbricht.albedo.lang.markdown.Document.Heading;
import name.ulbricht.albedo.spi.Outline;
import name.ulbricht.albedo.spi.Outliner;
import name.ulbricht.albedo.spi.Symbol;
import name.ulbricht.albedo.spi.SymbolKind;

/// The structure of a Markdown text is the tree of its headings: a heading holds the headings of a deeper level
/// that follow it, up to the next heading of its own level or a higher one.
final class MarkdownOutliner implements Outliner {

    @Override
    public Outline outline(final String text) {
        final var headings = Document.parse(text).headings();
        final var complete = headings.size() <= Outline.MAX_SYMBOLS;
        final var kept = complete ? headings : headings.subList(0, Outline.MAX_SYMBOLS);
        return new Outline(children(kept, 0, kept.size(), text.length()), complete);
    }

    /// Builds the symbols of the headings between two indexes, the first one at the top.
    private static List<Symbol> children(final List<Heading> headings, final int from, final int to,
            final int limit) {
        final var symbols = new ArrayList<Symbol>();
        var at = from;
        while (at < to) {
            final var heading = headings.get(at);
            var next = at + 1;
            while (next < to && headings.get(next).level() > heading.level()) {
                next++;
            }
            final var end = next < headings.size() ? headings.get(next).offset() : limit;
            final var bounded = Math.min(Math.max(end, heading.titleOffset()), limit);
            final var name = Inlines.plain(heading.title());
            symbols.add(new Symbol(name.isEmpty() ? "#".repeat(heading.level()) : name, "", SymbolKind.OBJECT,
                    heading.offset(), bounded, heading.titleOffset(), children(headings, at + 1, next, bounded)));
            at = next;
        }
        return List.copyOf(symbols);
    }
}
