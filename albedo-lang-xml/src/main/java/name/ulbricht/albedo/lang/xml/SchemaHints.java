package name.ulbricht.albedo.lang.xml;

import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.regex.Pattern;

/// The schemas the root element of an XML text names with `xsi:noNamespaceSchemaLocation` and `xsi:schemaLocation`,
/// whatever prefix stands for the namespace of XML Schema instances.
final class SchemaHints {

    /// The namespace of the attributes that name schemas.
    static final String INSTANCE = "http://www.w3.org/2001/XMLSchema-instance";

    private static final Pattern TOKEN = Pattern.compile("[^ \\t\\r\\n]+");
    // a location with a scheme, such as http: or file:
    private static final Pattern SCHEME = Pattern.compile("[A-Za-z][A-Za-z0-9+.-]*:.*");

    private SchemaHints() {
    }

    /// A location of a schema in the text.
    ///
    /// @param location the location as written
    /// @param offset the index of its first character in the text
    record Hint(String location, int offset) {

        /// Returns the number of characters of the location in the text.
        ///
        /// @return the length
        int length() {
            return this.location.length();
        }
    }

    /// What the root element says about its schemas.
    ///
    /// @param hints the locations of schemas, in the order they are written
    /// @param unpaired the place of a `xsi:schemaLocation` whose last namespace has no location, if there is one
    record Found(List<Hint> hints, Optional<Hint> unpaired) {
    }

    /// Finds the schemas of a text.
    ///
    /// @param text a well-formed text
    /// @return the locations
    static Found find(final String text) {
        final var root = Markup.items(text).stream()
                .filter(item -> item.kind() == Markup.Kind.START || item.kind() == Markup.Kind.EMPTY).findFirst();
        if (root.isEmpty()) {
            return new Found(List.of(), Optional.empty());
        }
        final var attributes = Markup.attributes(text, root.get());
        final var prefixes = new HashSet<String>();
        for (final var attribute : attributes) {
            if (attribute.name().startsWith("xmlns:") && INSTANCE.equals(attribute.value())) {
                prefixes.add(attribute.name().substring(6));
            }
        }
        final var hints = new ArrayList<Hint>();
        Optional<Hint> unpaired = Optional.empty();
        for (final var attribute : attributes) {
            final var colon = attribute.name().indexOf(':');
            if (colon < 0 || !prefixes.contains(attribute.name().substring(0, colon))) {
                continue;
            }
            final var tokens = TOKEN.matcher(attribute.value()).results()
                    .map(token -> new Hint(token.group(), attribute.valueStart() + token.start())).toList();
            switch (attribute.name().substring(colon + 1)) {
                case "noNamespaceSchemaLocation" -> {
                    // one location, which may hold spaces
                    final var value = attribute.value();
                    final var start = value.length() - value.stripLeading().length();
                    if (!value.isBlank()) {
                        hints.add(new Hint(value.strip(), attribute.valueStart() + start));
                    }
                }
                case "schemaLocation" -> {
                    // pairs of a namespace and a location
                    for (var i = 1; i < tokens.size(); i += 2) {
                        hints.add(tokens.get(i));
                    }
                    if (tokens.size() % 2 != 0) {
                        unpaired = Optional.of(tokens.getLast());
                    }
                }
                default -> {
                    // another attribute of the namespace, such as xsi:type
                }
            }
        }
        return new Found(List.copyOf(hints), unpaired);
    }

    /// Returns the name of the file a location names in the folder of the text, if it names one there: a location with
    /// a scheme, such as `http:` or `file:`, an absolute one, and one in another folder name none.
    ///
    /// @param location the location as written, relative to the text
    /// @return the name of the file
    static Optional<String> fileName(final String location) {
        if (SCHEME.matcher(location).matches()) {
            return Optional.empty();
        }
        // a fragment or a query names no other file
        final var path = location.replaceFirst("[#?].*", "");
        String name;
        try {
            // a plus is no space in a location
            name = URLDecoder.decode(path.replace("+", "%2B"), StandardCharsets.UTF_8);
        } catch (IllegalArgumentException _) {
            return Optional.empty();
        }
        while (name.startsWith("./")) {
            name = name.substring(2);
        }
        if (name.isEmpty() || name.equals(".") || name.equals("..") || name.contains("/") || name.contains("\\")
                || name.contains(":")) {
            return Optional.empty();
        }
        return Optional.of(name);
    }
}
