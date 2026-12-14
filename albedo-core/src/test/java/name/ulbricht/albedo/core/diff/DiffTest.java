package name.ulbricht.albedo.core.diff;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Random;
import java.util.concurrent.CancellationException;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.stream.IntStream;

import name.ulbricht.albedo.core.task.TaskService;

import org.junit.jupiter.api.Test;

final class DiffTest {

    @Test
    void equalAndEmptyTextsHaveNoBlocks() {
        assertEquals(List.of(), Diff.lines(List.of(), List.of()));
        assertEquals(List.of(), Diff.lines(List.of("a", "b"), List.of("a", "b")));
        assertEquals(List.of(), Diff.chars("same", "same"));
    }

    @Test
    void insertionsDeletionsAndReplacements() {
        assertEquals(List.of(new Hunk(0, 0, 0, 2)), Diff.lines(List.of(), List.of("a", "b")));
        assertEquals(List.of(new Hunk(0, 2, 0, 0)), Diff.lines(List.of("a", "b"), List.of()));
        assertEquals(List.of(new Hunk(1, 1, 1, 2)), Diff.lines(List.of("a", "c"), List.of("a", "b", "c")));
        assertEquals(List.of(new Hunk(1, 2, 1, 1)), Diff.lines(List.of("a", "b", "c"), List.of("a", "c")));
        assertEquals(List.of(new Hunk(1, 2, 1, 2)), Diff.lines(List.of("a", "b", "c"), List.of("a", "x", "c")));
        assertEquals(List.of(new Hunk(0, 1, 0, 1), new Hunk(2, 2, 2, 3)),
                Diff.lines(List.of("a", "b"), List.of("x", "b", "c")));
        assertTrue(new Hunk(1, 1, 1, 2).isInsertion());
        assertTrue(new Hunk(1, 2, 1, 1).isDeletion());
        assertThrows(IllegalArgumentException.class, () -> new Hunk(1, 1, 2, 2));
    }

    @Test
    void theExampleOfMyersNeedsFiveSteps() {
        final var hunks = Diff.chars("ABCABBA", "CBABAC");
        assertEquals(5, size(hunks));
        assertApplies("ABCABBA".chars().toArray(), "CBABAC".chars().toArray(), hunks);
    }

    @Test
    void randomTextsGetTheFewestChanges() {
        final var random = new Random(27);
        for (var round = 0; round < 500; round++) {
            final var a = random.ints(random.nextInt(30), 0, 4).toArray();
            final var b = random.ints(random.nextInt(30), 0, 4).toArray();
            final var hunks = Diff.of(a, b, Diff.LIMIT);
            assertApplies(a, b, hunks);
            assertEquals(a.length + b.length - 2 * commonLength(a, b), size(hunks),
                    () -> Arrays.toString(a) + " " + Arrays.toString(b));
        }
    }

    @Test
    void partsOverTheLimitBecomeOneBlock() {
        final var a = IntStream.range(0, 100).toArray();
        final var b = IntStream.range(100, 180).toArray();
        assertEquals(List.of(new Hunk(0, 100, 0, 80)), Diff.of(a, b, 3));
        final var random = new Random(5);
        final var c = random.ints(200, 0, 3).toArray();
        final var d = random.ints(200, 0, 3).toArray();
        assertApplies(c, d, Diff.of(c, d, 4));
    }

    @Test
    void longTextsAreComparedAsAWhole() {
        final var old = "a".repeat(Diff.MAX_CHARS + 1);
        assertEquals(List.of(new Hunk(0, old.length(), 0, 1)), Diff.chars(old, "b"));
        assertEquals(List.of(), Diff.chars(old, old));
        assertEquals(List.of(new Hunk(3, 3, 3, 4)), Diff.chars("value", "vallue"));
        // two characters outside the basic plane that share their first half differ as whole characters
        assertEquals(List.of(new Hunk(1, 3, 1, 3)), Diff.chars("a\uD83D\uDE00b", "a\uD83D\uDE01b"));
        assertEquals(List.of(new Hunk(1, 1, 1, 3)), Diff.chars("ab", "a\uD83D\uDE01b"));
    }

    @Test
    void largeTextsWithFewChangesAreQuick() {
        final var old = new ArrayList<String>();
        for (var i = 0; i < 200_000; i++) {
            old.add("line " + i);
        }
        final var updated = new ArrayList<>(old);
        updated.set(10, "changed");
        updated.remove(100_000);
        updated.add(150_000, "inserted");
        final var hunks = assertTimeoutPreemptively(Duration.ofSeconds(10), () -> Diff.lines(old, updated));
        assertEquals(List.of(new Hunk(10, 11, 10, 11), new Hunk(100_000, 100_001, 100_000, 100_000),
                new Hunk(150_001, 150_001, 150_000, 150_001)), hunks);
    }

    @Test
    void stopsWhenItsTaskIsCancelled() throws Exception {
        try (var tasks = new TaskService()) {
            final var started = new CountDownLatch(1);
            final var cancelled = new AtomicBoolean();
            final var task = tasks.run("Comparing", () -> {
                started.countDown();
                while (!cancelled.get()) {
                    Thread.onSpinWait();
                }
                return Diff.lines(List.of("a", "b"), List.of("b", "c"));
            });
            started.await(5, TimeUnit.SECONDS);
            task.cancel();
            cancelled.set(true);
            assertThrows(CancellationException.class, () -> task.result().get(5, TimeUnit.SECONDS));
        }
    }

    private static int size(final List<Hunk> hunks) {
        return hunks.stream().mapToInt(hunk -> hunk.oldEnd() - hunk.oldStart() + hunk.newEnd() - hunk.newStart())
                .sum();
    }

    // the parts between the blocks are equal, and the blocks in order cover both sequences
    private static void assertApplies(final int[] a, final int[] b, final List<Hunk> hunks) {
        var i = 0;
        var j = 0;
        for (final var hunk : hunks) {
            assertEquals(hunk.oldStart() - i, hunk.newStart() - j, "same distance to the last block");
            while (i < hunk.oldStart()) {
                assertEquals(a[i++], b[j++]);
            }
            i = hunk.oldEnd();
            j = hunk.newEnd();
        }
        assertEquals(a.length - i, b.length - j);
        while (i < a.length) {
            assertEquals(a[i++], b[j++]);
        }
    }

    private static int commonLength(final int[] a, final int[] b) {
        final var lengths = new int[a.length + 1][b.length + 1];
        for (var i = a.length - 1; i >= 0; i--) {
            for (var j = b.length - 1; j >= 0; j--) {
                lengths[i][j] = a[i] == b[j] ? lengths[i + 1][j + 1] + 1
                        : Math.max(lengths[i + 1][j], lengths[i][j + 1]);
            }
        }
        return lengths[0][0];
    }
}
