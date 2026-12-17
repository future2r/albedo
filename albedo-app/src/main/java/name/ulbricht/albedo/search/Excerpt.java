package name.ulbricht.albedo.search;

import java.util.ArrayList;
import java.util.List;

import name.ulbricht.albedo.core.edit.Search.Match;

/// The part of a line that the list of matches shows: white space at its start is left out unless a match lies in
/// it, and a long line is cut so that its first match is near the start; `…` marks what is cut.
final class Excerpt {

    /// How many characters an excerpt shows at most.
    static final int LENGTH = 200;

    /// How many characters before the first match a cut line keeps.
    static final int BEFORE = 30;

    /// How many characters of a line a tooltip shows at most.
    static final int LONG = 2000;

    private static final String CUT = "…";

    private Excerpt() {
    }

    /// Cuts a line into the pieces to show.
    ///
    /// @param line the line
    /// @param matches the matches in the line, in their order
    /// @return the pieces, in their order
    static List<Piece> of(final String line, final List<Match> matches) {
        var start = 0;
        while (start < line.length() && Character.isWhitespace(line.charAt(start))) {
            start++;
        }
        final var first = matches.isEmpty() ? start : matches.getFirst().start();
        // a match in the white space at the start keeps it
        start = Math.min(start, first);
        final var cutStart = first - start > BEFORE;
        if (cutStart) {
            start = whole(line, first - BEFORE);
        }
        final var end = whole(line, Math.min(line.length(), start + LENGTH));
        final var pieces = new ArrayList<Piece>();
        if (cutStart) {
            pieces.add(new Piece(CUT, false));
        }
        var at = start;
        for (final var match : matches) {
            final var from = Math.max(match.start(), at);
            final var to = Math.min(match.end(), end);
            if (from >= to) {
                continue;
            }
            if (from > at) {
                pieces.add(new Piece(line.substring(at, from), false));
            }
            pieces.add(new Piece(line.substring(from, to), true));
            at = to;
        }
        if (at < end) {
            pieces.add(new Piece(line.substring(at, end), false));
        }
        if (end < line.length()) {
            pieces.add(new Piece(CUT, false));
        }
        return List.copyOf(pieces);
    }

    /// Cuts a line at its end if it is long, for a tooltip.
    ///
    /// @param line the line
    /// @return the line without the white space around it, at most [#LONG] characters and `…` of it
    static String start(final String line) {
        final var text = line.strip();
        return text.length() <= LONG ? text : text.substring(0, whole(text, LONG)) + CUT;
    }

    // moves a cut within a character of two units before it
    private static int whole(final String line, final int cut) {
        return cut > 0 && cut < line.length() && Character.isSurrogatePair(line.charAt(cut - 1), line.charAt(cut))
                ? cut - 1 : cut;
    }

    /// A piece of an excerpt.
    ///
    /// @param text the text
    /// @param match `true` if the piece is (part of) a match
    record Piece(String text, boolean match) {
    }
}
