package name.ulbricht.albedo.lang.properties;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/// Sorts the properties of a text alphabetically by their keys without their escapes and without regard to case; keys
/// that differ only in case are ordered by their characters, upper case first. The sort is stable, so of a key that
/// appears twice the last one still counts. A property moves with all its lines, as they are written; what
/// `java.util.Properties` reads stays the same.
final class KeySorter {

    private static final Comparator<Entries.Property> BY_KEY =
            Comparator.comparing(property -> Syntax.unescape(property.rawKey()),
                    String.CASE_INSENSITIVE_ORDER.thenComparing(Comparator.naturalOrder()));

    private KeySorter() {
    }

    /// Sorts the properties of each block, the properties without a blank line or a comment between them; blank lines
    /// and comments stay where they are.
    ///
    /// @param text the text; lines are separated by `\n`
    /// @return the sorted text
    static String sortBlocks(final String text) {
        final var source = Source.of(text);
        final var result = new ArrayList<String>();
        final var entries = source.entries();
        var index = 0;
        while (index < entries.size()) {
            if (entries.get(index) instanceof Entries.Property) {
                final var block = new ArrayList<Entries.Property>();
                while (index < entries.size() && entries.get(index) instanceof final Entries.Property property) {
                    block.add(property);
                    index++;
                }
                block.sort(BY_KEY);
                block.forEach(property -> result.addAll(source.lines(property, property != block.getLast())));
            } else {
                result.addAll(source.lines(entries.get(index)));
                index++;
            }
        }
        return source.join(result);
    }

    /// Sorts all properties of the text. A property takes the comments right above it along; comments and blank lines
    /// before the first of those comments stay at the start, and so do comments that start the text right before the
    /// first property, such as those that `Properties.store` writes; those after the last property stay at the end.
    /// Blank lines between properties are left out, but a property with comments gets a blank line before them.
    ///
    /// @param text the text; lines are separated by `\n`
    /// @return the sorted text
    static String sortFile(final String text) {
        final var source = Source.of(text);
        final var entries = source.entries();
        final var first = firstProperty(entries, 0);
        if (first < 0) {
            return text;
        }
        var last = entries.size() - 1;
        while (!(entries.get(last) instanceof Entries.Property)) {
            last--;
        }
        // the comments right above the first property belong to it, the rest before it is the head; comments that start
        // the text stay there, such as those that Properties.store writes right before the properties
        var headEnd = first;
        while (headEnd > 0 && entries.get(headEnd - 1) instanceof Entries.Comment) {
            headEnd--;
        }
        if (headEnd == 0) {
            headEnd = first;
        }
        final var units = new ArrayList<Unit>();
        var comments = new ArrayList<Entries.Comment>();
        for (var index = headEnd; index <= last; index++) {
            switch (entries.get(index)) {
                case Entries.Comment comment -> comments.add(comment);
                case Entries.Property property -> {
                    units.add(new Unit(List.copyOf(comments), property));
                    comments = new ArrayList<>();
                }
                case Entries.Blank _ -> {
                    // blank lines between properties are left out
                }
            }
        }
        units.sort(Comparator.comparing(Unit::property, BY_KEY));
        final var result = new ArrayList<String>();
        entries.subList(0, headEnd).forEach(entry -> result.addAll(source.lines(entry)));
        for (final var unit : units) {
            if (!unit.comments().isEmpty() && !result.isEmpty() && !result.getLast().isBlank()) {
                result.add("");
            }
            unit.comments().forEach(comment -> result.addAll(source.lines(comment)));
            result.addAll(source.lines(unit.property(), unit != units.getLast()));
        }
        entries.subList(last + 1, entries.size()).forEach(entry -> result.addAll(source.lines(entry)));
        return source.join(result);
    }

    private static int firstProperty(final List<Entries.Entry> entries, final int from) {
        for (var index = from; index < entries.size(); index++) {
            if (entries.get(index) instanceof Entries.Property) {
                return index;
            }
        }
        return -1;
    }

    /// A property with the comments right above it.
    private record Unit(List<Entries.Comment> comments, Entries.Property property) {
    }

    /// The lines of a text without the line separator at its end, and its entries.
    ///
    /// @param lines the lines
    /// @param entries the entries
    /// @param newLine `true` if the text ends with a line separator
    private record Source(String[] lines, List<Entries.Entry> entries, boolean newLine) {

        static Source of(final String text) {
            final var newLine = text.endsWith("\n");
            final var body = newLine ? text.substring(0, text.length() - 1) : text;
            return new Source(body.split("\n", -1), Entries.parse(body), newLine);
        }

        /// Returns the lines of a blank line or a comment as they are written.
        List<String> lines(final Entries.Entry entry) {
            return switch (entry) {
                case Entries.Blank blank -> List.of(this.lines[blank.line()]);
                case Entries.Comment comment -> List.of(this.lines[comment.line()]);
                case Entries.Property property -> lines(property, false);
            };
        }

        /// Returns the lines of a property as they are written.
        ///
        /// @param property the property
        /// @param moved `true` if it no longer ends the text, so a backslash at its end, which joins nothing at the
        ///     end of the text, must go, or it would join the next line; a line with nothing else, which is an empty
        ///     key there, becomes a separator
        List<String> lines(final Entries.Property property, final boolean moved) {
            final var count = property.pieces().size();
            final var result = new ArrayList<String>(count);
            for (var index = 0; index < count; index++) {
                result.add(this.lines[property.firstLine() + index]);
            }
            if (moved && property.pieces().getLast().joined()) {
                final var end = result.getLast();
                final var rest = end.substring(0, end.length() - 1);
                result.set(count - 1, count == 1 && rest.isBlank() ? "=" : rest);
            }
            return result;
        }

        String join(final List<String> result) {
            return String.join("\n", result) + (this.newLine ? "\n" : "");
        }
    }
}
