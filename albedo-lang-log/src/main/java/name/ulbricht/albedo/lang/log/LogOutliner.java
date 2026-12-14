package name.ulbricht.albedo.lang.log;

import java.util.ArrayList;

import name.ulbricht.albedo.spi.Outline;
import name.ulbricht.albedo.spi.Outliner;
import name.ulbricht.albedo.spi.Symbol;
import name.ulbricht.albedo.spi.SymbolKind;

/// Lists the warnings and errors of a log: one part for each entry of level warning or error, named by its level and
/// the start of its message, with its time stamp as detail. A part reaches over the whole entry, its stack trace
/// included, and the caret goes to its start. The outline is complete unless the log has more than
/// [Outline#MAX_SYMBOLS] of these entries.
final class LogOutliner implements Outliner {

    private static final int PREVIEW = 60;

    @Override
    public Outline outline(final String text) {
        final var symbols = new ArrayList<Symbol>();
        // one part more than shown tells that parts are missing
        Entries.forEach(text, entry -> {
            if (entry.level().filter(Level::atLeastWarning).isPresent()) {
                symbols.add(Symbol.leaf(name(entry.level().get(), entry.message()), entry.timestamp(),
                        SymbolKind.ENTRY, entry.start(), entry.end(), entry.start()));
            }
            return symbols.size() <= Outline.MAX_SYMBOLS;
        });
        if (symbols.size() > Outline.MAX_SYMBOLS) {
            return new Outline(symbols.subList(0, Outline.MAX_SYMBOLS), false);
        }
        return new Outline(symbols, true);
    }

    private static String name(final Level level, final String message) {
        final var word = Texts.get(level == Level.ERROR ? "level.error" : "level.warning");
        final var name = message.isEmpty() ? word : word + ": " + message;
        return name.length() <= PREVIEW ? name : name.substring(0, PREVIEW - 1) + "…";
    }
}
