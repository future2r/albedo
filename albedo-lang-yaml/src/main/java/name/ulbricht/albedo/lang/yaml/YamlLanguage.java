package name.ulbricht.albedo.lang.yaml;

import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;

import name.ulbricht.albedo.spi.CommandResult;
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

/// YAML files (`.yaml`, `.yml`), as YAML 1.2 defines them. They are UTF-8, which is the default for new files; YAML
/// knows no other charset than UTF-8, UTF-16 and UTF-32, so there is no fallback and no escaper.
public final class YamlLanguage implements Language {

    // the first line that is neither blank nor a comment is a key with a colon, as in "name: value"
    private static final Pattern KEY = Pattern.compile("(?:- )?[A-Za-z_][A-Za-z0-9_.-]*:(?:[ \\t].*)?");

    // the start of a document after another one: a key, an item, a collection in brackets, a value in quotes, a block
    // scalar, or something about the value or the document
    private static final Pattern DOCUMENT = Pattern.compile(
            "[^\\s\\[\\]{}<>*_`|#!][^\\s:<>`]*:(?:\\s|$)|-(?:\\s|$)|\\?\\s|[\\[{](?!.*\\]\\()|[\"'&%]|!(?!\\[)"
                    + "|[|>][-+0-9]*$|---|\\.\\.\\.");

    // the end of a line up to the caret where a quote starts a value: at its start, after ": ", "- ", "[", "{" or ","
    private static final Pattern QUOTE = Pattern.compile("(?:^[ \\t]*|[:,-][ \\t]+|[\\[{,][ \\t]*)$");

    /// The text of one level of indentation, which the editor and the formatter use.
    private static final String UNIT = "  ";

    /// Created by [java.util.ServiceLoader].
    public YamlLanguage() {
    }

    @Override
    public String id() {
        return "yaml";
    }

    @Override
    public String displayName() {
        return Texts.get("language.yaml");
    }

    @Override
    public Set<String> extensions() {
        return Set.of("yaml", "yml");
    }

    /// Rates the first characters: a `%YAML` directive is certain, a first line `---` is likely, and a key with a
    /// colon only possible, as other formats have such lines too. A text between two lines `---` with other text than
    /// YAML after it is only possible too: YAML is then the front matter of another format. A text that starts with a
    /// bracket is never more than nothing, although JSON is YAML, so that JSON is not taken for YAML.
    @Override
    public Match detect(final CharSequence head) {
        final var lines = head.toString().lines()
                .filter(line -> !line.isBlank() && !line.stripLeading().startsWith("#"))
                .map(String::stripTrailing)
                .toList();
        if (lines.isEmpty()) {
            return Match.NONE;
        }
        final var line = lines.getFirst();
        if (line.startsWith("%YAML")) {
            return Match.CERTAIN;
        }
        if (line.equals("---") || line.startsWith("--- ")) {
            final var second = lines.subList(1, lines.size()).indexOf("---") + 1;
            return second > 0 && second + 1 < lines.size() && !DOCUMENT.matcher(lines.get(second + 1)).lookingAt()
                    ? Match.POSSIBLE : Match.LIKELY;
        }
        return KEY.matcher(line).matches() ? Match.POSSIBLE : Match.NONE;
    }

    /// Comments with `#`, brackets of flow collections, quotes where a value starts, and indentation by two spaces,
    /// which [#next(String, String)] finds from the text up to the caret.
    @Override
    public EditingRules editingRules() {
        return EditingRules.NONE.withLineComment("#")
                .withBrackets(UNIT, new BracketPair('{', '}'), new BracketPair('[', ']'))
                .withIndent(new IndentRule(UNIT, YamlLanguage::opens).withNext(YamlLanguage::next))
                .withQuotes("\"'", before -> QUOTE.matcher(before).find());
    }

    @Override
    public Optional<Highlighter> highlighter() {
        return Optional.of(new YamlHighlighter());
    }

    @Override
    public Optional<Validator> validator() {
        return Optional.of(new YamlValidator());
    }

    /// The keys and items, as [YamlOutliner] finds them.
    @Override
    public Optional<Outliner> outliner() {
        return Optional.of(new YamlOutliner());
    }

    @Override
    public Optional<Formatter> formatter() {
        return Optional.of(new YamlFormatter());
    }

    /// Sorting the keys of every mapping or of the mapping at the caret, and copying the path at the caret.
    @Override
    public List<LanguageCommand> commands() {
        return List.of(
                new LanguageCommand("sort-keys", Texts.get("command.sortKeys"),
                        context -> new CommandResult.Replace(KeySorter.sortAll(context.text()))),
                new LanguageCommand("sort-keys-here", Texts.get("command.sortKeysHere"),
                        context -> new CommandResult.Replace(KeySorter.sortAt(context.text(), context.caret()))),
                new LanguageCommand("copy-path", Texts.get("command.copyPath"),
                        context -> new CommandResult.Copy(YamlPath.at(context.text(), context.caret()))));
    }

    /// Tells whether the line after a line goes one level deeper: after a key without a value on its line, a `-` or
    /// `?` without one, the header of a block scalar or an opening bracket.
    ///
    /// @param line the line up to the caret
    /// @return `true` if the next line is indented one level deeper
    static boolean opens(final String line) {
        final var lexemes = Lexer.line(line, 0, line.length(), Lexer.State.TEXT).lexemes().stream()
                .filter(lexeme -> lexeme.kind() != Lexeme.Kind.COMMENT)
                .toList();
        if (lexemes.isEmpty()) {
            return false;
        }
        return switch (lexemes.getLast().kind()) {
            case VALUE, ENTRY, KEY, HEADER, OPEN -> true;
            default -> false;
        };
    }

    /// Finds the indentation of the line that Enter starts, from the text up to the caret.
    ///
    /// After a key without a value the new line goes one level deeper than the key, also after `- name:`; after `-` or
    /// `?` one level deeper than that, after an opening bracket one level deeper than the line; after the header of a
    /// block scalar one level deeper than its key or as its indentation indicator says, and inside its content it keeps
    /// the indentation. A string in quotes that is not closed goes on one level deeper than its key. After an entry of
    /// a mapping that starts on the line of a `-`, such as `- name: x`, the next key goes below `name`; any other line
    /// keeps its indentation.
    ///
    /// @param head the text up to the caret
    /// @param unit the text of one level; YAML has no tabs, so a tab counts as two spaces
    /// @return the indentation of the new line, in spaces
    static String next(final String head, final String unit) {
        final var width = unit.contains("\t") ? UNIT.length() : unit.length();
        var state = Lexer.State.TEXT;
        var start = 0;
        Lexer.Line line;
        while (true) {
            final var newline = head.indexOf('\n', start);
            line = Lexer.line(head, start, newline < 0 ? head.length() : newline, state);
            if (newline < 0) {
                break;
            }
            state = line.next();
            start = newline + 1;
        }
        var indent = 0;
        while (start + indent < head.length() && Lexer.white(head.charAt(start + indent))) {
            indent++;
        }
        final var next = line.next();
        if (next.mode() == Lexer.Mode.BLOCK) {
            return " ".repeat(blockIndent(line, indent, width));
        }
        final var pieces = line.lexemes().stream().filter(lexeme -> lexeme.kind() != Lexeme.Kind.COMMENT).toList();
        final var lineStart = start;
        final var key = pieces.stream().filter(Lexeme::key).findFirst().map(found -> found.start() - lineStart);
        if (next.mode() != Lexer.Mode.NORMAL && state.mode() == Lexer.Mode.NORMAL && !next.inFlow()) {
            // a string that goes on needs more indentation than its key
            return " ".repeat(key.orElse(indent) + width);
        }
        if (pieces.isEmpty() || next.mode() != Lexer.Mode.NORMAL) {
            return " ".repeat(indent);
        }
        final var last = pieces.getLast();
        final var column = last.start() - start;
        return " ".repeat(switch (last.kind()) {
            case VALUE -> key.orElse(column) + width;
            case ENTRY, KEY -> column + width;
            case OPEN -> indent + width;
            default -> !next.inFlow() && pieces.getFirst().kind() == Lexeme.Kind.ENTRY ? key.orElse(indent) : indent;
        });
    }

    // the indentation of the next line of a block scalar: after the header one level below the key, then as the
    // content goes
    private static int blockIndent(final Lexer.Line line, final int indent, final int width) {
        final var next = line.next();
        final var content = next.indent() >= 0 ? next.indent() : Math.max(next.parent(), 0) + width;
        final var header = line.lexemes().stream().anyMatch(lexeme -> lexeme.kind() == Lexeme.Kind.HEADER);
        return header ? content : Math.max(indent, content);
    }
}
