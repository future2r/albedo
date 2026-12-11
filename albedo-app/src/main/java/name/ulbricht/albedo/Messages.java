package name.ulbricht.albedo;

import java.text.MessageFormat;
import java.util.ResourceBundle;

/// The texts of the user interface, in English (`messages.properties`) and German
/// (`messages_de.properties`), chosen by the default locale.
public final class Messages {

    private static final String BUNDLE = "name.ulbricht.albedo.messages";

    private Messages() {
    }

    /// Returns a text.
    ///
    /// @param key the key of the text
    /// @return the text in the language of the default locale
    public static String get(final String key) {
        return bundle().getString(key);
    }

    /// Returns the texts, for the `%key` references of the FXML files.
    ///
    /// @return the texts in the language of the default locale
    public static ResourceBundle bundle() {
        // ResourceBundle caches the bundles per locale, so a changed default locale takes effect
        return ResourceBundle.getBundle(BUNDLE);
    }

    /// Returns a text with its placeholders `{0}`, `{1}`, … replaced.
    ///
    /// @param key the key of the text
    /// @param arguments the values of the placeholders
    /// @return the formatted text
    public static String format(final String key, final Object... arguments) {
        return MessageFormat.format(get(key), arguments);
    }
}
