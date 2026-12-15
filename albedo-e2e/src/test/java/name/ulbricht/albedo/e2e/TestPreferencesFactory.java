package name.ulbricht.albedo.e2e;

import java.util.prefs.Preferences;
import java.util.prefs.PreferencesFactory;

import name.ulbricht.albedo.core.testing.InMemoryPreferences;

/// Keeps all preferences of the JVM in memory, so that the application under test neither reads nor changes the
/// settings of the user. The system property `java.util.prefs.PreferencesFactory` names this class.
public final class TestPreferencesFactory implements PreferencesFactory {

    private static final Preferences SYSTEM = InMemoryPreferences.root();
    private static final Preferences USER = InMemoryPreferences.root();

    /// Created by [Preferences].
    public TestPreferencesFactory() {
    }

    @Override
    public Preferences systemRoot() {
        return SYSTEM;
    }

    @Override
    public Preferences userRoot() {
        return USER;
    }
}
