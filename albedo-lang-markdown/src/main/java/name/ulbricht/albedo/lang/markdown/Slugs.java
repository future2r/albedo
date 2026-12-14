package name.ulbricht.albedo.lang.markdown;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

import name.ulbricht.albedo.lang.markdown.Document.Heading;

/// The anchors GitHub gives headings, such as `#getting-started` for "Getting Started".
final class Slugs {

    private static final Pattern LINK = Pattern.compile("!?\\[([^\\]]*)\\](?:\\([^)]*\\)|\\[[^\\]]*\\])");

    private static final Pattern TAG = Pattern.compile("<[^>]+>");

    private static final Pattern ESCAPE = Pattern.compile("\\\\(\\p{Punct})");

    private Slugs() {
    }

    /// Returns the text of a title as it is shown: links become their text, markup of code, emphasis and HTML goes.
    ///
    /// @param title the title as written
    /// @return the plain text
    static String plain(final String title) {
        var text = LINK.matcher(title).replaceAll("$1");
        text = TAG.matcher(text).replaceAll("");
        text = text.replace("`", "").replace("*", "").replace("~~", "");
        return ESCAPE.matcher(text).replaceAll("$1").strip();
    }

    /// Returns the anchor of a title, without counting titles that came before.
    ///
    /// @param title the title as written
    /// @return the anchor without `#`: lower case, punctuation removed, spaces as hyphens
    static String slug(final String title) {
        final var plain = plain(title).toLowerCase(Locale.ROOT);
        final var slug = new StringBuilder();
        plain.codePoints().forEach(codePoint -> {
            if (Character.isLetterOrDigit(codePoint) || codePoint == '-' || codePoint == '_') {
                slug.appendCodePoint(codePoint);
            } else if (codePoint == ' ') {
                slug.append('-');
            }
        });
        return slug.toString();
    }

    /// Returns the anchors of headings in their order; a title that came before gets `-1`, `-2` and so on.
    ///
    /// @param headings the headings
    /// @return the anchors without `#`, one for each heading
    static List<String> anchors(final List<Heading> headings) {
        final var counts = new HashMap<String, Integer>();
        final var anchors = new ArrayList<String>();
        for (final var heading : headings) {
            final var slug = slug(heading.title());
            final var count = counts.merge(slug, 1, Integer::sum) - 1;
            anchors.add(count == 0 ? slug : slug + "-" + count);
        }
        return List.copyOf(anchors);
    }
}
