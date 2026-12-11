package name.ulbricht.albedo.lang.properties;

import java.text.MessageFormat;
import java.util.ResourceBundle;

/// The texts of this module, in English and German, chosen by the default locale.
final class Texts {

    private static final String BUNDLE = "name.ulbricht.albedo.lang.properties.messages";

    private Texts() {
    }

    /// Returns a text.
    ///
    /// @param key the key of the text
    /// @return the text
    static String get(final String key) {
        return ResourceBundle.getBundle(BUNDLE).getString(key);
    }

    /// Returns a text with its placeholders replaced.
    ///
    /// @param key the key of the text
    /// @param arguments the values of the placeholders
    /// @return the text
    static String format(final String key, final Object... arguments) {
        return MessageFormat.format(get(key), arguments);
    }
}
