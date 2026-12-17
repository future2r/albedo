package name.ulbricht.albedo.lang.ini;

import java.util.List;
import java.util.Optional;
import java.util.Set;

import name.ulbricht.albedo.spi.EditingRules;
import name.ulbricht.albedo.spi.EditingRules.BracketPair;
import name.ulbricht.albedo.spi.Formatter;
import name.ulbricht.albedo.spi.Highlighter;
import name.ulbricht.albedo.spi.Language;
import name.ulbricht.albedo.spi.LanguageCommand;
import name.ulbricht.albedo.spi.Match;
import name.ulbricht.albedo.spi.Outliner;
import name.ulbricht.albedo.spi.Validator;

/// INI files (`.ini`, `.cfg`): sections in brackets with entries `key = value` or `key: value`, and comments that
/// start with `;` or `#`. Keys and section names are compared without regard to case. A comment after a value is part
/// of the value, and a value goes on in the lines indented deeper than its entry, also after blank lines, as Python's
/// `configparser` reads them.
///
/// Files that are not valid UTF-8 are read in the charset of the operating system, as most INI files on Windows are
/// written.
public final class IniLanguage implements Language {

    /// Created by [java.util.ServiceLoader].
    public IniLanguage() {
    }

    @Override
    public String id() {
        return "ini";
    }

    @Override
    public String displayName() {
        return Texts.get("language.ini");
    }

    @Override
    public Set<String> extensions() {
        return Set.of("ini", "cfg");
    }

    /// Rates the first characters: a section with a plain name as the first line that is neither blank nor a comment
    /// is likely INI if an entry follows, otherwise only possibly.
    @Override
    public Match detect(final CharSequence head) {
        return Detection.ini(head);
    }

    /// Line comments with `;`, and brackets for the names of sections.
    @Override
    public EditingRules editingRules() {
        return rules(Dialect.INI);
    }

    @Override
    public Optional<Highlighter> highlighter() {
        return Optional.of(new IniHighlighter(Dialect.INI));
    }

    @Override
    public Optional<Validator> validator() {
        return Optional.of(new IniValidator(Dialect.INI));
    }

    /// The sections with their keys, as [IniOutliner] finds them.
    @Override
    public Optional<Outliner> outliner() {
        return Optional.of(new IniOutliner(Dialect.INI));
    }

    @Override
    public Optional<Formatter> formatter() {
        return Optional.of(new IniFormatter(Dialect.INI));
    }

    @Override
    public List<LanguageCommand> commands() {
        return commands(Dialect.INI);
    }

    /// Returns the editing rules of a dialect.
    ///
    /// @param dialect the dialect
    /// @return the rules: its line comment and brackets for the names of sections
    static EditingRules rules(final Dialect dialect) {
        return EditingRules.NONE.withBrackets("    ", new BracketPair('[', ']')).withLineComment(dialect.comment());
    }

    /// Returns the commands of a dialect.
    ///
    /// @param dialect the dialect
    /// @return the commands: sorting the keys
    static List<LanguageCommand> commands(final Dialect dialect) {
        return List.of(LanguageCommand.replacing("sort-keys", Texts.get("command.sortKeys"),
                text -> KeySorter.sort(text, dialect)));
    }
}
