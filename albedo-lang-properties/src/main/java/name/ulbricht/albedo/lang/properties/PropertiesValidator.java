package name.ulbricht.albedo.lang.properties;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import name.ulbricht.albedo.spi.Diagnostic;
import name.ulbricht.albedo.spi.Fix;
import name.ulbricht.albedo.spi.Severity;
import name.ulbricht.albedo.spi.ValidationContext;
import name.ulbricht.albedo.spi.Validator;

/// Marks malformed Unicode escapes, which `Properties.load` rejects, and keys that appear twice, of which only
/// the last one counts. A file of a resource bundle, such as `messages_de.properties` next to `messages.properties`,
/// is also compared with the other files of its bundle that share a key with it or have none: each of them should
/// have the same keys. Only a file for a country, such as `messages_de_CH.properties`, may lack keys if the file of its
/// language exists, where a program finds them.
final class PropertiesValidator implements Validator {

    // how many missing keys a warning names
    private static final int NAMED = 10;

    @Override
    public List<Diagnostic> validate(final String text) {
        return validate(text, Entries.parse(text));
    }

    private static List<Diagnostic> validate(final String text, final List<Entries.Entry> entries) {
        final var diagnostics = new ArrayList<Diagnostic>();
        final var keys = new HashMap<String, Entries.Property>();
        for (final var entry : entries) {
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
                    // a second backslash makes the characters plain text, as Properties.load reads them then
                    diagnostics.add(new Diagnostic(property.offset(index), length, Severity.ERROR,
                            Texts.get("diagnostic.escape"))
                            .withFixes(Fix.insert(Texts.get("fix.escape"), property.offset(index), "\\")));
                }
                index += length - 1;
            }
            final var key = Syntax.unescape(property.rawKey());
            final var first = keys.putIfAbsent(key, property);
            if (first != null) {
                final var line = String.valueOf(first.firstLine() + 1);
                diagnostics.add(atKey(property, Severity.WARNING, Texts.format("diagnostic.duplicate", key, line))
                        .withFixes(remove(text, property, Texts.get("fix.removeEntry")),
                                remove(text, first, Texts.format("fix.removeFirst", line))));
            }
        }
        diagnostics.sort((a, b) -> Integer.compare(a.offset(), b.offset()));
        return List.copyOf(diagnostics);
    }

    /// Checks the text, and compares its keys with those of the other files of its bundle in the same folder: a key
    /// that another file lacks is marked where it is, and the keys of another file that this one lacks are named at
    /// the start of the text, one warning for each file. A file that cannot be read, or that shares no key with this
    /// one although both have keys, is left out. What a file for a country lacks is no problem if the file of its
    /// language exists, but a key that only the file for the country has is one.
    @Override
    public List<Diagnostic> validate(final String text, final ValidationContext context) {
        final var entries = Entries.parse(text);
        final var own = validate(text, entries);
        final var fileName = context.fileName();
        if (fileName.isEmpty() || Bundles.baseName(fileName.get()).isEmpty()) {
            return own;
        }
        final var others = Bundles.others(fileName.get(), context.siblings());
        if (others.isEmpty()) {
            return own;
        }
        final var properties = properties(entries);
        final var diagnostics = new ArrayList<>(own);
        final var missingIn = new LinkedHashMap<String, List<String>>();
        final var start = start(text);
        final var folder = new HashSet<>(context.siblings());
        folder.add(fileName.get());
        final var mayLackKeys = Bundles.hasLanguageFile(fileName.get(), folder);
        for (final var other : others) {
            final var read = context.read(other);
            if (read.isEmpty()) {
                continue;
            }
            final var otherProperties = properties(Entries.parse(read.get()));
            final var keys = otherProperties.keySet();
            if (!related(properties.keySet(), keys)) {
                continue;
            }
            if (!Bundles.hasLanguageFile(other, folder)) {
                properties.keySet().stream().filter(key -> !keys.contains(key))
                        .forEach(key -> missingIn.computeIfAbsent(key, _ -> new ArrayList<>()).add(other));
            }
            final var missing = mayLackKeys ? List.<String>of()
                    : keys.stream().filter(key -> !properties.containsKey(key)).toList();
            if (!missing.isEmpty()) {
                diagnostics.add(new Diagnostic(start, 0, Severity.WARNING,
                        Texts.format("diagnostic.missingHere", other, names(missing)))
                        .withFixes(append(text, entries, missing.stream().map(otherProperties::get).toList(),
                                Texts.format("fix.addMissing", other))));
            }
        }
        missingIn.forEach((key, files) -> diagnostics.add(atKey(properties.get(key), Severity.WARNING,
                Texts.format("diagnostic.missingIn", key, String.join(", ", files)))));
        diagnostics.sort((a, b) -> Integer.compare(a.offset(), b.offset()));
        return List.copyOf(diagnostics);
    }

    // two files belong together if they share a key, or if one of them has none yet, such as a new translation; so a
    // file whose name only looks like one of a bundle, such as config_id next to config, is left alone
    private static boolean related(final Set<String> own, final Set<String> other) {
        return own.isEmpty() || other.isEmpty() || own.stream().anyMatch(other::contains);
    }

    // the first property of each key, in the order of the text
    private static Map<String, Entries.Property> properties(final List<Entries.Entry> entries) {
        final var properties = new LinkedHashMap<String, Entries.Property>();
        for (final var entry : entries) {
            if (entry instanceof final Entries.Property property) {
                properties.putIfAbsent(Syntax.unescape(property.rawKey()), property);
            }
        }
        return properties;
    }

    // where a warning about the whole file goes: the start of its first line that is not blank, so it can be seen
    private static int start(final String text) {
        final var lines = text.split("\n", -1);
        var offset = 0;
        for (final var line : lines) {
            if (!line.isBlank()) {
                return offset + Syntax.skipWhitespace(line, 0);
            }
            offset += line.length() + 1;
        }
        return 0;
    }

    private static String names(final List<String> keys) {
        final var list = String.join(", ", keys.subList(0, Math.min(NAMED, keys.size())));
        return keys.size() > NAMED
                ? Texts.format("diagnostic.missingHere.more", list, String.valueOf(keys.size() - NAMED))
                : list;
    }

    // removes the lines of a property; an empty line that ended it stays, but lines before it that hold only a
    // backslash go too, with the blank lines below them, if they would end the text, where such a line is an empty key
    private static Fix remove(final String text, final Entries.Property property, final String title) {
        final var pieces = property.pieces();
        var lines = pieces.size();
        if (lines > 1 && pieces.getLast().text().isEmpty() && !pieces.getLast().joined()) {
            lines--;
        }
        var start = text.lastIndexOf('\n', pieces.getFirst().offset() - 1) + 1;
        final var separator = text.indexOf('\n', pieces.get(lines - 1).offset());
        if (separator < 0 || separator + 1 == text.length()) {
            var above = start;
            while (above > 0) {
                final var before = text.lastIndexOf('\n', above - 2) + 1;
                final var line = text.substring(before, above - 1);
                final var content = line.substring(Syntax.skipWhitespace(line, 0));
                if (content.equals("\\")) {
                    start = before;
                } else if (!content.isEmpty()) {
                    break;
                }
                above = before;
            }
        }
        if (separator < 0) {
            // the last line of the text: the line separator before it goes with it
            final var before = Math.max(0, start - 1);
            return Fix.delete(title, before, text.length() - before);
        }
        return Fix.delete(title, start, separator + 1 - start);
    }

    // adds properties of another file at the end of the text, with their values, as `key = value`; a backslash at the
    // end of the text, which joins nothing there, goes, or it would join them to the last value
    private static Fix append(final String text, final List<Entries.Entry> entries,
            final List<Entries.Property> properties, final String title) {
        final var end = danglingBackslash(text, entries);
        final var added = new StringBuilder(end < text.length() ? text.substring(end + 1) : "");
        if (!text.isEmpty() && !text.endsWith("\n")) {
            added.append('\n');
        }
        for (final var property : properties) {
            final var logical = property.logical();
            added.append(property.rawKey()).append(" = ").append(logical.substring(property.valueStart()))
                    .append('\n');
        }
        return Fix.replace(title, end, text.length() - end, added.toString());
    }

    // the offset of a backslash at the end of the last property that would join a line added to the text, or the length
    // of the text if there is none
    private static int danglingBackslash(final String text, final List<Entries.Entry> entries) {
        if (!(entries.getLast() instanceof final Entries.Property property)) {
            return text.length();
        }
        for (final var piece : property.pieces()) {
            final var end = piece.offset() + piece.text().length();
            if (piece.joined() && (end + 1 == text.length() || end + 2 == text.length() && text.endsWith("\n"))) {
                return end;
            }
        }
        return text.length();
    }

    // a warning on the key of a property, as far as it lies on its first line
    private static Diagnostic atKey(final Entries.Property property, final Severity severity, final String message) {
        final var firstLine = property.pieces().getFirst().text().length();
        final var shown = Math.max(1, Math.min(property.keyEnd(), firstLine));
        return new Diagnostic(property.offset(0), shown, severity, message);
    }
}
