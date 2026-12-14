package name.ulbricht.albedo.lang.json;

import java.util.List;
import java.util.Optional;
import java.util.Set;

import name.ulbricht.albedo.spi.CharacterEscaper;
import name.ulbricht.albedo.spi.EditingRules;
import name.ulbricht.albedo.spi.EditingRules.BracketPair;
import name.ulbricht.albedo.spi.Formatter;
import name.ulbricht.albedo.spi.Highlighter;
import name.ulbricht.albedo.spi.Language;
import name.ulbricht.albedo.spi.LanguageCommand;
import name.ulbricht.albedo.spi.Match;
import name.ulbricht.albedo.spi.Outliner;
import name.ulbricht.albedo.spi.Validator;

/// JSON files as RFC 8259 defines them: no comments, no comma before a closing bracket. They are UTF-8, which is
/// the default for new files.
public final class JsonLanguage implements Language {

    /// Created by [java.util.ServiceLoader].
    public JsonLanguage() {
    }

    @Override
    public String id() {
        return "json";
    }

    @Override
    public String displayName() {
        return Texts.get("language.json");
    }

    @Override
    public Set<String> extensions() {
        return Set.of("json");
    }

    /// Rates the first characters: an object or an array that starts like JSON is likely JSON.
    @Override
    public Match detect(final CharSequence head) {
        return Detection.rate(head, false);
    }

    /// Brackets `{}` and `[]`, indented by two spaces as the formatter does, and strings in `"`.
    @Override
    public EditingRules editingRules() {
        return EditingRules.NONE.withBrackets("  ", new BracketPair('{', '}'), new BracketPair('[', ']'))
                .withQuotes("\"");
    }

    @Override
    public Optional<Highlighter> highlighter() {
        return Optional.of(new JsonHighlighter());
    }

    @Override
    public Optional<Validator> validator() {
        return Optional.of(new JsonValidator(false));
    }

    /// The members and elements, as [JsonOutliner] finds them.
    @Override
    public Optional<Outliner> outliner() {
        return Optional.of(new JsonOutliner());
    }

    @Override
    public Optional<Formatter> formatter() {
        return Optional.of(new JsonFormatter(false));
    }

    @Override
    public Optional<CharacterEscaper> escaper() {
        return Optional.of(new JsonEscapes());
    }

    /// Sorting the names of every object or of the object at the caret, and copying the path at the caret.
    @Override
    public List<LanguageCommand> commands() {
        return JsonCommands.of(false);
    }
}
