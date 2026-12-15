package name.ulbricht.albedo.editor;

import java.util.List;
import java.util.function.ToIntFunction;

/// Finds what belongs to a line in a list that is ordered by line, without looking at all of it: the editor asks for
/// every line it draws.
final class ByLine {

    private ByLine() {
    }

    /// Returns the elements of one line.
    ///
    /// @param <T> the type of the elements
    /// @param elements the elements, ordered by line
    /// @param lineOf gives the line of an element
    /// @param line the index of the line
    /// @return the part of the list with the elements of the line, in their order
    static <T> List<T> of(final List<T> elements, final ToIntFunction<? super T> lineOf, final int line) {
        return elements.subList(first(elements, lineOf, line), first(elements, lineOf, line + 1));
    }

    /// Returns the index of the first element in a line or after it.
    private static <T> int first(final List<T> elements, final ToIntFunction<? super T> lineOf, final int line) {
        var low = 0;
        var high = elements.size();
        while (low < high) {
            final var middle = (low + high) >>> 1;
            if (lineOf.applyAsInt(elements.get(middle)) < line) {
                low = middle + 1;
            } else {
                high = middle;
            }
        }
        return low;
    }
}
