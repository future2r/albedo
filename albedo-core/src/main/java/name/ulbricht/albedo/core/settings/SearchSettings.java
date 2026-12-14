package name.ulbricht.albedo.core.settings;

import java.util.Objects;

import name.ulbricht.albedo.core.search.FileFilter;

/// How the search in files was set the last time.
///
/// @param matchCase `true` if the case of letters counts
/// @param wholeWord `true` if a match must be a whole word
/// @param regex `true` if the text is a regular expression
/// @param include the globs of the files to include
/// @param exclude the globs of the files and folders to exclude
/// @param shown `true` if the side shows the search instead of the folder
public record SearchSettings(boolean matchCase, boolean wholeWord, boolean regex, String include, String exclude,
        boolean shown) {

    /// Nothing switched, every file included, the build output excluded, and the folder shown.
    public static final SearchSettings DEFAULTS = new SearchSettings(false, false, false, "",
            FileFilter.DEFAULT_EXCLUDE, false);

    /// Checks the components.
    public SearchSettings {
        Objects.requireNonNull(include, "include");
        Objects.requireNonNull(exclude, "exclude");
    }
}
