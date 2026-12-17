package name.ulbricht.albedo.core.edit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Duration;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CountDownLatch;
import java.util.function.Function;
import java.util.regex.Pattern;

import name.ulbricht.albedo.core.edit.Search.Match;
import name.ulbricht.albedo.core.edit.Search.Query;
import name.ulbricht.albedo.core.task.TaskService;

import org.junit.jupiter.api.Test;

final class SearchTest {

    private static final List<String> LINES = List.of("one Two three", "two", "network two");

    @Test
    void findsForwardAndBackAndGoesRound() {
        final var pattern = new Query("two", false, false, false).pattern().orElseThrow();
        assertEquals(Optional.of(new Match(0, 4, 7)), Search.find(LINES, pattern, 0, 0, true));
        assertEquals(Optional.of(new Match(1, 0, 3)), Search.find(LINES, pattern, 0, 5, true));
        assertEquals(Optional.of(new Match(2, 2, 5)), Search.find(LINES, pattern, 2, 0, true), "inside network");
        assertEquals(Optional.of(new Match(0, 4, 7)), Search.find(LINES, pattern, 2, 9, true), "round to the start");
        assertEquals(Optional.of(new Match(2, 8, 11)), Search.find(LINES, pattern, 0, 4, false), "round to the end");
        assertEquals(Optional.of(new Match(2, 2, 5)), Search.find(LINES, pattern, 2, 8, false));
    }

    @Test
    void caseWholeWordsAndRegularExpressions() {
        final var cased = new Query("two", true, false, false).pattern().orElseThrow();
        assertEquals(Optional.of(new Match(1, 0, 3)), Search.find(LINES, cased, 0, 0, true));
        final var word = new Query("two", false, true, false).pattern().orElseThrow();
        assertEquals(List.of(new Match(0, 4, 7), new Match(1, 0, 3), new Match(2, 8, 11)), Search.all(LINES, word),
                "not in network");
        final var regex = new Query("t[a-z]+e+", false, false, true).pattern().orElseThrow();
        assertEquals(Optional.of(new Match(0, 8, 13)), Search.find(LINES, regex, 0, 0, true));
        assertTrue(new Query("(", false, false, true).isInvalid());
        assertFalse(new Query("(", false, false, false).isInvalid());
        assertTrue(new Query("", false, false, true).pattern().isEmpty());
    }

    @Test
    void emptyMatchesAreNoMatches() {
        final var empty = new Query("x*", false, false, true).pattern().orElseThrow();
        assertEquals(Optional.empty(), Search.find(LINES, empty, 0, 0, true));
        assertEquals(List.of(), Search.all(LINES, empty));
    }

    @Test
    void aSearchWithinALineStopsWhenItsWorkShouldStop() {
        // the expression tries every way to split the line before it fails
        final var slow = new Query("(x+x+)+\\1y", true, false, true);
        final var line = "x".repeat(40);
        final List<Function<Pattern, Object>> searches = List.of(
                pattern -> Search.all(List.of(line), pattern),
                pattern -> Search.find(List.of(line), pattern, 0, 0, true),
                pattern -> Search.find(List.of(line), pattern, 0, 5, false),
                pattern -> Search.replaceAll(line, slow, pattern, ""));
        assertTimeoutPreemptively(Duration.ofSeconds(20), () -> {
            final var tasks = new TaskService();
            final var started = new CountDownLatch(searches.size());
            final var results = searches.stream().map(search -> tasks.submit(() -> {
                started.countDown();
                return search.apply(slow.pattern().orElseThrow());
            })).toList();
            started.await();
            // time to get into the line
            Thread.sleep(200);
            tasks.close();
            for (final var result : results) {
                assertTrue(result.isCancelled());
            }
        });
    }

    @Test
    void findsEveryMatchInTheOrderOfTheText() {
        final var pattern = new Query("two", false, false, false).pattern().orElseThrow();
        assertEquals(List.of(new Match(0, 4, 7), new Match(1, 0, 3), new Match(2, 2, 5), new Match(2, 8, 11)),
                Search.all(LINES, pattern));
        assertEquals(List.of(new Match(0, 4, 7), new Match(1, 0, 3), new Match(2, 2, 5)),
                Search.all(LINES, pattern, 3), "no more than asked for");
        assertEquals(List.of(), Search.all(LINES, new Query("x*", false, false, true).pattern().orElseThrow()));
    }

    @Test
    void replacesOneOrAll() {
        final var literal = new Query("$t", false, false, false);
        final var pattern = literal.pattern().orElseThrow();
        assertEquals("$1", Search.replacement(literal, pattern, "a $t b", new Match(0, 2, 4), "$1"));
        final var regex = new Query("(\\w+)=(\\w+)", false, false, true);
        final var groups = regex.pattern().orElseThrow();
        assertEquals("b=a", Search.replacement(regex, groups, "x a=b", new Match(0, 2, 5), "$2=$1"));
        final var replaced = Search.replaceAll("a=b\nc=d e=f\n", regex, groups, "$2:$1");
        assertEquals("b:a\nd:c f:e\n", replaced.text());
        assertEquals(3, replaced.count());
    }

    @Test
    void aReplacementMayOnlyReferToGroupsThePatternHas() {
        final var pattern = Pattern.compile("(?<key>\\w+)=(\\w+)");
        for (final var valid : List.of("", "x", "$1$2", "$0", "${key}", "\\$1", "a\\\\b")) {
            assertTrue(Search.isValidReplacement(pattern, valid), valid);
        }
        for (final var invalid : List.of("$3", "$", "$x", "${other}", "${key", "x\\")) {
            assertFalse(Search.isValidReplacement(pattern, invalid), invalid);
        }
    }
}
