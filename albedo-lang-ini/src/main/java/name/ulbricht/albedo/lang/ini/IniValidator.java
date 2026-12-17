package name.ulbricht.albedo.lang.ini;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;

import name.ulbricht.albedo.spi.Diagnostic;
import name.ulbricht.albedo.spi.Fix;
import name.ulbricht.albedo.spi.Severity;
import name.ulbricht.albedo.spi.Validator;

/// Checks an INI or EditorConfig text.
///
/// In both dialects a line that is neither a comment, a section nor an entry is an error, and so is a section without
/// its `]`, with text after it or without a name; a key that a section has twice is a warning. In INI files a line in
/// which a value goes on is fine, and a section that appears twice is a warning too. EditorConfig files are also
/// checked against the specification: `root` counts only before the first section and nothing else does there, the
/// values of known properties must be valid, a key that is close to a known property is probably misspelt, and a `[`
/// or `{` of a glob should be closed.
final class IniValidator implements Validator {

    private final Dialect dialect;

    /// Creates a validator.
    ///
    /// @param dialect the dialect
    IniValidator(final Dialect dialect) {
        this.dialect = dialect;
    }

    @Override
    public List<Diagnostic> validate(final String text) {
        final var lines = IniLines.parse(text, this.dialect);
        final var diagnostics = new ArrayList<Diagnostic>();
        final var sections = new HashMap<String, IniLines.Section>();
        for (final var line : lines) {
            switch (line) {
                case IniLines.Invalid invalid -> diagnostics.add(invalid(text, invalid));
                case IniLines.Section section -> {
                    checkSection(section, diagnostics);
                    if (this.dialect.uniqueSections() && !section.name().isBlank()) {
                        final var first = sections.putIfAbsent(IniLines.normalize(section.name()), section);
                        if (first != null) {
                            diagnostics.add(new Diagnostic(section.nameStart(),
                                    section.nameEnd() - section.nameStart(), Severity.WARNING,
                                    Texts.format("diagnostic.duplicateSection", section.name().strip(),
                                            String.valueOf(first.number() + 1))));
                        }
                    }
                }
                default -> {
                    // blank lines, comments and entries are checked with their section
                }
            }
        }
        for (final var group : IniLines.groups(lines)) {
            checkEntries(text, lines, group, diagnostics);
        }
        diagnostics.sort(Comparator.comparingInt(Diagnostic::offset));
        return diagnostics;
    }

    private Diagnostic invalid(final String text, final IniLines.Invalid invalid) {
        final var fixes = new ArrayList<Fix>();
        final var colon = text.indexOf(':', invalid.content());
        if (this.dialect == Dialect.EDITORCONFIG && colon > invalid.content() && colon < invalid.contentEnd()) {
            // `key: value` becomes `key = value`, `key : value` becomes `key = value`
            final var spaced = Character.isWhitespace(text.charAt(colon - 1));
            fixes.add(Fix.replace(Texts.get("fix.equals"), colon, 1, spaced ? "=" : " ="));
        }
        fixes.add(Fix.insert(Texts.get("fix.commentOut"), invalid.content(), this.dialect.comment() + " "));
        return new Diagnostic(invalid.content(), invalid.contentEnd() - invalid.content(), Severity.ERROR,
                Texts.get("diagnostic.invalid")).withFixes(fixes.toArray(Fix[]::new));
    }

    private void checkSection(final IniLines.Section section, final List<Diagnostic> diagnostics) {
        if (!section.closed()) {
            diagnostics.add(new Diagnostic(section.open(), section.contentEnd() - section.open(), Severity.ERROR,
                    Texts.get("diagnostic.unclosedSection"))
                    .withFixes(Fix.insert(Texts.get("fix.closeSection"), section.contentEnd(), "]")));
        } else if (section.close() + 1 < section.contentEnd()) {
            final var after = section.close() + 1;
            diagnostics.add(new Diagnostic(after, section.contentEnd() - after, Severity.ERROR,
                    Texts.get("diagnostic.afterSection"))
                    .withFixes(Fix.delete(Texts.get("fix.removeAfterSection"), after, section.contentEnd() - after)));
        }
        if (section.name().isBlank()) {
            final var end = section.closed() ? section.close() + 1 : section.contentEnd();
            diagnostics.add(new Diagnostic(section.open(), end - section.open(), Severity.ERROR,
                    Texts.get("diagnostic.emptySection")));
        } else if (this.dialect == Dialect.EDITORCONFIG) {
            final var unclosed = Globs.unclosed(section.name());
            if (unclosed >= 0) {
                diagnostics.add(new Diagnostic(section.nameStart() + unclosed, 1, Severity.WARNING,
                        Texts.format("diagnostic.glob", String.valueOf(section.name().charAt(unclosed)))));
            }
        }
    }

    private void checkEntries(final String text, final List<IniLines.Line> lines, final IniLines.Group group,
            final List<Diagnostic> diagnostics) {
        final var keys = new HashMap<String, Lines>();
        for (final var entry : group.entries()) {
            // an entry goes with the lines its value goes on in
            final var own = new Lines(entry, IniLines.last(lines, entry));
            final var first = keys.putIfAbsent(IniLines.normalize(entry.key()), own);
            if (first != null) {
                final var line = String.valueOf(first.entry().number() + 1);
                diagnostics.add(atKey(entry, Severity.WARNING,
                        Texts.format("diagnostic.duplicateKey", entry.key(), line)).withFixes(
                                IniLines.removal(Texts.get("fix.removeEntry"), text, entry, own.last()),
                                IniLines.removal(Texts.format("fix.removeFirst", line), text, first.entry(),
                                        first.last())));
            }
            if (this.dialect == Dialect.EDITORCONFIG) {
                checkProperty(text, entry, group.header().isEmpty(), diagnostics);
            }
        }
    }

    private static void checkProperty(final String text, final IniLines.Entry entry, final boolean preamble,
            final List<Diagnostic> diagnostics) {
        final var root = IniLines.normalize(entry.key()).equals(EditorConfigProperties.ROOT);
        if (preamble && !root) {
            diagnostics.add(atKey(entry, Severity.WARNING, Texts.format("diagnostic.preamble", entry.key()))
                    .withFixes(IniLines.removal(Texts.get("fix.removeEntry"), text, entry)));
            return;
        }
        if (!preamble && root) {
            diagnostics.add(atKey(entry, Severity.WARNING, Texts.get("diagnostic.rootInSection"))
                    .withFixes(IniLines.removal(Texts.get("fix.removeEntry"), text, entry)));
            return;
        }
        final var values = EditorConfigProperties.values(entry.key());
        if (values.isEmpty()) {
            EditorConfigProperties.closest(entry.key()).ifPresent(known -> diagnostics.add(atKey(entry,
                    Severity.WARNING, Texts.format("diagnostic.unknown", entry.key(), known))
                    .withFixes(Fix.replace(Texts.format("fix.replaceKey", known), entry.keyStart(),
                            entry.keyEnd() - entry.keyStart(), known))));
            return;
        }
        if (values.get().accepts(entry.value())) {
            if (EditorConfigProperties.isTooWide(entry.key(), entry.value())) {
                diagnostics.add(new Diagnostic(entry.valueStart(), entry.valueEnd() - entry.valueStart(),
                        Severity.WARNING, Texts.format("diagnostic.tooWide", entry.key(),
                                EditorConfigProperties.MAX_WIDTH)));
            }
            return;
        }
        final var message = entry.value().isEmpty()
                ? Texts.format("diagnostic.noValue", entry.key(), values.get().describe())
                : Texts.format("diagnostic.value", entry.key(), entry.value(), values.get().describe());
        // with no value, the new one replaces what follows the separator, with one space between
        final var empty = entry.value().isEmpty();
        final var start = empty ? entry.separator() + 1 : entry.valueStart();
        final var end = empty ? entry.end() : entry.valueEnd();
        final var fixes = values.get().words().stream()
                .map(word -> Fix.replace(Texts.format("fix.value", word), start, end - start,
                        empty ? " " + word : word))
                .toArray(Fix[]::new);
        diagnostics.add(new Diagnostic(entry.valueStart(), entry.valueEnd() - entry.valueStart(), Severity.ERROR,
                message).withFixes(fixes));
    }

    private static Diagnostic atKey(final IniLines.Entry entry, final Severity severity, final String message) {
        return new Diagnostic(entry.keyStart(), entry.keyEnd() - entry.keyStart(), severity, message);
    }

    /// An entry with the lines its value goes on in.
    ///
    /// @param entry the entry
    /// @param last its last line
    private record Lines(IniLines.Entry entry, IniLines.Line last) {
    }
}
