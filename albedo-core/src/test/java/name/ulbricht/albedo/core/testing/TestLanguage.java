package name.ulbricht.albedo.core.testing;

import java.nio.charset.Charset;
import java.nio.charset.CharsetEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import name.ulbricht.albedo.spi.CharacterEscaper;
import name.ulbricht.albedo.spi.CommandResult;
import name.ulbricht.albedo.spi.Diagnostic;
import name.ulbricht.albedo.spi.EditingRules;
import name.ulbricht.albedo.spi.EditingRules.BracketPair;
import name.ulbricht.albedo.spi.Fix;
import name.ulbricht.albedo.spi.FormatException;
import name.ulbricht.albedo.spi.FormatOption;
import name.ulbricht.albedo.spi.FormatSettings;
import name.ulbricht.albedo.spi.Formatter;
import name.ulbricht.albedo.spi.Highlighter;
import name.ulbricht.albedo.spi.Language;
import name.ulbricht.albedo.spi.LanguageCommand;
import name.ulbricht.albedo.spi.Match;
import name.ulbricht.albedo.spi.Outliner;
import name.ulbricht.albedo.spi.Severity;
import name.ulbricht.albedo.spi.ValidationContext;
import name.ulbricht.albedo.spi.Validator;

/// A language for tests, so that the tests of core and application never depend on a real language
/// module.
///
/// A text that starts with a line `!<id>` is detected as this language; it is highlighted by
/// [TestHighlighter]. Its validator marks the word `bad` as an error, fixed by writing `good`, and `odd` as a
/// warning, fixed by removing it, and the word `lonely` as a warning unless another file of its extension in the
/// same folder has it too; its formatter removes white space at the end of lines, writes upper case if [#UPPER]
/// is set, and fails at `!!`; its escaper writes `\x{HEX}`, and its only command reverses the order of the lines.
/// Its structure comes from [TestOutliner]: sections `[name]` with entries `key=value`.
///
/// @param id the identifier
/// @param displayName the display name
/// @param extensions the extensions
public record TestLanguage(String id, String displayName, Set<String> extensions) implements Language {

    /// The option of the formatter that writes upper case.
    public static final FormatOption<Boolean> UPPER = FormatOption.flag("upper", "Upper case", false);

    /// An option of the formatter that has no effect, to have a number.
    public static final FormatOption<Integer> WIDTH = FormatOption.number("width", "Width", 80, 10, 200);

    private static final Pattern WORD = Pattern.compile("\\b(?:bad|odd)\\b");

    private static final Pattern LONELY = Pattern.compile("\\blonely\\b");

    /// Creates a language whose display name and only extension are derived from the identifier.
    ///
    /// @param id the identifier
    /// @return the language
    public static TestLanguage of(final String id) {
        return new TestLanguage(id, "Test " + id, Set.of(id));
    }

    /// Returns the first line that makes a text this language.
    ///
    /// @return `!` and the identifier
    public String marker() {
        return "!" + this.id;
    }

    @Override
    public Match detect(final CharSequence head) {
        final var text = head.toString();
        return text.equals(marker()) || text.startsWith(marker() + "\n") ? Match.LIKELY : Match.NONE;
    }

    /// Returns the charset of new files, which differs from UTF-8 so that tests see the language decide it.
    ///
    /// @return ISO-8859-1
    @Override
    public Charset defaultCharset() {
        return StandardCharsets.ISO_8859_1;
    }

    @Override
    public Optional<Validator> validator() {
        return Optional.of(new Validator() {

            @Override
            public List<Diagnostic> validate(final String text) {
                return WORD.matcher(text).results()
                        .map(match -> {
                            final var length = match.end() - match.start();
                            final var bad = match.group().equals("bad");
                            return new Diagnostic(match.start(), length, bad ? Severity.ERROR : Severity.WARNING,
                                    "Word " + match.group()).withFixes(bad
                                            ? Fix.replace("Write good", match.start(), length, "good")
                                            : Fix.delete("Remove odd", match.start(), length));
                        })
                        .toList();
            }

            @Override
            public List<Diagnostic> validate(final String text, final ValidationContext context) {
                final var lonely = LONELY.matcher(text).results().toList();
                // the folder is asked only for a text with the word, so other texts do not depend on it
                if (lonely.isEmpty() || context.fileName().isEmpty()) {
                    return validate(text);
                }
                final var suffix = "." + TestLanguage.this.extensions.iterator().next();
                final var twin = context.siblings().stream()
                        .filter(name -> name.endsWith(suffix))
                        .flatMap(name -> context.read(name).stream())
                        .anyMatch(sibling -> LONELY.matcher(sibling).find());
                final var diagnostics = new ArrayList<>(validate(text));
                if (!twin) {
                    lonely.forEach(match -> diagnostics.add(new Diagnostic(match.start(),
                            match.end() - match.start(), Severity.WARNING, "Word lonely")));
                }
                diagnostics.sort((a, b) -> Integer.compare(a.offset(), b.offset()));
                return List.copyOf(diagnostics);
            }
        });
    }

    @Override
    public Optional<Formatter> formatter() {
        return Optional.of(new Formatter() {

            @Override
            public List<FormatOption<?>> options() {
                return List.of(UPPER, WIDTH);
            }

            @Override
            public String format(final String text, final FormatSettings settings) throws FormatException {
                final var failure = text.indexOf("!!");
                if (failure >= 0) {
                    throw new FormatException("Cannot format", failure);
                }
                final var formatted = text.lines().map(String::stripTrailing).collect(Collectors.joining("\n"))
                        + (text.endsWith("\n") ? "\n" : "");
                return settings.get(UPPER) ? formatted.toUpperCase(Locale.ROOT) : formatted;
            }
        });
    }

    /// Line comments with `//`, brackets `{}` and `()`, indented by two spaces, and strings in `"`.
    @Override
    public EditingRules editingRules() {
        return EditingRules.NONE.withBrackets("  ", new BracketPair('{', '}'), new BracketPair('(', ')'))
                .withLineComment("//").withQuotes("\"");
    }

    /// Names the charset in a first line `CHARSET <name>`, if the text has one.
    @Override
    public String declareCharset(final String text, final Charset charset) {
        return text.startsWith("CHARSET ") ? text.replaceFirst("^CHARSET [^\\n]*", "CHARSET " + charset.name()) : text;
    }

    @Override
    public Optional<CharacterEscaper> escaper() {
        return Optional.of(new CharacterEscaper() {

            @Override
            public String actionName() {
                return "Escape";
            }

            @Override
            public String escape(final String text, final CharsetEncoder encoder) {
                final var result = new StringBuilder();
                text.codePoints().forEach(codePoint -> {
                    if (encoder.canEncode(Character.toString(codePoint))) {
                        result.appendCodePoint(codePoint);
                    } else {
                        result.append("\\x{").append(Integer.toHexString(codePoint)).append('}');
                    }
                });
                return result.toString();
            }
        });
    }

    @Override
    public List<LanguageCommand> commands() {
        return List.of(
                LanguageCommand.replacing("reverse", "Reverse Lines",
                        text -> String.join("\n", text.lines().toList().reversed())),
                // the number of the line of the caret and the selected text, for the clipboard
                new LanguageCommand("where", "Copy Position", context -> new CommandResult.Copy(
                        context.text().substring(0, context.caret()).chars().filter(c -> c == '\n').count() + 1
                                + ":" + context.text().substring(context.selectionStart(), context.selectionEnd()))),
                // fails at the first "!"
                new LanguageCommand("refuse", "Refuse Exclamations", context -> {
                    final var index = context.text().indexOf('!');
                    if (index >= 0) {
                        throw new FormatException("No exclamations", index);
                    }
                    return new CommandResult.Replace(context.text());
                }));
    }

    @Override
    public Optional<Highlighter> highlighter() {
        return Optional.of(new TestHighlighter());
    }

    @Override
    public Optional<Outliner> outliner() {
        return Optional.of(new TestOutliner());
    }
}
