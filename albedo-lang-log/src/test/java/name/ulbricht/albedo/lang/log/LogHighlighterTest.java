package name.ulbricht.albedo.lang.log;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;

import org.junit.jupiter.api.Test;

final class LogHighlighterTest {

    private final LogHighlighter highlighter = new LogHighlighter();

    @Test
    void logbackColoursTimeThreadLevelAndLogger() {
        assertEquals(List.of("NUMBER 10:15:30.123", "PUNCTUATION [", "ATTRIBUTE main", "PUNCTUATION ]",
                "KEYWORD INFO", "NAME com.example.App", "PUNCTUATION -", "STRING \"albedo\""),
                tokens("10:15:30.123 [main] INFO  com.example.App - Started \"albedo\" in 2 s"));
    }

    @Test
    void log4jEndsThePrefixAtTheColonOfTheLogger() {
        assertEquals(List.of("NUMBER 2026-12-14 10:15:30,123", "ERROR ERROR", "PUNCTUATION [", "ATTRIBUTE main",
                "PUNCTUATION ]", "NAME com.example.App", "PUNCTUATION :"),
                tokens("2026-12-14 10:15:30,123 ERROR [main] com.example.App: Connection refused"));
    }

    @Test
    void springBootHasAProcessNumberAndAPaddedLogger() {
        assertEquals(List.of("NUMBER 2026-12-14T10:15:30.123+01:00", "WARNING WARN", "NUMBER 1234",
                "PUNCTUATION ---", "PUNCTUATION [", "ATTRIBUTE main", "PUNCTUATION ]", "NAME c.e.App",
                "PUNCTUATION :"),
                tokens("2026-12-14T10:15:30.123+01:00  WARN 1234 --- [main] c.e.App   : Slow start"));
    }

    @Test
    void pythonNamesTheLoggerBeforeTheLevel() {
        assertEquals(List.of("NUMBER 2026-12-14 10:15:30,123", "PUNCTUATION -", "NAME root", "PUNCTUATION -",
                "COMMENT DEBUG", "PUNCTUATION -"),
                tokens("2026-12-14 10:15:30,123 - root - DEBUG - cache warmed"));
    }

    @Test
    void javaUtilLoggingWritesTwoLines() {
        assertEquals(List.of("NUMBER Dec 14, 2026 10:15:30 AM", "NAME com.example.App", "NAME main"),
                tokens("Dec 14, 2026 10:15:30 AM com.example.App main"));
        assertEquals(List.of("ERROR SEVERE", "PUNCTUATION :"), tokens("SEVERE: Disk full"));
    }

    @Test
    void aTimeWithoutMarkerLeavesTheLoggerAlone() {
        // "com." must not be taken for a marker such as "AM"
        assertEquals(List.of("NUMBER Dec 14, 2026 10:15:30", "NAME com.example.App", "NAME main"),
                tokens("Dec 14, 2026 10:15:30 com.example.App main"));
    }

    @Test
    void sectionsAndLinksInBracketsAreNoLevels() {
        assertEquals(List.of(), tokens("[config]"));
        assertEquals(List.of(), tokens("[debug] "));
        assertEquals(List.of(), tokens("[Info](https://example.com)"));
        assertEquals(List.of(), tokens("[info] lower case needs a time stamp"));
    }

    @Test
    void syslogNamesTheHostAndTheProgram() {
        assertEquals(List.of("NUMBER Dec  4 10:15:30", "NAME myhost", "NAME sshd", "PUNCTUATION [", "NUMBER 812",
                "PUNCTUATION ]", "PUNCTUATION :"),
                tokens("Dec  4 10:15:30 myhost sshd[812]: Accepted publickey"));
    }

    @Test
    void levelsInBracketsMayBeInLowerCase() {
        assertEquals(List.of("NUMBER 2026/12/14 10:15:30", "PUNCTUATION [", "ERROR error", "PUNCTUATION ]"),
                tokens("2026/12/14 10:15:30 [error] 7#0: open() failed"));
        assertEquals(List.of("PUNCTUATION [", "WARNING WARNING", "PUNCTUATION ]"),
                tokens("[WARNING] Using platform encoding"));
    }

    @Test
    void aTimeStampInBracketsKeepsItsBrackets() {
        assertEquals(List.of("PUNCTUATION [", "NUMBER 2026-12-14 10:15:30", "PUNCTUATION ]", "KEYWORD INFO",
                "PUNCTUATION :"), tokens("[2026-12-14 10:15:30] INFO: ready"));
    }

    @Test
    void wordsOfAMessageAreNoNames() {
        // without a level and without a separator, only the time stamp is sure
        assertEquals(List.of("NUMBER 10:15:30"), tokens("10:15:30 Starting the server now"));
        assertEquals(List.of("NUMBER 10:15:30", "KEYWORD INFO"),
                tokens("10:15:30 INFO a b c d e f g h i j k l m n"));
    }

    @Test
    void stackTracesAreCommentsWithTheExceptionsAsErrors() {
        assertEquals(List.of("ERROR java.lang.IllegalStateException"),
                tokens("java.lang.IllegalStateException: broken"));
        assertEquals(List.of("COMMENT at com.example.App.run(App.java:12)"),
                tokens("\tat com.example.App.run(App.java:12)"));
        assertEquals(List.of("KEYWORD Caused by", "PUNCTUATION :", "ERROR java.io.IOException"),
                tokens("Caused by: java.io.IOException: closed"));
        assertEquals(List.of("COMMENT ... 3 more"), tokens("\t... 3 more"));
        assertEquals(List.of(), tokens("  a second line of a message"));
    }

    @Test
    void aLineDoesNotDependOnTheLinesAbove() {
        final var result = this.highlighter.highlight("\tat x.Y.z(Y.java:1)", this.highlighter.initialState());
        assertEquals(this.highlighter.initialState(), result.next());
    }

    private List<String> tokens(final String line) {
        final var tokens = this.highlighter.highlight(line, this.highlighter.initialState()).tokens();
        return tokens.stream().map(token -> token.type().name() + " "
                + line.substring(token.start(), token.end())).toList();
    }
}
