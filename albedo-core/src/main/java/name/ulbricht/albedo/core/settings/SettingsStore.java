package name.ulbricht.albedo.core.settings;

import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Optional;
import java.util.prefs.BackingStoreException;
import java.util.prefs.Preferences;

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
    private static final String FILES = "files";
    private static final String SESSION = "session";
    private static final String FOLDER = "folder";
    private static final String SELECTED = "selected";
    private static final String LANGUAGES = "languages";
    private static final String FORMAT = "format";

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
        for (var i = 0; i < session.files().size(); i++) {
            final var file = session.files().get(i);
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

    private static Integer number(final String value) {
        try {
            return Integer.valueOf(value);
        } catch (NumberFormatException _) {
            return null;
        }
    }

    private static void put(final Preferences node, final String key, final Optional<Path> path) {
        if (path.isPresent()) {
            node.put(key, path.get().toString());
        } else {
            node.remove(key);
        }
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
