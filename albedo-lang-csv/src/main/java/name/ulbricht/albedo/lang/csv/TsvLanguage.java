package name.ulbricht.albedo.lang.csv;

import java.util.List;
import java.util.Optional;
import java.util.Set;

import name.ulbricht.albedo.spi.EditingRules;
import name.ulbricht.albedo.spi.Formatter;
import name.ulbricht.albedo.spi.Highlighter;
import name.ulbricht.albedo.spi.IndentRule;
import name.ulbricht.albedo.spi.Language;
import name.ulbricht.albedo.spi.LanguageCommand;
import name.ulbricht.albedo.spi.Match;
import name.ulbricht.albedo.spi.Outliner;
import name.ulbricht.albedo.spi.Validator;

/// Tab-separated values, where the first row is the heading. Fields may be quoted as in CSV, which is what
/// spreadsheets write when a value holds a tab, a line break or a quote.
public final class TsvLanguage implements Language {

    private static final String TAB = "\t";

    /// Created by [java.util.ServiceLoader].
    public TsvLanguage() {
    }

    @Override
    public String id() {
        return "tsv";
    }

    @Override
    public String displayName() {
        return Texts.get("language.tsv");
    }

    @Override
    public Set<String> extensions() {
        return Set.of("tsv", "tab");
    }

    /// Rates the first characters: lines with the same number of tabs could be TSV, but never more than possible.
    @Override
    public Match detect(final CharSequence head) {
        return Dialect.rate(head, TAB);
    }

    /// A quote typed at the start of a field gets its partner; Tab always inserts a tab, the delimiter, whatever
    /// indentation the settings or an EditorConfig file prescribe.
    @Override
    public EditingRules editingRules() {
        return EditingRules.NONE.withIndent(IndentRule.fixed(TAB))
                .withQuotes("\"", before -> Dialect.opensField(before, '\t'));
    }

    @Override
    public Optional<Highlighter> highlighter() {
        return Optional.of(new TableHighlighter('\t'));
    }

    @Override
    public Optional<Validator> validator() {
        return Optional.of(new TableValidator(Optional.of(Dialect.TSV)));
    }

    @Override
    public Optional<Formatter> formatter() {
        return Optional.of(new TableFormatter(Optional.of(Dialect.TSV)));
    }

    @Override
    public Optional<Outliner> outliner() {
        return Optional.of(new TableOutliner(Optional.of(Dialect.TSV)));
    }

    /// Sorting by a column, deleting and copying it, and copying the table as Markdown; aligning needs spaces, which
    /// a tab-separated table does not pad with.
    @Override
    public List<LanguageCommand> commands() {
        return new Columns(Optional.of(Dialect.TSV)).commands(false);
    }
}
