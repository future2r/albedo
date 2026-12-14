package name.ulbricht.albedo.core.editorconfig;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/// One EditorConfig file: whether it is the root, and its sections in order.
///
/// Lines are trimmed; blank lines and lines that start with `#` or `;` are comments. `[glob]` starts a section,
/// `key = value` sets a property; keys are case-insensitive. Lines before the first section are the preamble, of
/// which only `root` counts. Any other line is skipped.
///
/// @param root `true` if the search for EditorConfig files stops at this one
/// @param sections the sections, in the order of the file
record EditorConfigFile(boolean root, List<Section> sections) {

    /// Copies the sections.
    EditorConfigFile {
        sections = List.copyOf(sections);
    }

    /// Parses the text of an EditorConfig file.
    ///
    /// @param text the text
    /// @return the file
    static EditorConfigFile parse(final String text) {
        var root = false;
        final var sections = new ArrayList<Section>();
        String glob = null;
        var pairs = new LinkedHashMap<String, String>();
        final var body = text.startsWith("\uFEFF") ? text.substring(1) : text;
        for (final var raw : body.split("\r\n|\r|\n", -1)) {
            final var line = raw.strip();
            if (line.isEmpty() || line.startsWith("#") || line.startsWith(";")) {
                continue;
            }
            if (line.startsWith("[") && line.endsWith("]") && line.length() > 2) {
                if (glob != null) {
                    sections.add(new Section(Glob.of(glob), pairs));
                }
                glob = line.substring(1, line.length() - 1);
                pairs = new LinkedHashMap<>();
                continue;
            }
            final var equals = line.indexOf('=');
            if (equals <= 0) {
                continue;
            }
            final var key = line.substring(0, equals).strip().toLowerCase(Locale.ROOT);
            final var value = line.substring(equals + 1).strip();
            if (key.isEmpty()) {
                continue;
            }
            if (glob == null) {
                if (key.equals("root")) {
                    root = value.equalsIgnoreCase("true");
                }
            } else {
                pairs.put(key, value);
            }
        }
        if (glob != null) {
            sections.add(new Section(Glob.of(glob), pairs));
        }
        return new EditorConfigFile(root, sections);
    }

    /// A section: a glob and the properties of the files that match it.
    ///
    /// @param glob the glob
    /// @param pairs the properties in the order of the file, keys in lower case
    record Section(Glob glob, Map<String, String> pairs) {

        /// Copies the properties.
        Section {
            pairs = Collections.unmodifiableMap(new LinkedHashMap<>(pairs));
        }

        /// Tells whether the section applies to a file.
        ///
        /// @param path the path of the file relative to the folder of the EditorConfig file, with `/`
        /// @return `true` if the glob matches it
        boolean matches(final String path) {
            return this.glob.matches(path);
        }
    }
}
