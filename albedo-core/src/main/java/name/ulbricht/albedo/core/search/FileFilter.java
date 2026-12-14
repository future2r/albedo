package name.ulbricht.albedo.core.search;

import java.util.ArrayList;
import java.util.List;

import name.ulbricht.albedo.core.editorconfig.Glob;

/// Which files of a folder a search looks at: the files that match one of the globs to include, or every file if
/// there are none, and of those only the ones that match none of the globs to exclude.
///
/// The globs are the globs of EditorConfig ([Glob]), separated by commas outside of brackets and braces, matched
/// against the path relative to the searched folder with `/` as separator. A glob without `/`, such as `*.txt` or
/// `target`, matches a name in any folder; a glob with `/`, such as `docs/**`, matches the path from the folder on.
/// A folder that is excluded is not entered at all.
public final class FileFilter {

    /// What is excluded unless the user says otherwise: the build output of Maven and the packages of npm.
    public static final String DEFAULT_EXCLUDE = "target, node_modules";

    /// A filter that takes every file.
    public static final FileFilter ALL = of("", "");

    // the globs as they were typed, to compare filters
    private final List<String> includeText;
    private final List<String> excludeText;
    private final List<Glob> include;
    private final List<Glob> exclude;

    private FileFilter(final List<String> include, final List<String> exclude) {
        this.includeText = List.copyOf(include);
        this.excludeText = List.copyOf(exclude);
        this.include = include.stream().map(Glob::of).toList();
        this.exclude = exclude.stream().map(Glob::of).toList();
    }

    /// Creates a filter.
    ///
    /// @param include the globs of the files to include, separated by commas; blank for every file
    /// @param exclude the globs of the files and folders to exclude, separated by commas; blank for none
    /// @return the filter
    public static FileFilter of(final String include, final String exclude) {
        return new FileFilter(split(include), split(exclude));
    }

    /// Tells whether another filter has the same globs, in the same order.
    ///
    /// @param other the other object
    /// @return `true` for a filter with the same globs
    @Override
    public boolean equals(final Object other) {
        return other instanceof final FileFilter filter && this.includeText.equals(filter.includeText)
                && this.excludeText.equals(filter.excludeText);
    }

    @Override
    public int hashCode() {
        return 31 * this.includeText.hashCode() + this.excludeText.hashCode();
    }

    /// Splits a list of globs at the commas that are not inside brackets or braces, and leaves out white space
    /// around them and empty globs.
    ///
    /// @param globs the globs as the user typed them
    /// @return the globs
    public static List<String> split(final String globs) {
        final var parts = new ArrayList<String>();
        var depth = 0;
        var bracket = false;
        var start = 0;
        for (var i = 0; i < globs.length(); i++) {
            final var c = globs.charAt(i);
            if (c == '\\') {
                i++;
            } else if (bracket) {
                bracket = c != ']';
            } else if (c == '[') {
                bracket = true;
            } else if (c == '{') {
                depth++;
            } else if (c == '}' && depth > 0) {
                depth--;
            } else if (c == ',' && depth == 0) {
                parts.add(globs.substring(start, i));
                start = i + 1;
            }
        }
        parts.add(globs.substring(start));
        return parts.stream().map(String::strip).filter(part -> !part.isEmpty()).toList();
    }

    /// Tells whether a file is searched.
    ///
    /// @param path the path of the file relative to the searched folder, with `/` as separator
    /// @return `true` if it is included and not excluded
    public boolean acceptsFile(final String path) {
        return (this.include.isEmpty() || this.include.stream().anyMatch(glob -> glob.matches(path)))
                && this.exclude.stream().noneMatch(glob -> glob.matches(path));
    }

    /// Tells whether a folder is entered. A glob such as `docs/**` excludes the folder `docs` itself.
    ///
    /// @param path the path of the folder relative to the searched folder, with `/` as separator
    /// @return `true` if it is not excluded
    public boolean acceptsFolder(final String path) {
        return this.exclude.stream().noneMatch(glob -> glob.matches(path) || glob.matches(path + "/"));
    }
}
