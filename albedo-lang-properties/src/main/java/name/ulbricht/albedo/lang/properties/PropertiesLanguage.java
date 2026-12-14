package name.ulbricht.albedo.lang.properties;

import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;

import name.ulbricht.albedo.spi.CharacterEscaper;
import name.ulbricht.albedo.spi.EditingRules;
import name.ulbricht.albedo.spi.Formatter;
import name.ulbricht.albedo.spi.Highlighter;
import name.ulbricht.albedo.spi.Language;
import name.ulbricht.albedo.spi.LanguageCommand;
import name.ulbricht.albedo.spi.Match;
import name.ulbricht.albedo.spi.Outliner;
import name.ulbricht.albedo.spi.Validator;

/// Properties files, as `java.util.Properties` and `java.util.ResourceBundle` read them.
///
/// New files are UTF-8, which `ResourceBundle` reads; a file that is not valid UTF-8 is read as ISO-8859-1, which
/// `Properties.load` with a stream reads. Characters that a charset cannot hold are written as Unicode escapes: a
/// backslash, `u` and four hexadecimal digits.
public final class PropertiesLanguage implements Language {

    // the first line that is neither blank nor a comment looks like "key = value"
    private static final Pattern ENTRY = Pattern.compile("[^\\s=:#!][^\\s=:]*[ \\t\\f]*[=:].*");

    /// Created by [java.util.ServiceLoader].
    public PropertiesLanguage() {
    }

    @Override
    public String id() {
        return "properties";
    }

    @Override
    public String displayName() {
        return Texts.get("language.name");
    }

    @Override
    public Set<String> extensions() {
        return Set.of("properties");
    }

    /// Rates the first characters: a line `key = value` could be a Properties file, but many formats have such
    /// lines, so it is never more than possible.
    @Override
    public Match detect(final CharSequence head) {
        return head.toString().lines()
                .map(String::strip)
                .filter(line -> !line.isEmpty() && !Syntax.startsComment(line.charAt(0)))
                .findFirst()
                .filter(line -> ENTRY.matcher(line).matches())
                .map(_ -> Match.POSSIBLE)
                .orElse(Match.NONE);
    }

    @Override
    public Optional<Charset> fallbackCharset() {
        return Optional.of(StandardCharsets.ISO_8859_1);
    }

    /// Line comments with `#`.
    @Override
    public EditingRules editingRules() {
        return EditingRules.NONE.withLineComment("#");
    }

    @Override
    public Optional<Highlighter> highlighter() {
        return Optional.of(new PropertiesHighlighter());
    }

    @Override
    public Optional<Validator> validator() {
        return Optional.of(new PropertiesValidator());
    }

    /// The keys, as [PropertiesOutliner] finds them.
    @Override
    public Optional<Outliner> outliner() {
        return Optional.of(new PropertiesOutliner());
    }

    @Override
    public Optional<Formatter> formatter() {
        return Optional.of(new PropertiesFormatter());
    }

    @Override
    public Optional<CharacterEscaper> escaper() {
        return Optional.of(new UnicodeEscapes());
    }

    @Override
    public List<LanguageCommand> commands() {
        return List.of(
                LanguageCommand.replacing("to-escapes", Texts.get("command.toEscapes"), UnicodeEscapes::toEscapes),
                LanguageCommand.replacing("from-escapes", Texts.get("command.fromEscapes"),
                        UnicodeEscapes::fromEscapes),
                LanguageCommand.replacing("sort-keys-blocks", Texts.get("command.sortBlocks"), KeySorter::sortBlocks),
                LanguageCommand.replacing("sort-keys-file", Texts.get("command.sortFile"), KeySorter::sortFile));
    }
}
