package name.ulbricht.albedo.lang.log;

import java.util.ResourceBundle;

/// The texts of this module, in English and German, chosen by the default locale.
final class Texts {

    private static final String BUNDLE = "name.ulbricht.albedo.lang.log.messages";

    private Texts() {
    }

    /// Returns a text.
    ///
    /// @param key the key of the text
    /// @return the text
    static String get(final String key) {
        return ResourceBundle.getBundle(BUNDLE).getString(key);
    }
}
