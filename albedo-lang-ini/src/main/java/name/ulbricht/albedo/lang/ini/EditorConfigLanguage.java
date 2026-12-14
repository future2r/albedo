package name.ulbricht.albedo.lang.ini;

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

/// EditorConfig files (`.editorconfig`), as https://editorconfig.org specifies them: INI with globs as section names,
/// only `=` between a key and its value, and `root` before the first section. The validator knows the properties of
/// the specification and their values. The files are UTF-8, as the specification demands.
public final class EditorConfigLanguage implements Language {

    /// Created by [java.util.ServiceLoader].
    public EditorConfigLanguage() {
    }

    @Override
    public String id() {
        return "editorconfig";
    }

    @Override
    public String displayName() {
        return Texts.get("language.editorconfig");
    }

    /// None: the files have a fixed name.
    @Override
    public Set<String> extensions() {
        return Set.of();
    }

    @Override
    public Set<String> fileNames() {
        return Set.of(".editorconfig");
    }

    /// Rates the first characters: `root = true` before the first section, or a first section with a glob whose first
    /// entry is a known property, is likely EditorConfig.
    @Override
    public Match detect(final CharSequence head) {
        return Detection.editorConfig(head);
    }

    /// Line comments with `#`, and brackets for the globs of sections.
    @Override
    public EditingRules editingRules() {
        return IniLanguage.rules(Dialect.EDITORCONFIG);
    }

    @Override
    public Optional<Highlighter> highlighter() {
        return Optional.of(new IniHighlighter(Dialect.EDITORCONFIG));
    }

    @Override
    public Optional<Validator> validator() {
        return Optional.of(new IniValidator(Dialect.EDITORCONFIG));
    }

    /// The sections with their properties, as [IniOutliner] finds them.
    @Override
    public Optional<Outliner> outliner() {
        return Optional.of(new IniOutliner(Dialect.EDITORCONFIG));
    }

    @Override
    public Optional<Formatter> formatter() {
        return Optional.of(new IniFormatter(Dialect.EDITORCONFIG));
    }

    @Override
    public List<LanguageCommand> commands() {
        return IniLanguage.commands(Dialect.EDITORCONFIG);
    }
}
