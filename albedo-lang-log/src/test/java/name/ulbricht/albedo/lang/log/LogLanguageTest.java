package name.ulbricht.albedo.lang.log;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.ResourceBundle;
import java.util.Set;

import name.ulbricht.albedo.spi.EditingRules;
import name.ulbricht.albedo.spi.Language;
import name.ulbricht.albedo.spi.LanguageCommand;
import name.ulbricht.albedo.spi.Match;

import org.junit.jupiter.api.Test;

final class LogLanguageTest {

    private final LogLanguage language = new LogLanguage();

    @Test
    void isProvidedAsService() {
        final var provides = LogLanguage.class.getModule().getDescriptor().provides();
        assertEquals(1, provides.size());
        final var service = provides.iterator().next();
        assertEquals(Language.class.getName(), service.service());
        assertEquals(List.of(LogLanguage.class.getName()), service.providers());
    }

    @Test
    void claimsItsExtension() {
        assertEquals("log", this.language.id());
        assertEquals(Set.of("log"), this.language.extensions());
    }

    @Test
    void entriesWithLevelsAreLikely() {
        assertEquals(Match.LIKELY, this.language.detect(
                "\n10:15:30.123 [main] INFO  App - a\n10:15:31.000 [main] WARN  App - b\n"));
        assertEquals(Match.LIKELY, this.language.detect(
                "2026-12-14 10:15:30,123 INFO [main] App: a\n2026-12-14 10:15:30,124 ERROR [main] App: b\n"));
        assertEquals(Match.LIKELY, this.language.detect(
                "Dec 14, 2026 10:15:30 AM A main\nINFO: a\nDec 14, 2026 10:15:31 AM A main\nSEVERE: b\n"));
        assertEquals(Match.LIKELY, this.language.detect("[INFO] Scanning\n[WARNING] Old plugin\n"));
        assertEquals(Match.LIKELY, this.language.detect("[INFO ] Scanning\n[WARN ] Old plugin\n"));
        assertEquals(Match.LIKELY, this.language.detect("INFO:root:started\nERROR:app.db:failed\n"));
        assertEquals(Match.LIKELY, this.language.detect("Dez. 14, 2026 10:15:30 AM A main\nINFORMATION: a\n"
                + "Dez. 14, 2026 10:15:31 AM A main\nAM FEINSTEN: b\n"));
    }

    @Test
    void oneEntryWithALevelIsPossible() {
        assertEquals(Match.POSSIBLE, this.language.detect("10:15:30 ERROR boom\n\tat x.Y.z(Y.java:1)\n"));
        assertEquals(Match.POSSIBLE, this.language.detect("Dec  4 10:15:30 host app: a\nDec  4 10:15:31 WARN b\n"));
    }

    @Test
    void otherTextsAreNoLogs() {
        assertEquals(Match.NONE, this.language.detect(""));
        assertEquals(Match.NONE, this.language.detect("key = value\n"));
        assertEquals(Match.NONE, this.language.detect("{\"time\": \"10:15:30\"}"));
        assertEquals(Match.NONE, this.language.detect("Some text\n10:15:30 INFO later\n"));
        assertEquals(Match.NONE, this.language.detect("10:15:30 started\n10:15:31 stopped\n"));
        assertEquals(Match.NONE, this.language.detect("[config]\nname = x\n[debug]\nlevel = 1\n"));
        assertEquals(Match.NONE, this.language.detect("[Info](https://example.com)\n[Warning](#warning)\n"));
    }

    @Test
    void bringsItsFeatures() {
        assertTrue(this.language.highlighter().isPresent());
        assertTrue(this.language.outliner().isPresent());
        assertEquals(Optional.empty(), this.language.validator());
        assertEquals(Optional.empty(), this.language.formatter());
        assertEquals(EditingRules.NONE, this.language.editingRules());
        assertEquals(StandardCharsets.UTF_8, this.language.defaultCharset());
        assertEquals(List.of("keep-warnings", "copy-entry"),
                this.language.commands().stream().map(LanguageCommand::id).toList());
    }

    @Test
    void textsExistInEnglishAndGerman() {
        final var english = ResourceBundle.getBundle("name.ulbricht.albedo.lang.log.messages", Locale.ROOT);
        final var german = ResourceBundle.getBundle("name.ulbricht.albedo.lang.log.messages", Locale.GERMAN);
        assertEquals(english.keySet(), german.keySet());
        assertEquals("Das Log enthält keine Warnung und keinen Fehler", german.getString("command.noWarnings"));
    }
}
