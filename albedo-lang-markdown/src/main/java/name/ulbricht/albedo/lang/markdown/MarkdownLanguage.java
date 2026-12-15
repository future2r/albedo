package name.ulbricht.albedo.lang.markdown;

import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;

import name.ulbricht.albedo.spi.EditingRules;
import name.ulbricht.albedo.spi.EditingRules.BracketPair;
import name.ulbricht.albedo.spi.Formatter;
import name.ulbricht.albedo.spi.Highlighter;
import name.ulbricht.albedo.spi.IndentRule;
import name.ulbricht.albedo.spi.Language;
import name.ulbricht.albedo.spi.LanguageCommand;
import name.ulbricht.albedo.spi.Match;
import name.ulbricht.albedo.spi.Outliner;
import name.ulbricht.albedo.spi.Validator;

/// Markdown files as CommonMark describes them, with the tables, task lists, strikethrough and bare links of
/// GitHub. They are UTF-8, which is the default for new files.
public final class MarkdownLanguage implements Language {

    private static final Pattern HEADING = Pattern.compile("#{1,6}[ \\t]+\\S.*");

    // the line that ends the front matter
    private static final Pattern FRONT_MATTER_END = Pattern.compile("(?m)^(?:---|\\.\\.\\.)[ \\t]*$");

    private static final Pattern MARKUP = Pattern.compile(
            "(?m)\\]\\([^)\\s]*\\)|^```|^~~~|^[ ]{0,3}[-*+][ \\t]+\\S|^[ ]{0,3}\\d{1,9}\\.[ \\t]+\\S"
                    + "|^[ ]{0,3}>|`[^`\\n]+`"
                    + "|\\*\\*\\S|^\\|.*\\|[ \\t]*$");

    /// Created by [java.util.ServiceLoader].
    public MarkdownLanguage() {
    }

    @Override
    public String id() {
        return "markdown";
    }

    @Override
    public String displayName() {
        return Texts.get("language.name");
    }

    @Override
    public Set<String> extensions() {
        return Set.of("md", "markdown", "mdown", "mkd", "mkdn");
    }

    /// Rates the first characters: a heading that starts with `#` on the first line, or front matter, could be
    /// Markdown; with links, lists, quotes, code or tables after it, it is likely.
    @Override
    public Match detect(final CharSequence head) {
        final var text = head.toString();
        final var first = text.lines().map(String::strip).filter(line -> !line.isEmpty()).findFirst().orElse("");
        if (text.startsWith("---\n") || text.startsWith("---\r\n")) {
            // the front matter is YAML, so only what comes after it can tell that this is Markdown
            final var end = FRONT_MATTER_END.matcher(text);
            return end.find(3) && MARKUP.matcher(text).region(end.end(), text.length()).find() ? Match.LIKELY
                    : Match.POSSIBLE;
        }
        if (!HEADING.matcher(first).matches()) {
            return Match.NONE;
        }
        return MARKUP.matcher(text).find() ? Match.LIKELY : Match.POSSIBLE;
    }

    /// HTML comments, brackets `()` and `[]` that are matched and closed, indentation by two spaces as list items
    /// need it, and lists and quotes that Enter continues.
    @Override
    public EditingRules editingRules() {
        return EditingRules.NONE.withBlockComment("<!--", "-->")
                .withBrackets("  ", new BracketPair('(', ')'), new BracketPair('[', ']'))
                .withIndent(IndentRule.keep("  "))
                .withContinuer(new ListContinuer());
    }

    @Override
    public Optional<Highlighter> highlighter() {
        return Optional.of(new MarkdownHighlighter());
    }

    @Override
    public Optional<Validator> validator() {
        return Optional.of(new MarkdownValidator());
    }

    @Override
    public Optional<Formatter> formatter() {
        return Optional.of(new MarkdownFormatter());
    }

    @Override
    public Optional<Outliner> outliner() {
        return Optional.of(new MarkdownOutliner());
    }

    @Override
    public List<LanguageCommand> commands() {
        return Commands.all();
    }
}
