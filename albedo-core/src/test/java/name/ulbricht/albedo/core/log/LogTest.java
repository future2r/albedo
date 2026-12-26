package name.ulbricht.albedo.core.log;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.Test;

import name.ulbricht.albedo.core.log.LogEntry.Level;

final class LogTest {

    private final ByteArrayOutputStream console = new ByteArrayOutputStream();
    private final Log log = new Log(() -> new PrintStream(this.console, true, StandardCharsets.UTF_8));

    @Test
    void entriesKeepWhatHappenedAndFailuresAlsoGoToTheConsole() {
        this.log.info("start", "Languages loaded: 3");
        this.log.error("plugin", "Failed", new IllegalStateException("broken"));
        this.log.warning("fonts", "Not listed", new IllegalStateException("none"));
        final var entries = this.log.entries();
        assertEquals(List.of(Level.INFO, Level.ERROR, Level.WARNING), entries.stream().map(LogEntry::level).toList());
        assertEquals("Failed: java.lang.IllegalStateException: broken", entries.get(1).message());
        assertTrue(entries.get(1).details().contains(LogTest.class.getName() + "."), "the stack trace");
        assertEquals("", entries.getFirst().details());
        assertEquals(List.of("Albedo: plugin: Failed: java.lang.IllegalStateException: broken",
                "Albedo: fonts: Not listed: java.lang.IllegalStateException: none"),
                this.console.toString(StandardCharsets.UTF_8).lines().toList());
    }

    @Test
    void aMessageIsOneLineAndTheDetailsKeepAllOfIt() {
        this.log.error("plugin", "Failed", new IllegalStateException("first\r\n  second\n\nthird\n"));
        final var entry = this.log.entries().getFirst();
        assertEquals("Failed: java.lang.IllegalStateException: first second third", entry.message());
        assertTrue(entry.details().contains("first\n  second\n\nthird\n"));
    }

    @Test
    void onlyTheNewestEntriesAreKept() {
        for (var i = 0; i < Log.MAX + 2; i++) {
            this.log.info("test", "entry " + i);
        }
        assertEquals(Log.MAX, this.log.entries().size());
        assertEquals("entry 2", this.log.entries().getFirst().message());
    }

    @Test
    void listenersHearOfEveryChange() {
        final var changes = new AtomicInteger();
        this.log.onChange(changes::incrementAndGet);
        this.log.info("test", "one");
        this.log.clear();
        assertEquals(2, changes.get());
        assertEquals(List.of(), this.log.entries());
    }
}
