package name.ulbricht.albedo.lang.log;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.Test;

final class EntriesTest {

    private static final String LOG = """
            started by hand
            10:15:30.123 [main] INFO  com.example.App - Started
            10:15:31.001 [main] ERROR com.example.App - Failed
            java.lang.IllegalStateException: broken
            \tat com.example.App.run(App.java:12)

            10:15:32.000 [main] WARN  com.example.App - Retrying
            """;

    @Test
    void anEntryTakesTheLinesBelowItsHeader() {
        final var entries = Entries.parse(LOG, Integer.MAX_VALUE);
        assertEquals(3, entries.size(), "the line before the first header belongs to no entry");
        final var error = entries.get(1);
        assertEquals(LOG.indexOf("10:15:31"), error.start());
        assertEquals(LOG.indexOf("(App.java:12)") + "(App.java:12)".length(), error.end(),
                "the blank line after the stack trace does not count");
        assertEquals(List.of(Optional.of(Level.INFO), Optional.of(Level.ERROR), Optional.of(Level.WARNING)),
                entries.stream().map(Entries.Entry::level).toList());
        assertEquals(List.of("Started", "Failed", "Retrying"),
                entries.stream().map(Entries.Entry::message).toList());
        assertEquals("10:15:32.000", entries.get(2).timestamp());
    }

    @Test
    void javaUtilLoggingTakesTheLevelFromTheSecondLine() {
        final var text = "Dec 14, 2026 10:15:30 AM com.example.App main\nSEVERE: Disk full\n"
                + "Dec 14, 2026 10:15:31 AM com.example.App main\nINFO: Done\n";
        final var entries = Entries.parse(text, Integer.MAX_VALUE);
        assertEquals(2, entries.size());
        assertEquals(new Entries.Entry(0, text.indexOf("full") + 4, "Dec 14, 2026 10:15:30 AM",
                Optional.of(Level.ERROR), "Disk full"), entries.getFirst());
    }

    @Test
    void onlyTheFirstLineOfJavaUtilLoggingTakesTheNextLevel() {
        final var text = "Dec  4 10:15:30 host app: started\nERROR boom\n";
        final var entries = Entries.parse(text, Integer.MAX_VALUE);
        assertEquals(List.of(Optional.empty(), Optional.of(Level.ERROR)),
                entries.stream().map(Entries.Entry::level).toList());
    }

    @Test
    void theLimitStopsTheSearch() {
        assertEquals(1, Entries.parse(LOG, 1).size());
    }

    @Test
    void anActionStopsTheSearch() {
        final var seen = new ArrayList<Entries.Entry>();
        Entries.forEach(LOG, entry -> seen.add(entry) && seen.size() < 2);
        assertEquals(Entries.parse(LOG, 2), seen);
    }

    @Test
    void aPositionOrARangeTouchesEntries() {
        final var entries = Entries.parse(LOG, Integer.MAX_VALUE);
        final var inTrace = LOG.indexOf("\tat");
        assertEquals(List.of(entries.get(1)), Entries.touching(LOG, inTrace, inTrace));
        assertEquals(List.of(), Entries.touching(LOG, 2, 2));
        assertEquals(entries.subList(0, 2), Entries.touching(LOG, LOG.indexOf("Started"), LOG.indexOf("Failed")));
    }
}
