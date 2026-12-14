package name.ulbricht.albedo.core.diff;

/// A block in which two texts differ: the lines (or characters) from `oldStart` to `oldEnd` of the old text are
/// replaced by those from `newStart` to `newEnd` of the new text. The ends are exclusive; an empty old range is an
/// insertion, an empty new range a deletion.
///
/// @param oldStart the first index in the old text
/// @param oldEnd the index after the last one in the old text
/// @param newStart the first index in the new text
/// @param newEnd the index after the last one in the new text
public record Hunk(int oldStart, int oldEnd, int newStart, int newEnd) {

    /// Checks the ranges.
    ///
    /// @param oldStart the first index in the old text
    /// @param oldEnd the index after the last one in the old text
    /// @param newStart the first index in the new text
    /// @param newEnd the index after the last one in the new text
    public Hunk {
        if (oldStart < 0 || oldEnd < oldStart || newStart < 0 || newEnd < newStart) {
            throw new IllegalArgumentException("invalid ranges " + oldStart + ".." + oldEnd + ", " + newStart + ".."
                    + newEnd);
        }
        if (oldStart == oldEnd && newStart == newEnd) {
            throw new IllegalArgumentException("empty hunk at " + oldStart + ", " + newStart);
        }
    }

    /// Tells whether the block only adds to the old text.
    ///
    /// @return `true` if the old range is empty
    public boolean isInsertion() {
        return this.oldStart == this.oldEnd;
    }

    /// Tells whether the block only removes from the old text.
    ///
    /// @return `true` if the new range is empty
    public boolean isDeletion() {
        return this.newStart == this.newEnd;
    }
}
