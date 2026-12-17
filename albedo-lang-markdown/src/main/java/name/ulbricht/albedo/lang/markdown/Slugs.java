package name.ulbricht.albedo.lang.markdown;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;

import name.ulbricht.albedo.lang.markdown.Document.Heading;

/// The anchors GitHub gives headings, such as `#getting-started` for "Getting Started".
final class Slugs {

    private Slugs() {
    }

    /// Returns the anchor of a title, without counting titles that came before.
    ///
    /// @param title the title as written
    /// @return the anchor without `#`: lower case, punctuation removed, spaces as hyphens
    static String slug(final String title) {
        final var plain = Inlines.plain(title).toLowerCase(Locale.ROOT);
        final var slug = new StringBuilder();
        plain.codePoints().forEach(codePoint -> {
            if (Character.isLetterOrDigit(codePoint) || codePoint == '-' || mark(codePoint)) {
                slug.appendCodePoint(codePoint);
            } else if (codePoint == ' ') {
                slug.append('-');
            }
        });
        return slug.toString();
    }

    /// Tells whether a character is a mark that belongs to the one before it, or a connector such as `_`.
    private static boolean mark(final int codePoint) {
        return switch (Character.getType(codePoint)) {
            case Character.NON_SPACING_MARK, Character.COMBINING_SPACING_MARK, Character.ENCLOSING_MARK,
                    Character.CONNECTOR_PUNCTUATION -> true;
            default -> false;
        };
    }

    /// Returns the anchors of headings in their order; a title that came before gets `-1`, `-2` and so on, the first
    /// that no heading before has.
    ///
    /// @param headings the headings
    /// @return the anchors without `#`, one for each heading
    static List<String> anchors(final List<Heading> headings) {
        // the last number given for each anchor
        final var counts = new HashMap<String, Integer>();
        final var anchors = new ArrayList<String>();
        for (final var heading : headings) {
            final var slug = slug(heading.title());
            var anchor = slug;
            while (counts.containsKey(anchor)) {
                anchor = slug + "-" + counts.merge(slug, 1, Integer::sum);
            }
            counts.put(anchor, 0);
            anchors.add(anchor);
        }
        return List.copyOf(anchors);
    }
}
