package name.ulbricht.albedo.lang.csv;

import java.util.List;
import java.util.Optional;
import java.util.Set;

import name.ulbricht.albedo.spi.EditingRules;
import name.ulbricht.albedo.spi.Formatter;
import name.ulbricht.albedo.spi.Highlighter;
import name.ulbricht.albedo.spi.Language;
import name.ulbricht.albedo.spi.LanguageCommand;
import name.ulbricht.albedo.spi.Match;
import name.ulbricht.albedo.spi.Outliner;
import name.ulbricht.albedo.spi.Validator;

/// Comma-separated values as RFC 4180 describes them, where the first row is the heading. The delimiter is the comma,
/// the semicolon or the vertical bar, whichever the first line has most of; a semicolon is what spreadsheets write
/// in countries with a decimal comma.
public final class CsvLanguage implements Language {

    /// Created by [java.util.ServiceLoader].
    public CsvLanguage() {
    }

    @Override
    public String id() {
        return "csv";
    }

    @Override
    public String displayName() {
        return Texts.get("language.csv");
    }

    @Override
    public Set<String> extensions() {
        return Set.of("csv");
    }

    /// Rates the first characters: lines with the same number of commas, semicolons or vertical bars could be CSV,
    /// but never more than possible.
    @Override
    public Match detect(final CharSequence head) {
        return Dialect.rate(head, Dialect.CSV_DELIMITERS);
    }

    /// A quote typed at the start of a field gets its partner: after the delimiter the line clearly has most of,
    /// and not inside quotes.
    @Override
    public EditingRules editingRules() {
        return EditingRules.NONE.withQuotes("\"", Dialect::opensCsvField);
    }

    @Override
    public Optional<Highlighter> highlighter() {
        return Optional.of(new TableHighlighter((char) 0));
    }

    @Override
    public Optional<Validator> validator() {
        return Optional.of(new TableValidator(Optional.empty()));
    }

    @Override
    public Optional<Formatter> formatter() {
        return Optional.of(new TableFormatter(Optional.empty()));
    }

    @Override
    public Optional<Outliner> outliner() {
        return Optional.of(new TableOutliner(Optional.empty()));
    }

    /// Sorting by a column, deleting and copying it, copying the table as Markdown, and aligning the columns.
    @Override
    public List<LanguageCommand> commands() {
        return new Columns(Optional.empty()).commands(true);
    }
}
