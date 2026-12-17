package name.ulbricht.albedo.lang.properties;

import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;

/// The files of a resource bundle, named as `java.util.ResourceBundle` names them: the base name, then the language,
/// script, country and variant, each after an underscore, such as `messages_de_CH.properties`.
final class Bundles {

    /// The extension of the files of a bundle.
    static final String EXTENSION = ".properties";

    private static final Set<String> LANGUAGES = Set.of(Locale.getISOLanguages());
    private static final Set<String> COUNTRIES = Set.of(Locale.getISOCountries());
    private static final Pattern LANGUAGE3 = Pattern.compile("[a-z]{3}");
    private static final Pattern SCRIPT = Pattern.compile("[A-Z][a-z]{3}");
    private static final Pattern AREA = Pattern.compile("[0-9]{3}");
    private static final Pattern VARIANT = Pattern.compile("[A-Za-z0-9]+");

    private Bundles() {
    }

    /// Returns the base name of a file of a bundle.
    ///
    /// @param fileName the file name
    /// @return the base name, without the locale and the extension; empty if it is no Properties file
    static Optional<String> baseName(final String fileName) {
        if (!fileName.toLowerCase(Locale.ROOT).endsWith(EXTENSION) || fileName.length() == EXTENSION.length()) {
            return Optional.empty();
        }
        final var parts = parts(fileName);
        return Optional.of(String.join("_", parts.subList(0, localeStart(parts))));
    }

    /// Tells whether a file of a bundle is for a country, an area or a variant of a language whose own file exists,
    /// such as `messages_de_CH.properties` next to `messages_de.properties`. Such a file needs only the keys that
    /// differ, since a program finds the others in the file of the language.
    ///
    /// @param fileName the name of the file, a Properties file
    /// @param files the names of the files in its folder
    /// @return `true` if the file of its language, or of its language and script, is among the files
    static boolean hasLanguageFile(final String fileName, final Collection<String> files) {
        final var parts = parts(fileName);
        final var start = localeStart(parts);
        var end = start + 1;
        if (end < parts.size() && SCRIPT.matcher(parts.get(end)).matches()) {
            end++;
        }
        return end < parts.size() && (files.contains(String.join("_", parts.subList(0, start + 1)) + EXTENSION)
                || files.contains(String.join("_", parts.subList(0, end)) + EXTENSION));
    }

    private static List<String> parts(final String fileName) {
        return List.of(fileName.substring(0, fileName.length() - EXTENSION.length()).split("_", -1));
    }

    // the first part after the base name that is a language starts the locale; the rest must fit after it
    private static int localeStart(final List<String> parts) {
        for (var start = 1; start < parts.size(); start++) {
            if (isLanguage(parts.get(start)) && isLocale(parts.subList(start + 1, parts.size()))) {
                return start;
            }
        }
        return parts.size();
    }

    /// Returns the other files of the bundle of a file.
    ///
    /// @param fileName the file name
    /// @param siblings the names of the other files in its folder
    /// @return the names of the other files of its bundle, in the order of the siblings; empty if it is in no bundle
    static List<String> others(final String fileName, final List<String> siblings) {
        final var base = baseName(fileName);
        if (base.isEmpty()) {
            return List.of();
        }
        return siblings.stream().filter(name -> !name.equals(fileName) && baseName(name).equals(base)).toList();
    }

    // a language code of two letters, or of three letters that the locale data of the JDK knows, such as fil or yue
    private static boolean isLanguage(final String code) {
        return LANGUAGES.contains(code) || LANGUAGE3.matcher(code).matches()
                && !Locale.of(code).getDisplayLanguage(Locale.ENGLISH).equals(code);
    }

    // what may follow the language: a script, then a country or area, then a variant, each one optional; a variant
    // needs a country or area before it, which may be empty, as in messages_de__POSIX, and may have several parts
    private static boolean isLocale(final List<String> rest) {
        var index = 0;
        if (index < rest.size() && SCRIPT.matcher(rest.get(index)).matches()) {
            index++;
        }
        if (index == rest.size()) {
            return true;
        }
        final var country = rest.get(index);
        if (!COUNTRIES.contains(country) && !AREA.matcher(country).matches()
                && !(country.isEmpty() && index + 1 < rest.size())) {
            return false;
        }
        return rest.subList(index + 1, rest.size()).stream().allMatch(part -> VARIANT.matcher(part).matches());
    }
}
