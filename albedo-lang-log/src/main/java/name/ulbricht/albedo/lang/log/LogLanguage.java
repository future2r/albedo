package name.ulbricht.albedo.lang.log;

import java.util.List;
import java.util.Optional;
import java.util.Set;

import name.ulbricht.albedo.spi.Highlighter;
import name.ulbricht.albedo.spi.Language;
import name.ulbricht.albedo.spi.LanguageCommand;
import name.ulbricht.albedo.spi.Match;
import name.ulbricht.albedo.spi.Outliner;

/// Log files (`.log`): the output of logging libraries such as Logback, Log4j, `java.util.logging`, syslog or
/// Python's `logging`. Albedo colours the entries, lists the warnings and errors in the structure view and can keep
/// only those, or copy the entry at the caret with its stack trace.
public final class LogLanguage implements Language {

    /// How many lines at the start of a text [#detect(CharSequence)] reads.
    private static final int DETECT_LINES = 50;

    /// Creates the language; the service loader calls this constructor.
    public LogLanguage() {
    }

    @Override
    public String id() {
        return "log";
    }

    @Override
    public String displayName() {
        return Texts.get("language.name");
    }

    @Override
    public Set<String> extensions() {
        return Set.of("log");
    }

    /// Rates the start of a text: it is likely a log if its first line that is not blank starts an entry with a
    /// level and another entry with a level follows, and possibly one if only the first entry has a level.
    @Override
    public Match detect(final CharSequence head) {
        final var lines = head.toString().lines().limit(DETECT_LINES).toList();
        final var first = lines.stream().filter(line -> !line.isBlank()).findFirst();
        if (first.flatMap(LogLines::header).isEmpty()) {
            return Match.NONE;
        }
        final var withLevel = Entries.parse(String.join("\n", lines), Integer.MAX_VALUE).stream()
                .filter(entry -> entry.level().isPresent())
                .count();
        if (withLevel >= 2) {
            return Match.LIKELY;
        }
        return withLevel == 1 ? Match.POSSIBLE : Match.NONE;
    }

    @Override
    public Optional<Highlighter> highlighter() {
        return Optional.of(new LogHighlighter());
    }

    @Override
    public Optional<Outliner> outliner() {
        return Optional.of(new LogOutliner());
    }

    @Override
    public List<LanguageCommand> commands() {
        return List.of(
                new LanguageCommand("keep-warnings", Texts.get("command.keepWarnings"), LogCommands::keepWarnings),
                new LanguageCommand("copy-entry", Texts.get("command.copyEntry"), LogCommands::copyEntry));
    }
}
