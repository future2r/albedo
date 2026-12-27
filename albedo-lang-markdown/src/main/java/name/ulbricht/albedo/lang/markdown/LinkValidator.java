package name.ulbricht.albedo.lang.markdown;

import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;

import name.ulbricht.albedo.lang.markdown.Document.Entry;
import name.ulbricht.albedo.lang.markdown.Inlines.Link;
import name.ulbricht.albedo.lang.markdown.LineScanner.Line;
import name.ulbricht.albedo.spi.Diagnostic;
import name.ulbricht.albedo.spi.Fix;
import name.ulbricht.albedo.spi.Severity;
import name.ulbricht.albedo.spi.ValidationContext;

/// Warns about links to labels without definition, to anchors no heading has and to missing files.
final class LinkValidator {

    private static final Pattern SCHEME = Pattern.compile("[A-Za-z][A-Za-z0-9+.-]*:.*");

    private static final Pattern ID = Pattern.compile("\\b(?:id|name)\\s*=\\s*[\"']([^\"']+)[\"']");

    // how many broken anchors are compared with all anchors to suggest the closest one
    private static final int MAX_SUGGESTIONS = 100;

    private final Document document;

    private final List<Diagnostic> diagnostics;

    private final Set<String> labels = new HashSet<>();

    private final Set<String> anchors = new LinkedHashSet<>();

    /// The names a link to the same folder may have; empty if the text is not a file yet.
    private final Optional<Set<String>> siblings;

    private int brokenAnchors;

    private LinkValidator(final Document document, final ValidationContext context,
            final List<Diagnostic> diagnostics) {
        this.document = document;
        this.diagnostics = diagnostics;
        this.siblings = context.fileName().map(own -> siblings(own, context));
        this.anchors.addAll(Slugs.anchors(document.headings()));
        document.lines().forEach(this::collectTargets);
    }

    /// Checks the links of a text.
    ///
    /// @param document the text
    /// @param context the file of the text and the files next to it
    /// @param diagnostics gets the warnings
    static void validate(final Document document, final ValidationContext context,
            final List<Diagnostic> diagnostics) {
        final var validator = new LinkValidator(document, context, diagnostics);
        document.lines().forEach(validator::line);
    }

    private static Set<String> siblings(final String own, final ValidationContext context) {
        // a link may lead to a folder, also without a slash at its end
        final var siblings = new HashSet<>(context.siblings());
        siblings.addAll(context.folders());
        siblings.add(own);
        return siblings;
    }

    /// Collects the label a line defines or the anchors it has in HTML.
    private void collectTargets(final Entry entry) {
        switch (entry.line().kind()) {
            case DEFINITION -> this.labels.add(Document.label(entry));
            case HTML, TEXT, ITEM, QUOTE, HEADING, TABLE_ROW -> ID.matcher(entry.text()).results()
                    .forEach(match -> this.anchors.add(match.group(1)));
            default -> {
                // no labels or anchors
            }
        }
    }

    private void line(final Entry entry) {
        final var line = entry.line();
        if (hasLinks(line)) {
            Inlines.scan(entry.text(), line.contentStart(), line.contentEnd(), null).links()
                    .forEach(link -> link(entry, link));
        }
    }

    private static boolean hasLinks(final Line line) {
        final var text = switch (line.kind()) {
            case TEXT, ITEM, QUOTE, HEADING, TABLE_ROW -> true;
            default -> false;
        };
        final var code = switch (line.innermost().kind()) {
            case FENCE_OPEN, HTML, COMMENT -> true;
            default -> false;
        };
        return text && !code;
    }

    private void link(final Entry entry, final Link link) {
        final var offset = entry.offset() + link.targetStart();
        final var target = link.target(entry.text());
        switch (link.kind()) {
            case ADDRESS -> {
                // never leads to a label, an anchor or a file
            }
            case REFERENCE -> label(target, offset);
            case DESTINATION -> {
                if (target.startsWith("#") && target.length() > 1) {
                    anchor(target.substring(1), offset);
                } else {
                    this.siblings.ifPresent(names -> file(target, names, offset));
                }
            }
            default -> throw new IllegalStateException("Unknown kind " + link.kind());
        }
    }

    private void label(final String label, final int offset) {
        if (this.labels.contains(Document.normalize(label))) {
            return;
        }
        final var text = this.document.text();
        final var definition = separator(text) + "[" + label + "]: <>\n";
        this.diagnostics.add(new Diagnostic(offset, label.length(), Severity.WARNING,
                Texts.format("warning.undefinedLabel", label)).withFixes(
                        Fix.insert(Texts.format("fix.addDefinition", label), text.length(), definition)));
    }

    /// Returns what puts a blank line between a text and what is added to it.
    private static String separator(final String text) {
        if (text.isEmpty() || text.endsWith("\n\n")) {
            return "";
        }
        return text.endsWith("\n") ? "\n" : "\n\n";
    }

    private void anchor(final String anchor, final int offset) {
        // `#top` always leads to the top of the page
        if (anchor.equalsIgnoreCase("top") || this.anchors.contains(anchor)
                || this.anchors.contains(decode(anchor))) {
            return;
        }
        final var diagnostic = new Diagnostic(offset, anchor.length() + 1, Severity.WARNING,
                Texts.format("warning.anchor", anchor));
        this.brokenAnchors++;
        final var closest = this.brokenAnchors <= MAX_SUGGESTIONS ? EditDistance.closest(anchor, this.anchors)
                : Optional.<String>empty();
        this.diagnostics.add(closest.map(other -> diagnostic.withFixes(Fix.replace(
                Texts.format("fix.anchor", other), offset + 1, anchor.length(), other))).orElse(diagnostic));
    }

    private void file(final String target, final Set<String> names, final int offset) {
        if (target.isEmpty() || target.startsWith("/") || target.startsWith("?") || SCHEME.matcher(target).matches()) {
            return;
        }
        var path = target.split("[#?]", 2)[0];
        if (path.startsWith("./")) {
            path = path.substring(2);
        }
        if (path.isEmpty() || path.indexOf('/') >= 0 || path.indexOf('\\') >= 0 || path.equals(".")
                || path.equals("..")) {
            return;
        }
        final var name = decode(path);
        if (!names.contains(name)) {
            this.diagnostics.add(new Diagnostic(offset, target.length(), Severity.WARNING,
                    Texts.format("warning.file", name)));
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
}
