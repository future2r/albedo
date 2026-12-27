package name.ulbricht.albedo.compare;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import name.ulbricht.albedo.core.diff.Diff;
import name.ulbricht.albedo.core.diff.Hunk;
import name.ulbricht.albedo.editor.Difference;

/// How the text of a file on the disk and the text of its document differ: the blocks of lines, what kind of
/// difference each line on either side is, and the characters that differ within changed lines, compared line by line.
///
/// @param hunks the blocks, old is the disk, new is the document
/// @param diskLines the kind of each line of the disk that differs, by its index
/// @param documentLines the kind of each line of the document that differs, by its index
/// @param diskCharacters the characters of the disk that differ from the line at the same place of its block in the
///     document, in the order of the text
/// @param documentCharacters the characters of the document that differ from the line at the same place of its
///     block on the disk, in the order of the text
/// @param diskSize the number of lines on the disk
/// @param documentSize the number of lines of the document
record Comparison(List<Hunk> hunks, Map<Integer, Kind> diskLines, Map<Integer, Kind> documentLines,
        List<Difference> diskCharacters, List<Difference> documentCharacters, int diskSize, int documentSize) {

    /// No difference between two empty texts, before anything was compared.
    static final Comparison NONE = new Comparison(List.of(), Map.of(), Map.of(), List.of(), List.of(), 1, 1);

    /// What kind of difference a line is.
    enum Kind {
        /// The line is only in the document.
        ADDED,
        /// The line is only on the disk.
        REMOVED,
        /// The line is on both sides, with other content.
        CHANGED;

        /// Returns what kind of difference the lines of a block are.
        ///
        /// @param hunk the block
        /// @return the kind
        static Kind of(final Hunk hunk) {
            if (hunk.isInsertion()) {
                return ADDED;
            }
            return hunk.isDeletion() ? REMOVED : CHANGED;
        }
    }

    /// Compares the lines of the disk with those of the document; it may be called on any thread and should be called
    /// in the background.
    ///
    /// @param disk the lines on the disk
    /// @param document the lines of the document
    /// @return the comparison
    static Comparison of(final List<String> disk, final List<String> document) {
        final var hunks = Diff.lines(disk, document);
        final var diskLines = new HashMap<Integer, Kind>();
        final var documentLines = new HashMap<Integer, Kind>();
        final var diskCharacters = new ArrayList<Difference>();
        final var documentCharacters = new ArrayList<Difference>();
        for (final var hunk : hunks) {
            final var kind = Kind.of(hunk);
            for (var line = hunk.oldStart(); line < hunk.oldEnd(); line++) {
                diskLines.put(line, kind);
            }
            for (var line = hunk.newStart(); line < hunk.newEnd(); line++) {
                documentLines.put(line, kind);
            }
            if (kind == Kind.CHANGED) {
                // the lines of a block are compared in pairs, so no character is matched across lines
                final var pairs = Math.min(hunk.oldEnd() - hunk.oldStart(), hunk.newEnd() - hunk.newStart());
                for (var pair = 0; pair < pairs; pair++) {
                    final var oldLine = hunk.oldStart() + pair;
                    final var newLine = hunk.newStart() + pair;
                    for (final var characters : Diff.chars(disk.get(oldLine), document.get(newLine))) {
                        if (characters.oldStart() < characters.oldEnd()) {
                            diskCharacters.add(new Difference(oldLine, characters.oldStart(), characters.oldEnd()));
                        }
                        if (characters.newStart() < characters.newEnd()) {
                            documentCharacters.add(new Difference(newLine, characters.newStart(),
                                    characters.newEnd()));
                        }
                    }
                }
            }
        }
        return new Comparison(hunks, Map.copyOf(diskLines), Map.copyOf(documentLines), List.copyOf(diskCharacters),
                List.copyOf(documentCharacters), disk.size(), document.size());
    }

    /// Returns the line of the document that corresponds to a line on the disk: the same line outside the blocks,
    /// or the line at the same distance from the start of its block.
    ///
    /// @param line the index of the line on the disk
    /// @return the index of the line in the document
    int toDocument(final int line) {
        var shift = 0;
        for (final var hunk : this.hunks) {
            if (line < hunk.oldStart()) {
                break;
            }
            if (line < hunk.oldEnd()) {
                return hunk.newStart() + Math.min(line - hunk.oldStart(), Math.max(0, hunk.newEnd() - hunk.newStart()
                        - 1));
            }
            shift = hunk.newEnd() - hunk.oldEnd();
        }
        return line + shift;
    }

    /// Returns the line on the disk that corresponds to a line of the document, like [#toDocument(int)].
    ///
    /// @param line the index of the line in the document
    /// @return the index of the line on the disk
    int toDisk(final int line) {
        var shift = 0;
        for (final var hunk : this.hunks) {
            if (line < hunk.newStart()) {
                break;
            }
            if (line < hunk.newEnd()) {
                return hunk.oldStart() + Math.min(line - hunk.newStart(), Math.max(0, hunk.oldEnd() - hunk.oldStart()
                        - 1));
            }
            shift = hunk.oldEnd() - hunk.newEnd();
        }
        return line + shift;
    }
}
