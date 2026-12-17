package name.ulbricht.albedo.lang.csv;

import java.util.ArrayList;
import java.util.Optional;

import name.ulbricht.albedo.spi.Outline;
import name.ulbricht.albedo.spi.Outliner;
import name.ulbricht.albedo.spi.Preview;
import name.ulbricht.albedo.spi.Symbol;
import name.ulbricht.albedo.spi.SymbolKind;

/// Finds the columns of a table by its heading: one part for each field of the first row, named by its value, of which
/// at most [#MAX_NAME] characters are shown, and with its number as detail, so Go to Symbol finds a column by its name.
/// The rows are no parts; a table may have far more of them than an outline shows. The outline is not complete if the
/// heading has a quote without its partner.
final class TableOutliner implements Outliner {

    /// How many characters of the name of a column are shown at most.
    static final int MAX_NAME = 80;

    // empty for CSV, whose delimiter comes from the text
    private final Optional<Dialect> dialect;

    /// Creates an outliner.
    ///
    /// @param dialect the dialect, or empty to find it in the text
    TableOutliner(final Optional<Dialect> dialect) {
        this.dialect = dialect;
    }

    @Override
    public Outline outline(final String text) {
        final var heading = Table.read(text, this.dialect.orElseGet(() -> Dialect.csv(text))).heading();
        if (heading == null || heading.blank()) {
            return Outline.EMPTY;
        }
        final var symbols = new ArrayList<Symbol>();
        var complete = true;
        for (var index = 0; index < heading.fields().size(); index++) {
            if (symbols.size() == Outline.MAX_SYMBOLS) {
                return new Outline(symbols, false);
            }
            final var field = heading.fields().get(index);
            final var number = String.valueOf(index + 1);
            final var name = Preview.of(field.value().strip().replace('\n', ' '), MAX_NAME);
            symbols.add(Symbol.leaf(name.isEmpty() ? Texts.format("outline.unnamed", number) : name,
                    Texts.format("outline.column", number), SymbolKind.PROPERTY, field.start(), field.end(),
                    field.quoted() ? field.open() : field.start()));
            complete &= !field.quoted() || field.closed();
        }
        return new Outline(symbols, complete);
    }
}
