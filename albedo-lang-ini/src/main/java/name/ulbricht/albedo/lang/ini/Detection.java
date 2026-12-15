package name.ulbricht.albedo.lang.ini;

import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

import name.ulbricht.albedo.spi.Match;

/// Rates the first characters of a text without a known file name, by its first lines that are neither blank nor
/// comments.
final class Detection {

    // a name of a section, with a letter: no glob, no quotes or commas as in JSON
    private static final String NAME_CHARACTER = "[\\p{L}\\p{N} _.:/\\\\@$-]";
    private static final Pattern PLAIN = Pattern.compile(NAME_CHARACTER + "*\\p{L}" + NAME_CHARACTER + "*");

    private Detection() {
    }

    /// Rates a text as INI: a first section with a plain name, followed by an entry, is likely INI. A section alone
    /// is only possible, since a JSON array on one line such as `[1, 2]` or `[true]` looks alike.
    ///
    /// @param head the first characters of the text
    /// @return the rating
    static Match ini(final CharSequence head) {
        final var content = content(head, Dialect.INI);
        if (content.isEmpty() || !(content.getFirst() instanceof final IniLines.Section section) || !section.closed()
                || section.close() + 1 != section.contentEnd() || !PLAIN.matcher(section.name()).matches()) {
            return Match.NONE;
        }
        return content.size() > 1 && content.get(1) instanceof IniLines.Entry ? Match.LIKELY : Match.POSSIBLE;
    }

    /// Rates a text as EditorConfig: `root` before the first section, or a first section with a glob whose first
    /// entry is a known property, is likely EditorConfig.
    ///
    /// @param head the first characters of the text
    /// @return the rating
    static Match editorConfig(final CharSequence head) {
        final var content = content(head, Dialect.EDITORCONFIG);
        if (content.isEmpty()) {
            return Match.NONE;
        }
        if (content.getFirst() instanceof final IniLines.Entry entry) {
            final var root = IniLines.normalize(entry.key()).equals(EditorConfigProperties.ROOT)
                    && List.of("true", "false").contains(entry.value().toLowerCase(Locale.ROOT));
            return root ? Match.LIKELY : Match.NONE;
        }
        if (content.size() > 1 && content.getFirst() instanceof final IniLines.Section section && section.closed()
                && Globs.isGlob(section.name()) && content.get(1) instanceof final IniLines.Entry entry
                && EditorConfigProperties.isKnown(entry.key())) {
            return Match.LIKELY;
        }
        return Match.NONE;
    }

    // the first two lines that are neither blank nor comments
    private static List<IniLines.Line> content(final CharSequence head, final Dialect dialect) {
        return IniLines.parse(head.toString(), dialect).stream()
                .filter(line -> !(line instanceof IniLines.Blank) && !(line instanceof IniLines.Comment))
                .limit(2)
                .toList();
    }
}
