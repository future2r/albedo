package name.ulbricht.albedo.lang.markdown;

import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;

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
/// in the same folder that does not exist. Markdown has no errors: every text is shown somehow.
final class MarkdownValidator implements Validator {

    private static final Pattern SCHEME = Pattern.compile("[A-Za-z][A-Za-z0-9+.-]*:.*");

    private static final Pattern ID = Pattern.compile("\\b(?:id|name)\\s*=\\s*[\"']([^\"']+)[\"']");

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
        links(document, context, diagnostics);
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
            switch (entry.line().kind()) {
                case FENCE_OPEN -> open = entry;
                case FENCE_CLOSE -> open = null;
                default -> {
                    // other lines neither open nor close a fence
                }
            }
        }
        if (open != null) {
            final var line = open.line();
            final var fence = open.text().substring(line.markerStart(), line.markerEnd());
            final var text = document.text();
            final var insert = (text.endsWith("\n") || text.isEmpty() ? "" : "\n")
                    + open.text().substring(0, line.markerStart()) + fence + "\n";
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
                final var diagnostic = new Diagnostic(heading.titleOffset(), heading.title().length(),
                        Severity.WARNING, Texts.format("warning.headingLevel", heading.level(), previous));
                if (heading.atx()) {
                    final var entry = document.lines().get(heading.first());
                    final var marker = entry.offset() + entry.line().markerStart();
                    diagnostics.add(diagnostic.withFixes(Fix.replace(Texts.format("fix.headingLevel", previous + 1),
                            marker, heading.level(), "#".repeat(previous + 1))));
                } else {
                    diagnostics.add(diagnostic);
                }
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

    /// Warns about links to labels without definition, to anchors no heading has and to missing files.
    private static void links(final Document document, final ValidationContext context,
            final List<Diagnostic> diagnostics) {
        final var labels = new HashSet<String>();
        final var ids = new HashSet<String>(Slugs.anchors(document.headings()));
        for (final var entry : document.lines()) {
            switch (entry.line().kind()) {
                case DEFINITION -> labels.add(Document.label(entry));
                case HTML, TEXT, ITEM, QUOTE, HEADING, TABLE_ROW -> ID.matcher(entry.text()).results()
                        .forEach(match -> ids.add(match.group(1)));
                default -> {
                    // no labels or anchors
                }
            }
        }
        final var siblings = context.fileName().isPresent() ? Set.copyOf(context.siblings()) : null;
        final var anchors = List.copyOf(ids);
        for (final var entry : document.lines()) {
            final var line = entry.line();
            final int from;
            final int to;
            switch (line.kind()) {
                case TEXT, ITEM, QUOTE, HEADING, TABLE_ROW -> {
                    from = line.contentStart();
                    to = line.contentEnd();
                }
                default -> {
                    continue;
                }
            }
            for (final var link : Inlines.scan(entry.text(), from, Math.max(from, to), null).links()) {
                final var offset = entry.offset() + link.targetStart();
                final var length = link.targetEnd() - link.targetStart();
                final var target = link.target(entry.text());
                if (link.kind() == Inlines.Link.Kind.ADDRESS) {
                    continue;
                }
                if (link.kind() == Inlines.Link.Kind.REFERENCE) {
                    if (!labels.contains(Document.normalize(target))) {
                        diagnostics.add(undefined(document, target, offset, length));
                    }
                } else if (target.startsWith("#") && target.length() > 1) {
                    anchor(target.substring(1), anchors, offset, diagnostics);
                } else if (siblings != null) {
                    file(target, siblings, context.fileName().get(), offset, length, diagnostics);
                }
            }
        }
    }

    private static Diagnostic undefined(final Document document, final String target, final int offset,
            final int length) {
        final var text = document.text();
        final var separator = text.isEmpty() || text.endsWith("\n\n") ? "" : text.endsWith("\n") ? "\n" : "\n\n";
        return new Diagnostic(offset, length, Severity.WARNING, Texts.format("warning.undefinedLabel", target))
                .withFixes(Fix.insert(Texts.format("fix.addDefinition", target), text.length(),
                        separator + "[" + target + "]: <>\n"));
    }

    private static void anchor(final String anchor, final List<String> anchors, final int offset,
            final List<Diagnostic> diagnostics) {
        if (anchors.contains(anchor) || anchors.contains(decode(anchor))) {
            return;
        }
        final var diagnostic = new Diagnostic(offset, anchor.length() + 1, Severity.WARNING,
                Texts.format("warning.anchor", anchor));
        final var closest = anchors.stream().min(Comparator.comparingInt(other -> distance(anchor, other)));
        diagnostics.add(closest.map(other -> diagnostic.withFixes(Fix.replace(Texts.format("fix.anchor", other),
                offset + 1, anchor.length(), other))).orElse(diagnostic));
    }

    private static void file(final String target, final Set<String> siblings, final String own, final int offset,
            final int length, final List<Diagnostic> diagnostics) {
        if (target.isEmpty() || target.startsWith("/") || target.startsWith("?") || SCHEME.matcher(target).matches()) {
            return;
        }
        var path = target;
        final var cut = indexOfAny(path, '#', '?');
        if (cut >= 0) {
            path = path.substring(0, cut);
        }
        if (path.startsWith("./")) {
            path = path.substring(2);
        }
        if (path.isEmpty() || path.indexOf('/') >= 0 || path.indexOf('\\') >= 0 || path.equals(".")) {
            return;
        }
        final var name = decode(path);
        if (!name.equals(own) && !siblings.contains(name)) {
            diagnostics.add(new Diagnostic(offset, length, Severity.WARNING, Texts.format("warning.file", name)));
        }
    }

    /// Decodes the percent escapes of a link target; a plus stays a plus, and a target with a broken escape stays
    /// as it is.
    private static String decode(final String target) {
        try {
            return URLDecoder.decode(target.replace("+", "%2B"), StandardCharsets.UTF_8);
        } catch (final IllegalArgumentException e) {
            return target;
        }
    }

    private static Fix removeLine(final Document document, final Entry entry, final String title) {
        final var end = Math.min(entry.end() + 1, document.text().length());
        final var start = end == entry.end() && entry.offset() > 0 ? entry.offset() - 1 : entry.offset();
        return Fix.delete(title, start, end - start);
    }

    private static int indexOfAny(final String text, final char first, final char second) {
        final var a = text.indexOf(first);
        final var b = text.indexOf(second);
        return a < 0 ? b : b < 0 ? a : Math.min(a, b);
    }

    /// Returns the edit distance of Levenshtein between two texts.
    private static int distance(final String a, final String b) {
        var previous = new int[b.length() + 1];
        for (var j = 0; j <= b.length(); j++) {
            previous[j] = j;
        }
        for (var i = 1; i <= a.length(); i++) {
            final var current = new int[b.length() + 1];
            current[0] = i;
            for (var j = 1; j <= b.length(); j++) {
                final var cost = a.charAt(i - 1) == b.charAt(j - 1) ? 0 : 1;
                current[j] = Math.min(Math.min(current[j - 1] + 1, previous[j] + 1), previous[j - 1] + cost);
            }
            previous = current;
        }
        return previous[b.length()];
    }

}
