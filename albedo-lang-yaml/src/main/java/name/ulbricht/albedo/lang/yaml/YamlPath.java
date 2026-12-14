package name.ulbricht.albedo.lang.yaml;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

/// Finds and writes the path of a node in a YAML text, as `yq` writes it, such as `.jobs.build.steps[2].run`.
///
/// A key of letters, digits and `_` that does not start with a digit follows a dot; any other key stands in double
/// quotes, as in `."two words"` or `."runs-on"`, since `-` would be read as a minus; and an index of a sequence stands
/// in brackets. The root is `.`.
final class YamlPath {

    private static final Pattern IDENTIFIER = Pattern.compile("[A-Za-z_][A-Za-z0-9_]*");

    private YamlPath() {
    }

    /// A step of a path.
    ///
    /// @param name the key, or the index of an item
    /// @param index whether the step is the index of an item
    record Step(String name, boolean index) {
    }

    /// Returns the path at a position: the keys and items that hold it, in the document that holds it.
    ///
    /// @param text the text; lines are separated by `\n`
    /// @param caret the index of the position
    /// @return the path, `.` if no key or item holds the position
    static String at(final String text, final int caret) {
        final var steps = new ArrayList<Step>();
        Node.Document document = null;
        for (final var candidate : Parser.parse(text).documents()) {
            if (candidate.start() <= caret) {
                document = candidate;
            }
        }
        var node = document != null ? document.root() : null;
        while (node != null) {
            node = switch (node) {
                case Node.Mapping mapping -> {
                    final var entry = mapping.entries().stream()
                            .filter(candidate -> candidate.start() <= caret && caret <= candidate.end())
                            .reduce((first, second) -> second);
                    entry.ifPresent(found -> steps.add(new Step(name(text, found.key()), false)));
                    yield entry.map(Node.Entry::value).orElse(null);
                }
                case Node.Sequence sequence -> {
                    // where one item ends and the next starts, the later one holds the caret
                    var found = -1;
                    for (var index = 0; index < sequence.items().size(); index++) {
                        final var item = sequence.items().get(index);
                        if (item.start() <= caret && caret <= item.end()) {
                            found = index;
                        }
                    }
                    if (found < 0) {
                        yield null;
                    }
                    steps.add(new Step(String.valueOf(found), true));
                    yield sequence.items().get(found).value();
                }
                default -> null;
            };
        }
        return write(steps);
    }

    /// Returns the name of a key as the path and the structure show it.
    ///
    /// @param text the text
    /// @param key the key
    /// @return the value of a scalar, otherwise the key as written, on one line
    static String name(final String text, final Node key) {
        if (key instanceof final Node.Scalar scalar && scalar.style() != Node.Style.EMPTY) {
            return scalar.value();
        }
        return text.substring(key.start(), key.end()).replaceAll("\\s+", " ").strip();
    }

    /// Writes a path.
    ///
    /// @param steps the steps from the root
    /// @return the path
    static String write(final List<Step> steps) {
        if (steps.isEmpty()) {
            return ".";
        }
        final var path = new StringBuilder();
        for (final var step : steps) {
            if (step.index()) {
                path.append('[').append(step.name()).append(']');
            } else if (IDENTIFIER.matcher(step.name()).matches()) {
                path.append('.').append(step.name());
            } else {
                path.append(".\"").append(step.name().replace("\\", "\\\\").replace("\"", "\\\"")).append('"');
            }
        }
        return path.toString();
    }
}
