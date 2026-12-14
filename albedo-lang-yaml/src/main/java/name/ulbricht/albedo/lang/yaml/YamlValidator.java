package name.ulbricht.albedo.lang.yaml;

import java.util.List;

import name.ulbricht.albedo.spi.Diagnostic;
import name.ulbricht.albedo.spi.Validator;

/// Checks a YAML text with the [Parser]: tabs in the indentation, lines whose indentation fits no level, keys without
/// `:`, mappings and sequences on the line of a key, keys that a mapping has twice, strings without their closing
/// quote, unknown escapes, brackets that are not closed or close nothing, aliases of unknown anchors and directives.
/// Anchors defined twice and unknown directives are warnings. Most problems bring quick fixes.
final class YamlValidator implements Validator {

    @Override
    public List<Diagnostic> validate(final String text) {
        return Parser.parse(text).diagnostics();
    }
}
