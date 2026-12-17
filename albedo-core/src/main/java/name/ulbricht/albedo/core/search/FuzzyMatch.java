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
        final var m = query.length();
        final var n = path.length() - from;
        if (n > LONGEST) {
            return Optional.of(firstFit(query, path, from, nameStart));
        }
        // score[i][j]: the best rating of the first i + 1 characters of the query with the last one at from + j
        final var score = new int[m][n];
        final var previous = new int[m][n];
        for (var i = 0; i < m; i++) {
            final var wanted = query.charAt(i);
            // the best score[i - 1][k] + GAP * k over the k up to j - 2, for a fit after a gap
            var best = NONE;
            var bestAt = -1;
            for (var j = 0; j < n; j++) {
                if (i > 0 && j >= 2 && score[i - 1][j - 2] != NONE && score[i - 1][j - 2] + GAP * (j - 2) > best) {
                    best = score[i - 1][j - 2] + GAP * (j - 2);
                    bestAt = j - 2;
                }
                score[i][j] = NONE;
                previous[i][j] = -1;
                final var at = from + j;
                if (!same(wanted, path.charAt(at))) {
                    continue;
                }
                final var own = own(wanted, path, at, nameStart);
                if (i == 0) {
                    score[i][j] = own - GAP * Math.min(j, CHARACTER);
                    continue;
                }
                if (j > 0 && score[i - 1][j - 1] != NONE) {
                    score[i][j] = score[i - 1][j - 1] + own + NEXT;
                    previous[i][j] = j - 1;
                }
                if (best != NONE && best - GAP * (j - 1) + own > score[i][j]) {
                    score[i][j] = best - GAP * (j - 1) + own;
                    previous[i][j] = bestAt;
                }
            }
        }
        var end = -1;
        for (var j = 0; j < n; j++) {
            if (score[m - 1][j] != NONE && (end < 0 || score[m - 1][j] > score[m - 1][end])) {
                end = j;
            }
        }
        final var positions = new int[m];
        for (int i = m - 1, j = end; i >= 0; i--) {
            positions[i] = from + j;
            j = previous[i][j];
        }
        return Optional.of(new Match(score[m - 1][end], list(positions)));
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
