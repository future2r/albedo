package name.ulbricht.albedo.core.settings;

import java.util.Optional;
import java.util.prefs.Preferences;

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
}
