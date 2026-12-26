package name.ulbricht.albedo.core.settings;

import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Optional;
import java.util.OptionalDouble;
import java.util.OptionalInt;
import java.util.Set;
import java.util.TreeSet;
import java.util.prefs.BackingStoreException;
import java.util.prefs.Preferences;

import name.ulbricht.albedo.core.text.LineSeparator;
import name.ulbricht.albedo.spi.FormatOption;
import name.ulbricht.albedo.spi.FormatSettings;

/// Reads and writes the settings of Albedo in a preferences node.
///
/// Values that cannot be read, such as a constant that no longer exists, fall back to the default.
public final class SettingsStore {

    /// The path of the user's preferences node.
    public static final String NODE = "name/ulbricht/albedo";

    private static final String WINDOW = "window";
    private static final String X = "x";
    private static final String Y = "y";
    private static final String WIDTH = "width";
    private static final String HEIGHT = "height";
    private static final String MAXIMIZED = "maximized";
    private static final String SIDE_HIDDEN = "sideHidden";
    private static final String FILES = "files";
    private static final String SESSION = "session";
    private static final String RECENT = "recent";
    private static final String FOLDERS = "folders";
    private static final String FOLDER = "folder";
    private static final String SELECTED = "selected";
    private static final String LANGUAGES = "languages";
    private static final String FORMAT = "format";
    private static final String EDITOR = "editor";
    private static final String SEPARATOR = "separator";
    private static final String TAB_WIDTH = "tabWidth";
    private static final String INDENT = "indent";
    private static final String INDENT_SIZE = "indentSize";
    private static final String FONT_FAMILY = "fontFamily";
    private static final String FONT_SIZE = "fontSize";
    private static final String AUTO_CLOSE = "autoClose";
    private static final String FORMAT_ON_SAVE = "formatOnSave";
    private static final String INDENT_TABS = "tabs";
    private static final String INDENT_SPACES = "spaces";
    private static final String VIEW = "view";
    private static final String WRAP = "wrap";
    private static final String WHITESPACE = "whitespace";
    private static final String ZOOM = "zoom";
    private static final String SEARCH = "search";
    private static final String MATCH_CASE = "matchCase";
    private static final String WHOLE_WORD = "wholeWord";
    private static final String REGEX = "regex";
    private static final String INCLUDE = "include";
    private static final String EXCLUDE = "exclude";
    private static final String SHOWN = "shown";
    private static final String PLUGINS = "plugins";
    private static final String DISABLED = "disabled";

    private final Preferences node;

    /// Creates a store on a preferences node.
    ///
    /// @param node the node that holds the settings
    public SettingsStore(final Preferences node) {
        this.node = node;
    }

    /// Creates a store on the user's preferences node [#NODE].
    ///
    /// @return the store
    public static SettingsStore user() {
        return new SettingsStore(Preferences.userRoot().node(NODE));
    }

    /// Reads a setting that is one constant of an enum.
    ///
    /// @param <E> the type of the enum
    /// @param key the key of the setting
    /// @param defaultValue the value if the setting is missing or unknown
    /// @return the value
    public <E extends Enum<E>> E get(final String key, final E defaultValue) {
        final var name = this.node.get(key, null);
        if (name == null) {
            return defaultValue;
        }
        try {
            return Enum.valueOf(defaultValue.getDeclaringClass(), name);
        } catch (IllegalArgumentException _) {
            return defaultValue;
        }
    }

    /// Writes a setting that is one constant of an enum.
    ///
    /// @param key the key of the setting
    /// @param value the value
    public void put(final String key, final Enum<?> value) {
        this.node.put(key, value.name());
    }

    /// Reads the bounds of the main window.
    ///
    /// @return the bounds, or empty if none were stored or they are invalid
    public Optional<WindowBounds> windowBounds() {
        final var window = this.node.node(WINDOW);
        final var width = window.getDouble(WIDTH, 0);
        final var height = window.getDouble(HEIGHT, 0);
        if (!(width > 0 && height > 0)) {
            return Optional.empty();
        }
        return Optional.of(new WindowBounds(window.getDouble(X, 0), window.getDouble(Y, 0), width, height,
                window.getBoolean(MAXIMIZED, false)));
    }

    /// Returns the directories the file dialogs showed last.
    ///
    /// @return the directories, stored in the child node `files`
    public LastDirectories lastDirectories() {
        return new LastDirectories(this.node.node(FILES));
    }

    /// Returns the files that were opened or saved last.
    ///
    /// @return the files, stored in the child node `recent/files`
    public RecentPaths recentFiles() {
        return new RecentPaths(this.node.node(RECENT).node(FILES));
    }

    /// Returns the folders that were opened last.
    ///
    /// @return the folders, stored in the child node `recent/folders`
    public RecentPaths recentFolders() {
        return new RecentPaths(this.node.node(RECENT).node(FOLDERS));
    }

    /// Reads what was open when Albedo was closed last. Paths that are no longer valid are left out; whether the
    /// files still exist is not checked.
    ///
    /// @return the session, [Session#EMPTY] if none was stored
    public Session session() {
        final var session = this.node.node(SESSION);
        final var files = new ArrayList<Path>();
        final var languages = new HashMap<Path, String>();
        final var stored = session.node(FILES);
        final var chosen = session.node(LANGUAGES);
        for (var i = 0; stored.get(String.valueOf(i), null) != null; i++) {
            final var language = chosen.get(String.valueOf(i), null);
            path(stored.get(String.valueOf(i), null)).ifPresent(file -> {
                files.add(file);
                if (language != null) {
                    languages.put(file, language);
                }
            });
        }
        return new Session(path(session.get(FOLDER, null)), files, path(session.get(SELECTED, null)), languages);
    }

    /// Writes what is open, to open it again on the next start.
    ///
    /// @param session the folder and the files
    public void session(final Session session) {
        final var node = this.node.node(SESSION);
        put(node, FOLDER, session.folder());
        put(node, SELECTED, session.selected());
        final var files = node.node(FILES);
        final var languages = node.node(LANGUAGES);
        try {
            files.clear();
            languages.clear();
        } catch (BackingStoreException _) {
            // the keys are overwritten below; an old key behind the last file could remain
        }
        // the first number without a file ends the list, so a file left out has none
        final var kept = session.files().stream().filter(file -> fits(file.toString())).toList();
        for (var i = 0; i < kept.size(); i++) {
            final var file = kept.get(i);
            files.put(String.valueOf(i), file.toString());
            final var language = session.languages().get(file);
            if (language != null) {
                languages.put(String.valueOf(i), language);
            }
        }
    }

    /// Writes the bounds of the main window.
    ///
    /// @param bounds the bounds
    public void windowBounds(final WindowBounds bounds) {
        final var window = this.node.node(WINDOW);
        window.putDouble(X, bounds.x());
        window.putDouble(Y, bounds.y());
        window.putDouble(WIDTH, bounds.width());
        window.putDouble(HEIGHT, bounds.height());
        window.putBoolean(MAXIMIZED, bounds.maximized());
    }

    /// Reads whether the side of the main window, with the folder or the search, is hidden.
    ///
    /// @return `true` if it is hidden; `false` if it is shown or nothing was stored
    public boolean sideHidden() {
        return this.node.node(WINDOW).getBoolean(SIDE_HIDDEN, false);
    }

    /// Writes whether the side of the main window is hidden.
    ///
    /// @param hidden `true` if it is hidden
    public void sideHidden(final boolean hidden) {
        this.node.node(WINDOW).putBoolean(SIDE_HIDDEN, hidden);
    }

    /// Reads the values the user chose for the options of the formatter of a language.
    ///
    /// @param language the identifier of the language
    /// @param options the options of its formatter
    /// @return the settings; an option without a stored value has its default
    public FormatSettings formatSettings(final String language, final List<FormatOption<?>> options) {
        final var node = this.node.node(FORMAT).node(language);
        final var values = new HashMap<String, Object>();
        for (final var option : options) {
            final var stored = node.get(option.id(), null);
            if (stored == null) {
                continue;
            }
            final Object value = switch (option.defaultValue()) {
                case Boolean _ -> Boolean.parseBoolean(stored);
                case Integer _ -> number(stored);
                default -> null;
            };
            if (option.accepts(value)) {
                values.put(option.id(), value);
            }
        }
        return new FormatSettings(values);
    }

    /// Writes the values the user chose for the options of the formatter of a language.
    ///
    /// @param language the identifier of the language
    /// @param options the options of its formatter
    /// @param settings the values
    public void formatSettings(final String language, final List<FormatOption<?>> options,
            final FormatSettings settings) {
        final var node = this.node.node(FORMAT).node(language);
        for (final var option : options) {
            node.put(option.id(), String.valueOf(settings.get(option)));
        }
    }

    /// Reads what the user chose for every editor, in the child node `editor`.
    ///
    /// @return the settings; a value that is missing or invalid has its default
    public EditorSettings editorSettings() {
        final var node = this.node.node(EDITOR);
        final var separator = Optional.ofNullable(node.get(SEPARATOR, null)).flatMap(name -> {
            try {
                return Optional.of(LineSeparator.valueOf(name));
            } catch (IllegalArgumentException _) {
                return Optional.empty();
            }
        });
        final var width = Optional.ofNullable(number(node.get(TAB_WIDTH, null)))
                .filter(EditorSettings::validTabWidth);
        final var size = Optional.ofNullable(number(node.get(INDENT_SIZE, null)))
                .filter(count -> count >= IndentChoice.MIN_SPACES && count <= IndentChoice.MAX_SPACES);
        final var indent = switch (node.get(INDENT, "")) {
            case INDENT_TABS -> IndentChoice.TABS;
            case INDENT_SPACES -> size.map(IndentChoice::spaces).orElse(IndentChoice.LANGUAGE);
            default -> IndentChoice.LANGUAGE;
        };
        final var family = Optional.ofNullable(node.get(FONT_FAMILY, null)).filter(name -> !name.isBlank());
        final var fontSize = Optional.ofNullable(decimal(node.get(FONT_SIZE, null)))
                .filter(EditorSettings::validFontSize);
        return new EditorSettings(separator, width.map(OptionalInt::of).orElse(OptionalInt.empty()), indent, family,
                fontSize.map(OptionalDouble::of).orElse(OptionalDouble.empty()), node.getBoolean(AUTO_CLOSE, true),
                node.getBoolean(FORMAT_ON_SAVE, false));
    }

    /// Writes what the user chose for every editor; a value that is empty is removed.
    ///
    /// @param settings the settings
    public void editorSettings(final EditorSettings settings) {
        final var node = this.node.node(EDITOR);
        put(node, SEPARATOR, settings.newFileSeparator().map(Enum::name));
        if (settings.tabWidth().isPresent()) {
            node.putInt(TAB_WIDTH, settings.tabWidth().getAsInt());
        } else {
            node.remove(TAB_WIDTH);
        }
        switch (settings.indent()) {
            case IndentChoice.FollowLanguage _ -> {
                node.remove(INDENT);
                node.remove(INDENT_SIZE);
            }
            case IndentChoice.Tabs _ -> {
                node.put(INDENT, INDENT_TABS);
                node.remove(INDENT_SIZE);
            }
            case IndentChoice.Spaces(final var count) -> {
                node.put(INDENT, INDENT_SPACES);
                node.putInt(INDENT_SIZE, count);
            }
        }
        put(node, FONT_FAMILY, settings.fontFamily());
        if (settings.fontSize().isPresent()) {
            node.putDouble(FONT_SIZE, settings.fontSize().getAsDouble());
        } else {
            node.remove(FONT_SIZE);
        }
        if (settings.autoClose()) {
            node.remove(AUTO_CLOSE);
        } else {
            node.putBoolean(AUTO_CLOSE, false);
        }
        if (settings.formatOnSave()) {
            node.putBoolean(FORMAT_ON_SAVE, true);
        } else {
            node.remove(FORMAT_ON_SAVE);
        }
    }

    /// Reads how the editors show their text, in the child node `view`.
    ///
    /// @return the settings; a value that is missing or invalid has its default
    public ViewSettings viewSettings() {
        final var node = this.node.node(VIEW);
        final var zoom = Optional.ofNullable(number(node.get(ZOOM, null))).filter(ViewSettings::validZoom)
                .orElse(ViewSettings.DEFAULT_ZOOM);
        return new ViewSettings(node.getBoolean(WRAP, false), node.getBoolean(WHITESPACE, false), zoom);
    }

    /// Writes how the editors show their text.
    ///
    /// @param settings the settings
    public void viewSettings(final ViewSettings settings) {
        final var node = this.node.node(VIEW);
        node.putBoolean(WRAP, settings.wrap());
        node.putBoolean(WHITESPACE, settings.whitespace());
        node.putInt(ZOOM, settings.zoom());
    }

    /// Reads how the search in files was set, in the child node `search`.
    ///
    /// @return the settings; a value that was never written has its value in [SearchSettings#DEFAULTS]
    public SearchSettings searchSettings() {
        final var defaults = SearchSettings.DEFAULTS;
        final var node = this.node.node(SEARCH);
        return new SearchSettings(node.getBoolean(MATCH_CASE, defaults.matchCase()),
                node.getBoolean(WHOLE_WORD, defaults.wholeWord()), node.getBoolean(REGEX, defaults.regex()),
                node.get(INCLUDE, defaults.include()), node.get(EXCLUDE, defaults.exclude()),
                node.getBoolean(SHOWN, defaults.shown()));
    }

    /// Writes how the search in files is set; globs longer than the preferences can keep are not remembered.
    ///
    /// @param settings the settings
    public void searchSettings(final SearchSettings settings) {
        final var node = this.node.node(SEARCH);
        node.putBoolean(MATCH_CASE, settings.matchCase());
        node.putBoolean(WHOLE_WORD, settings.wholeWord());
        node.putBoolean(REGEX, settings.regex());
        put(node, INCLUDE, Optional.of(settings.include()));
        put(node, EXCLUDE, Optional.of(settings.exclude()));
        node.putBoolean(SHOWN, settings.shown());
    }

    /// Reads which plugins the user switched off.
    ///
    /// @return the file names of the plugins in the plugin folder, stored one per key in the child node
    ///     `plugins/disabled`
    public Set<String> disabledPlugins() {
        final var node = this.node.node(PLUGINS).node(DISABLED);
        final var names = new TreeSet<String>();
        for (var i = 0; node.get(String.valueOf(i), null) != null; i++) {
            names.add(node.get(String.valueOf(i), null));
        }
        return names;
    }

    /// Writes which plugins the user switched off; each name is a value of its own, so there may be any number.
    ///
    /// @param fileNames the file names of the plugins in the plugin folder
    public void disabledPlugins(final Set<String> fileNames) {
        final var node = this.node.node(PLUGINS).node(DISABLED);
        try {
            node.clear();
        } catch (BackingStoreException _) {
            // the keys are overwritten below; an old key behind the last name could remain
        }
        var i = 0;
        for (final var name : new TreeSet<>(fileNames)) {
            node.put(String.valueOf(i++), name);
        }
    }

    private static Double decimal(final String value) {
        if (value == null) {
            return null;
        }
        try {
            final var number = Double.valueOf(value);
            return number.isNaN() ? null : number;
        } catch (NumberFormatException _) {
            return null;
        }
    }

    private static Integer number(final String value) {
        try {
            return Integer.valueOf(value);
        } catch (NumberFormatException _) {
            return null;
        }
    }

    /// Writes a value, or removes it if there is none or it is longer than the preferences can keep.
    ///
    /// @param node the node
    /// @param key the key
    /// @param value the value
    static void put(final Preferences node, final String key, final Optional<?> value) {
        value.map(Object::toString).filter(SettingsStore::fits)
                .ifPresentOrElse(text -> node.put(key, text), () -> node.remove(key));
    }

    private static boolean fits(final String value) {
        return value.length() <= Preferences.MAX_VALUE_LENGTH;
    }

    private static Optional<Path> path(final String value) {
        if (value == null) {
            return Optional.empty();
        }
        try {
            return Optional.of(Path.of(value));
        } catch (InvalidPathException _) {
            return Optional.empty();
        }
    }
}
