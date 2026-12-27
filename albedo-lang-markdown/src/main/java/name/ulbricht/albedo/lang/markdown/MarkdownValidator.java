package name.ulbricht.albedo.lang.markdown;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;

import name.ulbricht.albedo.lang.markdown.Document.Entry;
import name.ulbricht.albedo.lang.markdown.LineScanner.Kind;
import name.ulbricht.albedo.spi.Diagnostic;
import name.ulbricht.albedo.spi.Fix;
import name.ulbricht.albedo.spi.Severity;
import name.ulbricht.albedo.spi.ValidationContext;
import name.ulbricht.albedo.spi.Validator;

/// Warns about what a Markdown text probably does not mean: a link to a label that no definition has, a label
/// defined twice, a code block that is never closed, a heading more than one level below the one before, a row of a
/// table with another number of cells than its header, a link to an anchor that no heading has, and a link to a file
/// in the same folder that does not exist. Only the first hundred links to missing anchors get a fix with the closest
/// one. Markdown has no errors: every text is shown somehow.
final class MarkdownValidator implements Validator {

    @Override
    public List<Diagnostic> validate(final String text) {
        return validate(text, ValidationContext.NONE);
    }

    @Override
    public List<Diagnostic> validate(final String text, final ValidationContext context) {
        final var document = Document.parse(text);
        final var diagnostics = new ArrayList<Diagnostic>();
        definitions(document, diagnostics);
        fences(document, diagnostics);
        headings(document, diagnostics);
        tables(document, diagnostics);
        LinkValidator.validate(document, context, diagnostics);
        diagnostics.sort(Comparator.comparingInt(Diagnostic::offset));
        return List.copyOf(diagnostics);
    }

    /// Warns about labels that are defined twice; the first definition counts.
    private static void definitions(final Document document, final List<Diagnostic> diagnostics) {
        final var first = new HashMap<String, Entry>();
        for (final var entry : document.lines()) {
            if (entry.line().kind() != Kind.DEFINITION) {
                continue;
            }
            final var label = Document.label(entry);
            final var earlier = first.putIfAbsent(label, entry);
            if (earlier != null) {
                diagnostics.add(new Diagnostic(entry.offset() + entry.line().contentStart(),
                        entry.line().contentEnd() - entry.line().contentStart(), Severity.WARNING,
                        Texts.format("warning.duplicateDefinition", label)).withFixes(
                                removeLine(document, entry, Texts.get("fix.removeDefinition")),
                                removeLine(document, earlier, Texts.get("fix.removeFirstDefinition"))));
            }
        }
    }

    /// Warns about a fenced code block that runs to the end of the text.
    private static void fences(final Document document, final List<Diagnostic> diagnostics) {
        Entry open = null;
        for (final var entry : document.lines()) {
            final var kind = entry.line().innermost().kind();
            if (kind == Kind.FENCE_OPEN) {
                open = entry;
            } else if (kind != Kind.FENCE_CODE) {
                // the line that closes it, or one after the list item that holds it
                open = null;
            }
        }
        if (open != null) {
            final var line = open.line().innermost();
            final var fence = open.text().substring(line.markerStart(), line.markerEnd());
            final var text = document.text();
            final var insert = (text.endsWith("\n") || text.isEmpty() ? "" : "\n")
                    + open.text().substring(0, line.markerStart()).replaceAll("[^\t]", " ") + fence + "\n";
            diagnostics.add(new Diagnostic(open.offset() + line.markerStart(), fence.length(), Severity.WARNING,
                    Texts.get("warning.openFence")).withFixes(
                            Fix.insert(Texts.get("fix.closeFence"), text.length(), insert)));
        }
    }

    /// Warns about a heading more than one level below the heading before it.
    private static void headings(final Document document, final List<Diagnostic> diagnostics) {
        var previous = 0;
        for (final var heading : document.headings()) {
            if (previous > 0 && heading.level() > previous + 1) {
                // only `#` starts a heading below level 2, so its marker can be shortened
                final var entry = document.lines().get(heading.first());
                final var marker = entry.offset() + entry.line().markerStart();
                diagnostics.add(new Diagnostic(heading.titleOffset(), heading.title().length(), Severity.WARNING,
                        Texts.format("warning.headingLevel", heading.level(), previous)).withFixes(
                                Fix.replace(Texts.format("fix.headingLevel", previous + 1), marker,
                                        heading.level(), "#".repeat(previous + 1))));
            }
            previous = heading.level();
        }
    }

    /// Warns about rows of a table with another number of cells than the header.
    private static void tables(final Document document, final List<Diagnostic> diagnostics) {
        for (final var entry : document.lines()) {
            final var line = entry.line();
            if (line.kind() != Kind.TABLE_ROW) {
                continue;
            }
            final var cells = Tables.cells(entry.text());
            final var columns = line.level();
            if (cells.size() == columns) {
                continue;
            }
            final var start = entry.offset() + line.contentStart();
            final var length = line.contentEnd() - line.contentStart();
            final var trimmed = entry.text().substring(0, line.contentEnd());
            if (cells.size() < columns) {
                final var missing = columns - cells.size();
                final var closed = trimmed.endsWith("|") && cells.get(cells.size() - 1).to() < trimmed.length();
                final var insert = " |".repeat(missing) + (closed ? "" : " |");
                diagnostics.add(new Diagnostic(start, length, Severity.WARNING,
                        Texts.format("warning.fewCells", cells.size(), columns)).withFixes(
                                Fix.insert(Texts.get("fix.addCells"), entry.offset() + line.contentEnd(), insert)));
            } else {
                final var surplus = cells.get(columns);
                final var from = entry.offset() + surplus.from() - 1;
                final var to = entry.offset() + cells.get(cells.size() - 1).to();
                diagnostics.add(new Diagnostic(start, length, Severity.WARNING,
                        Texts.format("warning.manyCells", cells.size(), columns)).withFixes(
                                Fix.delete(Texts.get("fix.removeCells"), from, to - from)));
            }
        }
    }

    private static Fix removeLine(final Document document, final Entry entry, final String title) {
        final var end = Math.min(entry.end() + 1, document.text().length());
        final var start = end == entry.end() && entry.offset() > 0 ? entry.offset() - 1 : entry.offset();
        return Fix.delete(title, start, end - start);
    }
}
