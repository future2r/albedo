package name.ulbricht.albedo.core.testing;

import java.util.HashMap;
import java.util.Map;
import java.util.prefs.AbstractPreferences;

/// A preferences tree that lives in memory only, so tests never touch the real user preferences.
public final class InMemoryPreferences extends AbstractPreferences {

    private final Map<String, String> values = new HashMap<>();

    private InMemoryPreferences(final AbstractPreferences parent, final String name) {
        super(parent, name);
    }

    /// Creates the root of an empty tree.
    ///
    /// @return the root node
    public static InMemoryPreferences root() {
        return new InMemoryPreferences(null, "");
    }

    @Override
    protected void putSpi(final String key, final String value) {
        this.values.put(key, value);
    }

    @Override
    protected String getSpi(final String key) {
        return this.values.get(key);
    }

    @Override
    protected void removeSpi(final String key) {
        this.values.remove(key);
    }

    @Override
    protected String[] keysSpi() {
        return this.values.keySet().toArray(String[]::new);
    }

    @Override
    protected String[] childrenNamesSpi() {
        // AbstractPreferences keeps the created children itself; there are no others
        return new String[0];
    }

    @Override
    protected AbstractPreferences childSpi(final String name) {
        return new InMemoryPreferences(this, name);
    }

    @Override
    protected void removeNodeSpi() {
        this.values.clear();
    }

    @Override
    protected void flushSpi() {
        // nothing to write
    }

    @Override
    protected void syncSpi() {
        // nothing to read
    }
}
