package name.ulbricht.albedo.lang.ini;

import java.util.ArrayDeque;

/// Checks the globs of EditorConfig sections. A `[` without its `]` and a `{` without its `}` match themselves, which
/// is rarely what was meant; `\` takes the next character as it is, and a `]` that comes first in brackets is one of
/// their characters.
final class Globs {

    private Globs() {
    }

    /// Finds a bracket or a brace that is not closed.
    ///
    /// @param glob the glob as written between the brackets of a section
    /// @return the index of a `[` that is not closed, otherwise of the outermost `{` that is not closed; -1 if every
    ///     one is closed
    static int unclosed(final String glob) {
        final var braces = new ArrayDeque<Integer>();
        var index = 0;
        while (index < glob.length()) {
            final var c = glob.charAt(index);
            if (c == '\\') {
                index += 2;
                continue;
            }
            if (c == '[') {
                final var close = closingBracket(glob, index);
                if (close < 0) {
                    return index;
                }
                index = close + 1;
                continue;
            }
            if (c == '{') {
                braces.push(index);
            } else if (c == '}' && !braces.isEmpty()) {
                braces.pop();
            }
            index++;
        }
        return braces.isEmpty() ? -1 : braces.getLast();
    }

    private static int closingBracket(final String glob, final int open) {
        var index = open + 1;
        if (index < glob.length() && (glob.charAt(index) == '!' || glob.charAt(index) == '^')) {
            index++;
        }
        final var first = index;
        while (index < glob.length()) {
            final var c = glob.charAt(index);
            if (c == '\\') {
                index += 2;
            } else if (c == ']' && index > first) {
                return index;
            } else {
                index++;
            }
        }
        return -1;
    }

    /// Tells whether a section name is a glob rather than a plain name.
    ///
    /// @param name the name
    /// @return `true` if it has `*`, `?`, `{` or `/`
    static boolean isGlob(final String name) {
        return name.chars().anyMatch(c -> c == '*' || c == '?' || c == '{' || c == '/');
    }
}
