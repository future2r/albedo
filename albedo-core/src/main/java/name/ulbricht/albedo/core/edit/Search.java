package name.ulbricht.albedo.core.edit;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;

/// Finds and replaces text in the lines of a document. A match lies within one line and has at least one
/// character.
public final class Search {

    private Search() {
    }

    /// Finds the next match from a position on, or the last one before it, and goes round at the end of the text.
    ///
    /// @param lines the lines of the text
    /// @param pattern what to look for
    /// @param line the line of the position
    /// @param column the column of the position; going forward a match may start there, going back it must start
    ///     before it
    /// @param forward `true` to look forward, `false` to look back
    /// @return the match, empty if the text has none
    public static Optional<Match> find(final List<String> lines, final Pattern pattern, final int line,
            final int column, final boolean forward) {
        final var count = lines.size();
        if (count == 0) {
            return Optional.empty();
        }
        final var start = Math.clamp(line, 0, count - 1);
        // the line of the position twice: the part on the far side of the position comes last, after going round
        for (var step = 0; step <= count; step++) {
            final var index = Math.floorMod(forward ? start + step : start - step, count);
            final var text = lines.get(index);
            final var found = forward
                    ? first(pattern, text, index, step == 0 ? column : 0, step == count ? column : text.length())
                    : last(pattern, text, index, step == count ? column : 0, step == 0 ? column : text.length());
            if (found.isPresent()) {
                return found;
            }
        }
        return Optional.empty();
    }

    /// Finds every match in the text, in its order; matches of no characters are left out.
    ///
    /// @param lines the lines of the text
    /// @param pattern what to look for
    /// @return the matches
    public static List<Match> all(final List<String> lines, final Pattern pattern) {
        return all(lines, pattern, Integer.MAX_VALUE);
    }

    /// Finds the first matches in the text, in its order; matches of no characters are left out.
    ///
    /// @param lines the lines of the text
    /// @param pattern what to look for
    /// @param most the number of matches after which the search ends
    /// @return the matches
    public static List<Match> all(final List<String> lines, final Pattern pattern, final int most) {
        final var matches = new ArrayList<Match>();
        for (var index = 0; index < lines.size() && matches.size() < most; index++) {
            final var matcher = pattern.matcher(lines.get(index));
            while (matches.size() < most && matcher.find()) {
                if (matcher.end() > matcher.start()) {
                    matches.add(new Match(index, matcher.start(), matcher.end()));
                }
            }
        }
        return List.copyOf(matches);
    }

    /// Counts the matches in the text and tells the place of one of them.
    ///
    /// @param lines the lines of the text
    /// @param pattern what to look for
    /// @param current a match, or empty
    /// @return the number of matches and the place of the given one among them
    public static Count count(final List<String> lines, final Pattern pattern, final Optional<Match> current) {
        var total = 0;
        var position = 0;
        for (var index = 0; index < lines.size(); index++) {
            final var matcher = pattern.matcher(lines.get(index));
            while (matcher.find()) {
                if (matcher.end() > matcher.start()) {
                    total++;
                    if (current.isPresent() && current.get().equals(new Match(index, matcher.start(), matcher.end()))) {
                        position = total;
                    }
                }
            }
        }
        return new Count(total, position);
    }

    /// Returns the text that replaces a match; a regular expression may refer to its groups with `$1`.
    ///
    /// @param query what was looked for
    /// @param pattern the pattern of the query
    /// @param line the line of the match
    /// @param match the match
    /// @param replacement the replacement as the user typed it
    /// @return the text that takes the place of the match
    public static String replacement(final Query query, final Pattern pattern, final String line, final Match match,
            final String replacement) {
        final var matcher = pattern.matcher(line);
        if (!matcher.find(match.start()) || matcher.start() != match.start() || matcher.end() != match.end()) {
            return line.substring(match.start(), match.end());
        }
        final var result = new StringBuilder();
        matcher.appendReplacement(result, query.regex() ? replacement : Matcher.quoteReplacement(replacement));
        return result.substring(match.start());
    }

    /// Tells whether a replacement can be used with a regular expression: every `\` escapes a character, and every
    /// `$` refers to a group of the pattern, by number or as `${name}`.
    ///
    /// @param pattern the pattern
    /// @param replacement the replacement as the user typed it
    /// @return `false` if replacing would fail
    public static boolean isValidReplacement(final Pattern pattern, final String replacement) {
        final var groups = pattern.matcher("").groupCount();
        var index = 0;
        while (index < replacement.length()) {
            final var c = replacement.charAt(index++);
            if (c == '\\') {
                if (index++ >= replacement.length()) {
                    return false;
                }
            } else if (c == '$') {
                if (index >= replacement.length()) {
                    return false;
                }
                final var next = replacement.charAt(index);
                if (next == '{') {
                    final var end = replacement.indexOf('}', index);
                    if (end < 0 || !pattern.namedGroups().containsKey(replacement.substring(index + 1, end))) {
                        return false;
                    }
                    index = end + 1;
                } else if (next < '0' || next > '9' || next - '0' > groups) {
                    return false;
                }
            }
        }
        return true;
    }

    /// Replaces every match.
    ///
    /// @param text the text
    /// @param query what to look for
    /// @param pattern the pattern of the query
    /// @param replacement the replacement as the user typed it
    /// @return the new text and the number of replaced matches
    public static Replaced replaceAll(final String text, final Query query, final Pattern pattern,
            final String replacement) {
        final var expanded = query.regex() ? replacement : Matcher.quoteReplacement(replacement);
        final var count = new int[1];
        final var lines = text.split("\n", -1);
        for (var index = 0; index < lines.length; index++) {
            lines[index] = pattern.matcher(lines[index]).replaceAll(result -> {
                if (result.end() == result.start()) {
                    return "";
                }
                count[0]++;
                return expanded;
            });
        }
        return new Replaced(String.join("\n", lines), count[0]);
    }

    private static Optional<Match> first(final Pattern pattern, final String text, final int line, final int from,
            final int to) {
        if (from > text.length()) {
            return Optional.empty();
        }
        final var matcher = pattern.matcher(text);
        var at = from;
        while (at <= text.length() && matcher.find(at)) {
            if (matcher.start() >= to) {
                return Optional.empty();
            }
            if (matcher.end() > matcher.start()) {
                return Optional.of(new Match(line, matcher.start(), matcher.end()));
            }
            at = matcher.end() + 1;
        }
        return Optional.empty();
    }

    private static Optional<Match> last(final Pattern pattern, final String text, final int line, final int from,
            final int to) {
        final var matcher = pattern.matcher(text);
        Match found = null;
        while (matcher.find()) {
            if (matcher.start() >= to) {
                break;
            }
            if (matcher.end() > matcher.start() && matcher.start() >= from) {
                found = new Match(line, matcher.start(), matcher.end());
            }
        }
        return Optional.ofNullable(found);
    }

    /// What the user looks for.
    ///
    /// @param text the text, or the regular expression
    /// @param matchCase `true` if the case of letters counts
    /// @param wholeWord `true` if a match must be a whole word
    /// @param regex `true` if the text is a regular expression
    public record Query(String text, boolean matchCase, boolean wholeWord, boolean regex) {

        /// Returns the pattern of the query.
        ///
        /// @return the pattern, empty if the text is empty or not a valid regular expression
        public Optional<Pattern> pattern() {
            if (this.text.isEmpty()) {
                return Optional.empty();
            }
            final var source = this.regex ? this.text : Pattern.quote(this.text);
            final var flags = this.matchCase ? 0 : Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE;
            try {
                return Optional.of(Pattern.compile(this.wholeWord ? "(?<!\\w)(?:" + source + ")(?!\\w)" : source,
                        flags | Pattern.UNICODE_CHARACTER_CLASS));
            } catch (PatternSyntaxException _) {
                return Optional.empty();
            }
        }

        /// Tells whether the text cannot be looked for.
        ///
        /// @return `true` for a regular expression with an error
        public boolean isInvalid() {
            return !this.text.isEmpty() && pattern().isEmpty();
        }
    }

    /// A match in a line.
    ///
    /// @param line the index of the line
    /// @param start the column of its first character
    /// @param end the column after its last character
    public record Match(int line, int start, int end) {
    }

    /// The number of matches in a text.
    ///
    /// @param total how many matches there are
    /// @param position the place of the current match, counted from 1; 0 if there is none
    public record Count(int total, int position) {
    }

    /// A text with every match replaced.
    ///
    /// @param text the new text
    /// @param count how many matches were replaced
    public record Replaced(String text, int count) {
    }
}
