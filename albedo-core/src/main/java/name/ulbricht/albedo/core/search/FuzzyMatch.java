package name.ulbricht.albedo.core.search;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/// Finds the characters of a query, in their order but not necessarily together, in the relative path of a file and
/// rates how well they fit, as the user types the name of a file to open.
///
/// The case of letters does not count. A character rates higher at the start of a word (at the start, after `/`,
/// `.`, `_`, `-` or a space, an upper case letter after a lower case one, or a digit after a character that is no
/// digit) and right after the character before; a gap costs a little, and an upper case letter of the query that is
/// found as it is rates a little higher. A query is looked for in the name of the file first; only if it is not found
/// there, in the whole path, which rates far lower. A query with `/` or `\` is always looked for in the whole path.
public final class FuzzyMatch {

    /// How much more a match in the name of the file counts than one in the whole path.
    static final int NAME = 1000;

    private static final int CHARACTER = 16;
    private static final int WORD_START = 24;
    private static final int NAME_START = 16;
    private static final int NEXT = 20;
    private static final int CASE = 2;
    private static final int GAP = 1;
    private static final int NONE = Integer.MIN_VALUE / 2;
    // the longest path that is rated character by character; a longer one is taken with the first fit
    private static final int LONGEST = 1024;

    private FuzzyMatch() {
    }

    /// Looks for a query in the relative path of a file.
    ///
    /// @param query what the user typed; white space in it is left out
    /// @param path the path relative to the opened folder, with `/` as separator
    /// @return how well it fits and where its characters are, empty if not every character is found
    public static Optional<Match> match(final String query, final String path) {
        final var wanted = query.replaceAll("\\s+", "").replace('\\', '/');
        if (wanted.isEmpty()) {
            return Optional.of(new Match(0, List.of()));
        }
        final var nameStart = path.lastIndexOf('/') + 1;
        if (wanted.indexOf('/') < 0) {
            final var inName = rate(wanted, path, nameStart, nameStart);
            if (inName.isPresent()) {
                return Optional.of(new Match(inName.get().score() + NAME, inName.get().positions()));
            }
        }
        return rate(wanted, path, 0, nameStart);
    }

    /// Rates the best fit of the query in the path from a start on.
    private static Optional<Match> rate(final String query, final String path, final int from, final int nameStart) {
        if (!contains(query, path, from)) {
            return Optional.empty();
        }
        return Optional.of(path.length() - from > LONGEST ? firstFit(query, path, from, nameStart)
                : new Ratings(query, path, from, nameStart).best());
    }

    /// The ratings of every place of every character of the query, filled character by character.
    private static final class Ratings {

        private final String query;
        private final String path;
        private final int from;
        private final int nameStart;
        // score[i][j]: the best rating of the first i + 1 characters of the query with the last one at from + j
        private final int[][] score;
        // previous[i][j]: where the character before is in that fit
        private final int[][] previous;

        Ratings(final String query, final String path, final int from, final int nameStart) {
            this.query = query;
            this.path = path;
            this.from = from;
            this.nameStart = nameStart;
            this.score = new int[query.length()][path.length() - from];
            this.previous = new int[query.length()][path.length() - from];
        }

        /// Returns the best fit of the whole query, which must be in the path.
        Match best() {
            rateFirst();
            for (var i = 1; i < this.query.length(); i++) {
                rateNext(i);
            }
            final var last = this.query.length() - 1;
            var end = 0;
            for (var j = 1; j < this.score[last].length; j++) {
                if (this.score[last][j] > this.score[last][end]) {
                    end = j;
                }
            }
            final var positions = new int[this.query.length()];
            for (int i = last, j = end; i >= 0; i--) {
                positions[i] = this.from + j;
                j = this.previous[i][j];
            }
            return new Match(this.score[last][end], list(positions));
        }

        private void rateFirst() {
            for (var j = 0; j < this.score[0].length; j++) {
                this.score[0][j] = fits(0, j) ? own(0, j) - GAP * Math.min(j, CHARACTER) : NONE;
            }
        }

        private void rateNext(final int i) {
            final var before = this.score[i - 1];
            // the best before[k] + GAP * k over the k up to j - 2, for a fit after a gap
            var best = NONE;
            var bestAt = -1;
            for (var j = 0; j < before.length; j++) {
                if (j >= 2 && before[j - 2] != NONE && before[j - 2] + GAP * (j - 2) > best) {
                    best = before[j - 2] + GAP * (j - 2);
                    bestAt = j - 2;
                }
                this.score[i][j] = NONE;
                if (!fits(i, j)) {
                    continue;
                }
                final var own = own(i, j);
                if (j > 0 && before[j - 1] != NONE) {
                    this.score[i][j] = before[j - 1] + own + NEXT;
                    this.previous[i][j] = j - 1;
                }
                if (best != NONE && best - GAP * (j - 1) + own > this.score[i][j]) {
                    this.score[i][j] = best - GAP * (j - 1) + own;
                    this.previous[i][j] = bestAt;
                }
            }
        }

        private boolean fits(final int i, final int j) {
            return same(this.query.charAt(i), this.path.charAt(this.from + j));
        }

        private int own(final int i, final int j) {
            return FuzzyMatch.own(this.query.charAt(i), this.path, this.from + j, this.nameStart);
        }
    }

    /// Takes each character of the query where it comes first, for a path too long to rate.
    private static Match firstFit(final String query, final String path, final int from, final int nameStart) {
        final var positions = new int[query.length()];
        var score = 0;
        var at = from;
        for (var i = 0; i < query.length(); i++) {
            while (!same(query.charAt(i), path.charAt(at))) {
                at++;
            }
            positions[i] = at;
            score += own(query.charAt(i), path, at, nameStart);
            at++;
        }
        return new Match(score, list(positions));
    }

    /// Tells whether every character of the query is in the path, in its order.
    private static boolean contains(final String query, final String path, final int from) {
        var at = from;
        for (var i = 0; i < query.length(); i++) {
            while (at < path.length() && !same(query.charAt(i), path.charAt(at))) {
                at++;
            }
            if (at == path.length()) {
                return false;
            }
            at++;
        }
        return true;
    }

    /// The rating of a character of the query found at a place, without its neighbours in the query.
    private static int own(final char wanted, final String path, final int at, final int nameStart) {
        var own = CHARACTER;
        if (wordStart(path, at)) {
            own += WORD_START;
        }
        if (at == nameStart) {
            own += NAME_START;
        }
        if (Character.isUpperCase(wanted) && wanted == path.charAt(at)) {
            own += CASE;
        }
        return own;
    }

    private static boolean wordStart(final String path, final int at) {
        if (at == 0) {
            return true;
        }
        final var before = path.charAt(at - 1);
        final var here = path.charAt(at);
        return before == '/' || before == '.' || before == '_' || before == '-' || before == ' '
                || Character.isUpperCase(here) && Character.isLowerCase(before)
                || Character.isDigit(here) && !Character.isDigit(before);
    }

    private static boolean same(final char a, final char b) {
        return a == b || Character.toLowerCase(a) == Character.toLowerCase(b);
    }

    private static List<Integer> list(final int[] positions) {
        final var list = new ArrayList<Integer>(positions.length);
        for (final var position : positions) {
            list.add(position);
        }
        return List.copyOf(list);
    }

    /// How well a query fits a path and where its characters are.
    ///
    /// @param score the rating; higher is better
    /// @param positions the index in the path of each character of the query, in their order
    public record Match(int score, List<Integer> positions) {

        /// Copies the positions.
        public Match {
            positions = List.copyOf(positions);
        }
    }
}
