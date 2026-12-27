package name.ulbricht.albedo.core.diff;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.OptionalInt;
import java.util.function.IntPredicate;

import name.ulbricht.albedo.core.task.TaskService;

/// Finds the blocks in which two texts differ, with the fewest lines (or characters) removed and added: the
/// algorithm of Eugene W. Myers ("An O(ND) Difference Algorithm and Its Variations", 1986) in its variant with
/// linear space, which splits the texts at the middle of a shortest edit script and continues on both halves.
///
/// The work grows with the size of the texts times the number of differences. When two texts differ so much that
/// a part would need more than [#LIMIT] steps, that part is given as one block: correct, only not the smallest. The
/// methods may be called on any thread and should be called in the background; inside a task they stop when the
/// task is cancelled.
public final class Diff {

    /// How many steps the search for the middle of one part takes at most before the part becomes one block.
    public static final int LIMIT = 5000;

    /// How many characters each side may have for [#chars(CharSequence, CharSequence)] to look closer than the
    /// whole range.
    public static final int MAX_CHARS = 10_000;

    private final int[] a;
    private final int[] b;
    private final boolean[] removed;
    private final boolean[] added;
    private final int limit;

    private Diff(final int[] a, final int[] b, final int limit) {
        this.a = a;
        this.b = b;
        this.removed = new boolean[a.length];
        this.added = new boolean[b.length];
        this.limit = limit;
    }

    /// Finds the lines in which two texts differ.
    ///
    /// @param old the lines of the old text
    /// @param updated the lines of the new text
    /// @return the blocks, in the order of the texts; empty if the lines are equal
    /// @throws java.util.concurrent.CancellationException if the task that calls it was cancelled
    public static List<Hunk> lines(final List<String> old, final List<String> updated) {
        // equal lines get the same number, so the search compares numbers only
        final var ids = new HashMap<String, Integer>();
        final var a = new int[old.size()];
        for (var i = 0; i < a.length; i++) {
            a[i] = ids.computeIfAbsent(old.get(i), _ -> ids.size());
        }
        final var b = new int[updated.size()];
        for (var i = 0; i < b.length; i++) {
            b[i] = ids.computeIfAbsent(updated.get(i), _ -> ids.size());
        }
        return of(a, b, LIMIT);
    }

    /// Finds the characters in which two texts differ; texts longer than [#MAX_CHARS] are one block. A block never
    /// splits a surrogate pair.
    ///
    /// @param old the old text
    /// @param updated the new text
    /// @return the blocks, in the order of the texts; empty if the texts are equal
    /// @throws java.util.concurrent.CancellationException if the task that calls it was cancelled
    public static List<Hunk> chars(final CharSequence old, final CharSequence updated) {
        if (old.length() > MAX_CHARS || updated.length() > MAX_CHARS) {
            return old.toString().contentEquals(updated) ? List.of()
                    : List.of(new Hunk(0, old.length(), 0, updated.length()));
        }
        return whole(old, updated, of(old.chars().toArray(), updated.chars().toArray(), LIMIT));
    }

    // widens the blocks that would split a surrogate pair, so that a block always covers whole characters; the
    // characters next to a block are the same on both sides, so both sides widen together
    private static List<Hunk> whole(final CharSequence old, final CharSequence updated, final List<Hunk> hunks) {
        final var result = new ArrayList<Hunk>(hunks.size());
        for (final var hunk : hunks) {
            var oldStart = hunk.oldStart();
            var oldEnd = hunk.oldEnd();
            var newStart = hunk.newStart();
            var newEnd = hunk.newEnd();
            if (splits(old, oldEnd) || splits(updated, newEnd)) {
                oldEnd++;
                newEnd++;
            }
            if (splits(old, oldStart) || splits(updated, newStart)) {
                oldStart--;
                newStart--;
            }
            if (!result.isEmpty() && result.getLast().oldEnd() >= oldStart) {
                final var last = result.removeLast();
                oldStart = last.oldStart();
                newStart = last.newStart();
            }
            result.add(new Hunk(oldStart, oldEnd, newStart, newEnd));
        }
        return List.copyOf(result);
    }

    // tells whether a boundary lies between the two halves of a surrogate pair
    private static boolean splits(final CharSequence text, final int boundary) {
        return boundary > 0 && boundary < text.length() && Character.isHighSurrogate(text.charAt(boundary - 1))
                && Character.isLowSurrogate(text.charAt(boundary));
    }

    /// Finds the elements in which two sequences differ.
    ///
    /// @param a the old elements
    /// @param b the new elements
    /// @param limit how many steps the search for the middle of one part takes at most
    /// @return the blocks
    static List<Hunk> of(final int[] a, final int[] b, final int limit) {
        final var diff = new Diff(a, b, limit);
        diff.compare(0, a.length, 0, b.length);
        return diff.hunks();
    }

    // marks what the shortest edit script removes from a[aStart..aEnd) and adds from b[bStart..bEnd)
    private void compare(final int aStart, final int aEnd, final int bStart, final int bEnd) {
        var aLow = aStart;
        var bLow = bStart;
        var aHigh = aEnd;
        var bHigh = bEnd;
        while (aLow < aHigh && bLow < bHigh && this.a[aLow] == this.b[bLow]) {
            aLow++;
            bLow++;
        }
        while (aLow < aHigh && bLow < bHigh && this.a[aHigh - 1] == this.b[bHigh - 1]) {
            aHigh--;
            bHigh--;
        }
        if (aLow == aHigh || bLow == bHigh) {
            mark(aLow, aHigh, bLow, bHigh);
            return;
        }
        final var middle = middle(aLow, aHigh, bLow, bHigh);
        if (middle == null) {
            mark(aLow, aHigh, bLow, bHigh);
            return;
        }
        compare(aLow, middle[0], bLow, middle[1]);
        compare(middle[0], aHigh, middle[1], bHigh);
    }

    private void mark(final int aLow, final int aHigh, final int bLow, final int bHigh) {
        for (var i = aLow; i < aHigh; i++) {
            this.removed[i] = true;
        }
        for (var i = bLow; i < bHigh; i++) {
            this.added[i] = true;
        }
    }

    // Searches forwards from the start and backwards from the end at the same time, one difference more in each
    // round, until the two paths overlap; the point where they meet splits the part into two parts with half the
    // differences each. Returns the point {x, y}, or null if the part needs more than the limit of rounds.
    private int[] middle(final int aLow, final int aHigh, final int bLow, final int bHigh) {
        final var n = aHigh - aLow;
        final var m = bHigh - bLow;
        final var maxD = (n + m + 1) / 2;
        final var forward = new Paths(aLow, bLow, 1, n, m);
        final var backward = new Paths(aHigh - 1, bHigh - 1, -1, n, m);
        // with an odd delta the forward path finds the overlap, with an even one the backward path
        final var delta = n - m;
        final var odd = (delta & 1) != 0;
        final var rounds = Math.min(maxD, this.limit);
        for (var d = 0; d < rounds; d++) {
            TaskService.checkCancelled();
            final var ahead = forward.extend(d, k -> odd && forward.meets(backward, k));
            if (ahead.isPresent()) {
                return forward.end(ahead.getAsInt());
            }
            final var back = backward.extend(d, k -> !odd && backward.meets(forward, k));
            if (back.isPresent()) {
                return forward.end(delta - back.getAsInt());
            }
        }
        return null;
    }

    /// The furthest paths from one corner of a part, with a number of differences that grows by one in each round.
    /// Seen from the corner, a path is at x elements of a and y elements of b, on the diagonal k = x - y.
    private final class Paths {

        private final int aCorner;
        private final int bCorner;
        // 1 from the start of the part, -1 from its end
        private final int direction;
        private final int n;
        private final int m;
        // the furthest x on diagonal k is at the index offset + k; -1 for a diagonal without a path
        private final int[] furthest;
        private final int offset;
        // how many diagonals at both ends have left the part
        private int leftLow;
        private int leftHigh;

        Paths(final int aCorner, final int bCorner, final int direction, final int n, final int m) {
            this.aCorner = aCorner;
            this.bCorner = bCorner;
            this.direction = direction;
            this.n = n;
            this.m = m;
            this.offset = (n + m + 1) / 2;
            this.furthest = new int[2 * this.offset + 2];
            Arrays.fill(this.furthest, -1);
            this.furthest[this.offset + 1] = 0;
        }

        // extends the paths to those with d differences, up to the first diagonal that passes the test
        OptionalInt extend(final int d, final IntPredicate found) {
            for (var k = -d + this.leftLow; k <= d - this.leftHigh; k += 2) {
                final var x = follow(k, step(d, k));
                this.furthest[this.offset + k] = x;
                if (x > this.n) {
                    this.leftHigh += 2;
                } else if (x - k > this.m) {
                    this.leftLow += 2;
                } else if (found.test(k)) {
                    return OptionalInt.of(k);
                }
            }
            return OptionalInt.empty();
        }

        // makes difference d: an element of b from the diagonal above, or one of a from the diagonal below
        private int step(final int d, final int k) {
            final var below = this.offset + k - 1;
            final var above = this.offset + k + 1;
            if (k == -d || k != d && this.furthest[below] < this.furthest[above]) {
                return this.furthest[above];
            }
            return this.furthest[below] + 1;
        }

        // goes on along a diagonal as long as the elements are equal
        private int follow(final int k, final int from) {
            var x = from;
            while (x < this.n && x - k < this.m && Diff.this.a[this.aCorner + this.direction * x]
                    == Diff.this.b[this.bCorner + this.direction * (x - k)]) {
                x++;
            }
            return x;
        }

        // whether the path on a diagonal overlaps the one from the opposite corner on the same diagonal
        boolean meets(final Paths opposite, final int k) {
            final var other = this.offset + this.n - this.m - k;
            return other >= 0 && other < opposite.furthest.length && opposite.furthest[other] != -1
                    && this.furthest[this.offset + k] + opposite.furthest[other] >= this.n;
        }

        // the point {x, y} in both sequences where the path on a diagonal ends, for paths from the start
        int[] end(final int k) {
            final var x = this.furthest[this.offset + k];
            return new int[] {this.aCorner + x, this.bCorner + x - k};
        }
    }

    // joins the marked elements into blocks
    private List<Hunk> hunks() {
        final var hunks = new ArrayList<Hunk>();
        var i = 0;
        var j = 0;
        while (i < this.a.length || j < this.b.length) {
            if (i < this.a.length && j < this.b.length && !this.removed[i] && !this.added[j]) {
                i++;
                j++;
                continue;
            }
            final var oldStart = i;
            final var newStart = j;
            while (i < this.a.length && this.removed[i] || j < this.b.length && this.added[j]) {
                while (i < this.a.length && this.removed[i]) {
                    i++;
                }
                while (j < this.b.length && this.added[j]) {
                    j++;
                }
            }
            hunks.add(new Hunk(oldStart, i, newStart, j));
        }
        return List.copyOf(hunks);
    }
}
