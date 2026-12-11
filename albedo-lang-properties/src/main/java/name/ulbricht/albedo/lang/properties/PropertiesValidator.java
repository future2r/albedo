package name.ulbricht.albedo.lang.properties;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;

import name.ulbricht.albedo.spi.Diagnostic;
import name.ulbricht.albedo.spi.Severity;
import name.ulbricht.albedo.spi.Validator;

/// Marks malformed Unicode escapes, which `Properties.load` rejects, and keys that appear twice, of which only
/// the last one counts.
final class PropertiesValidator implements Validator {

    @Override
    public List<Diagnostic> validate(final String text) {
        final var diagnostics = new ArrayList<Diagnostic>();
        final var keys = new HashMap<String, Integer>();
        for (final var entry : Entries.parse(text)) {
            if (!(entry instanceof final Entries.Property property)) {
                continue;
            }
            final var logical = property.logical();
            for (var index = 0; index < logical.length(); index++) {
                if (logical.charAt(index) != '\\') {
                    continue;
                }
                final var length = Syntax.escapeLength(logical, index);
                if (Syntax.isMalformed(logical, index)) {
                    diagnostics.add(new Diagnostic(property.offset(index), length, Severity.ERROR,
                            Texts.get("diagnostic.escape")));
                }
                index += length - 1;
            }
            final var key = Syntax.unescape(property.rawKey());
            final var first = keys.putIfAbsent(key, property.firstLine());
            if (first != null) {
                final var firstLine = property.pieces().getFirst().text().length();
                final var shown = Math.max(1, Math.min(property.keyEnd(), firstLine));
                diagnostics.add(new Diagnostic(property.offset(0), shown, Severity.WARNING,
                        Texts.format("diagnostic.duplicate", key, String.valueOf(first + 1))));
            }
        }
        diagnostics.sort((a, b) -> Integer.compare(a.offset(), b.offset()));
        return List.copyOf(diagnostics);
    }
}
