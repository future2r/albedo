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

/// JSON files with comments (`//` to the end of the line and `/* */`), as many configuration files use them; a
/// comma before a closing bracket is only a warning.
public final class JsoncLanguage implements Language {

    /// Created by [java.util.ServiceLoader].
    public JsoncLanguage() {
    }

    @Override
    public String id() {
        return "jsonc";
    }

    @Override
    public String displayName() {
        return Texts.get("language.jsonc");
    }

    @Override
    public Set<String> extensions() {
        return Set.of("jsonc");
    }

    /// Rates the first characters: comments followed by an object or an array that starts
    /// like JSON are likely JSON with comments.
    @Override
    public Match detect(final CharSequence head) {
        return Detection.rate(head, true);
    }

    /// Brackets `{}` and `[]`, indented by two spaces as the formatter does, strings in `"` and the comments of
    /// JavaScript.
    @Override
    public EditingRules editingRules() {
        return EditingRules.NONE.withBrackets("  ", new BracketPair('{', '}'), new BracketPair('[', ']'))
                .withLineComment("//")
                .withBlockComment("/*", "*/").withQuotes("\"");
    }

    @Override
    public Optional<Highlighter> highlighter() {
        return Optional.of(new JsonHighlighter());
    }

    @Override
    public Optional<Validator> validator() {
        return Optional.of(new JsonValidator(true));
    }

    /// The members and elements, as [JsonOutliner] finds them.
    @Override
    public Optional<Outliner> outliner() {
        return Optional.of(new JsonOutliner());
    }

    @Override
    public Optional<Formatter> formatter() {
        return Optional.of(new JsonFormatter(true));
    }

    @Override
    public Optional<CharacterEscaper> escaper() {
        return Optional.of(new JsonEscapes());
    }

    /// Sorting the names of every object or of the object at the caret, and copying the path at the caret.
    @Override
    public List<LanguageCommand> commands() {
        return JsonCommands.of(true);
    }
}
