package name.ulbricht.albedo.core.editorconfig;

import java.math.BigInteger;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;

/// The glob of a section of an EditorConfig file, matched against the path of a file relative to the folder of
/// that EditorConfig file, with `/` as separator.
///
/// `*` matches any characters but `/`, `**` any characters, `**/` before a name any folders or none, `?` one
/// character but `/`, `[abc]` and `[a-z]` one of the characters, `[!abc]` or `[^abc]` one character but `/` that is not
/// among them, `{a,b}` one of the comma-separated globs and `{1..10}` an integer in the range; `\` takes the next
/// character as it is. Of several ranges as alternatives in the same place, such as `{{1..5},{8..9}}`, only the first
/// one counts.
/// A glob without `/` matches a file name in any folder below; a glob with `/` matches the path from the folder of
/// its file on. The search in files matches the same globs against paths relative to the opened folder.
public final class Glob {

    private static final Pattern RANGE = Pattern.compile("([+-]?\\d+)\\.\\.([+-]?\\d+)");

    private final Pattern pattern;
    // each range belongs to a capturing group, in order
    private final List<BigInteger[]> ranges;

    private Glob(final Pattern pattern, final List<BigInteger[]> ranges) {
        this.pattern = pattern;
        this.ranges = List.copyOf(ranges);
    }

    /// Compiles a glob.
    ///
    /// @param glob the glob as written between the brackets of a section
    /// @return the glob; one that matches no path if the glob is not valid, such as `[z-a]`
    public static Glob of(final String glob) {
        final var regex = new StringBuilder();
        final var ranges = new ArrayList<BigInteger[]>();
        if (hasSeparator(glob)) {
            translate(glob.startsWith("/") ? glob.substring(1) : glob, true, regex, ranges);
        } else {
            regex.append("(?:.*/)?");
            translate(glob, true, regex, ranges);
        }
        try {
            return new Glob(Pattern.compile(regex.toString(), Pattern.DOTALL), ranges);
        } catch (PatternSyntaxException _) {
            return new Glob(Pattern.compile("(?!)"), List.of());
        }
    }

    /// Tells whether a path matches the glob.
    ///
    /// @param path the path relative to the folder of the EditorConfig file, with `/` as separator
    /// @return `true` if it matches
    public boolean matches(final String path) {
        final var matcher = this.pattern.matcher(path);
        if (!matcher.matches()) {
            return false;
        }
        for (var i = 0; i < this.ranges.size(); i++) {
            final var number = matcher.group(i + 1);
            if (number == null) {
                // the range is in an alternative that did not match
                continue;
            }
            final var value = new BigInteger(strip(number));
            final var range = this.ranges.get(i);
            if (value.compareTo(range[0]) < 0 || value.compareTo(range[1]) > 0) {
                return false;
            }
        }
        return true;
    }

    /// Tells whether a glob has a `/` outside of brackets.
    private static boolean hasSeparator(final String glob) {
        var i = 0;
        while (i < glob.length()) {
            final var c = glob.charAt(i);
            if (c == '\\') {
                i += 2;
            } else if (c == '[') {
                final var close = closingBracket(glob, i);
                i = close < 0 ? i + 1 : close + 1;
            } else if (c == '/') {
                return true;
            } else {
                i++;
            }
        }
        return false;
    }

    /// Translates a glob or one of the globs in braces; `start` tells whether a name starts where it starts.
    private static void translate(final String glob, final boolean start, final StringBuilder regex,
            final List<BigInteger[]> ranges) {
        var i = 0;
        while (i < glob.length()) {
            // a character such as an emoji takes two places in the text, which must not be torn apart
            final var c = glob.codePointAt(i);
            switch (c) {
                case '\\' -> {
                    if (i + 1 < glob.length()) {
                        final var escaped = Character.toString(glob.codePointAt(i + 1));
                        regex.append(Pattern.quote(escaped));
                        i += 1 + escaped.length();
                    } else {
                        regex.append("\\\\");
                        i++;
                    }
                }
                case '*' -> {
                    if (glob.startsWith("**/", i) && startsName(glob, start, i)) {
                        regex.append("(?:.*/)?");
                        i += 3;
                    } else if (glob.startsWith("**", i)) {
                        regex.append(".*");
                        i += 2;
                    } else {
                        regex.append("[^/]*");
                        i++;
                    }
                }
                case '?' -> {
                    regex.append("[^/]");
                    i++;
                }
                case '[' -> i = bracket(glob, i, regex);
                case '{' -> i = braces(glob, i, startsName(glob, start, i), regex, ranges);
                default -> {
                    regex.append(Pattern.quote(Character.toString(c)));
                    i += Character.charCount(c);
                }
            }
        }
    }

    private static boolean startsName(final String glob, final boolean start, final int index) {
        return index == 0 ? start : glob.charAt(index - 1) == '/';
    }

    /// Translates `[…]` at `open`; an unclosed bracket or one with `/` inside is a literal `[`.
    private static int bracket(final String glob, final int open, final StringBuilder regex) {
        final var close = closingBracket(glob, open);
        if (close < 0 || glob.substring(open, close).contains("/")) {
            regex.append("\\[");
            return open + 1;
        }
        var start = open + 1;
        // neither what is not among the characters nor a range such as `[+-9]` takes a separator
        regex.append("(?!/)[");
        if (glob.charAt(start) == '!' || glob.charAt(start) == '^') {
            regex.append('^');
            start++;
        }
        var i = start;
        while (i < close) {
            // an escaped character stands for itself; a regular expression would read a letter as a class
            final var escaped = glob.charAt(i) == '\\' && i + 1 < close;
            final var c = glob.codePointAt(escaped ? i + 1 : i);
            if (!Character.isLetterOrDigit(c) && (escaped || c != '-')) {
                regex.append('\\');
            }
            regex.appendCodePoint(c);
            i += (escaped ? 1 : 0) + Character.charCount(c);
        }
        regex.append(']');
        return close + 1;
    }

    /// Returns the index of the `]` that closes the bracket at `open`, or -1.
    private static int closingBracket(final String glob, final int open) {
        var i = open + 1;
        if (i < glob.length() && (glob.charAt(i) == '!' || glob.charAt(i) == '^')) {
            i++;
        }
        // a `]` that comes first is one of the characters
        final var first = i;
        while (i < glob.length()) {
            final var c = glob.charAt(i);
            if (c == '\\') {
                i += 2;
            } else if (c == ']' && i > first) {
                return i;
            } else {
                i++;
            }
        }
        return -1;
    }

    /// Translates `{…}` at `open`: a range of integers or alternatives; anything else is a literal `{`.
    private static int braces(final String glob, final int open, final boolean start, final StringBuilder regex,
            final List<BigInteger[]> ranges) {
        final var close = closingBrace(glob, open);
        if (close < 0) {
            regex.append("\\{");
            return open + 1;
        }
        final var inner = glob.substring(open + 1, close);
        final var range = RANGE.matcher(inner);
        if (range.matches()) {
            regex.append("([+-]?\\d+)");
            final var first = new BigInteger(strip(range.group(1)));
            final var second = new BigInteger(strip(range.group(2)));
            ranges.add(new BigInteger[] {first.min(second), first.max(second)});
            return close + 1;
        }
        final var alternatives = split(inner);
        if (alternatives.size() < 2) {
            // a single word in braces stands for itself
            regex.append("\\{");
            return open + 1;
        }
        regex.append("(?:");
        for (var i = 0; i < alternatives.size(); i++) {
            if (i > 0) {
                regex.append('|');
            }
            translate(alternatives.get(i), start, regex, ranges);
        }
        regex.append(')');
        return close + 1;
    }

    private static String strip(final String number) {
        return number.startsWith("+") ? number.substring(1) : number;
    }

    /// Returns the index of the `}` that closes the brace at `open`, or -1.
    private static int closingBrace(final String glob, final int open) {
        var depth = 0;
        var i = open;
        while (i < glob.length()) {
            final var c = glob.charAt(i);
            if (c == '\\') {
                i += 2;
                continue;
            }
            if (c == '{') {
                depth++;
            } else if (c == '}') {
                depth--;
                if (depth == 0) {
                    return i;
                }
            }
            i++;
        }
        return -1;
    }

    /// Splits the inside of braces at the commas that are not inside nested braces.
    private static List<String> split(final String inner) {
        final var parts = new ArrayList<String>();
        var depth = 0;
        var start = 0;
        var i = 0;
        while (i < inner.length()) {
            final var c = inner.charAt(i);
            if (c == '\\') {
                i += 2;
                continue;
            }
            if (c == '{') {
                depth++;
            } else if (c == '}') {
                depth--;
            } else if (c == ',' && depth == 0) {
                parts.add(inner.substring(start, i));
                start = i + 1;
            }
            i++;
        }
        parts.add(inner.substring(start));
        return parts;
    }
}
