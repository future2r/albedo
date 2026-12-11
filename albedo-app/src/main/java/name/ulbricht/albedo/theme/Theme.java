package name.ulbricht.albedo.theme;

import java.util.Locale;

import name.ulbricht.albedo.Messages;

/// The colour theme chosen by the user.
public enum Theme {

    /// Follow the light or dark setting of the operating system.
    SYSTEM,

    /// Always light.
    LIGHT,

    /// Always dark.
    DARK;

    /// Returns the name shown in the menu.
    ///
    /// @return the localized name
    public String displayName() {
        return Messages.get("theme." + name().toLowerCase(Locale.ROOT));
    }
}
