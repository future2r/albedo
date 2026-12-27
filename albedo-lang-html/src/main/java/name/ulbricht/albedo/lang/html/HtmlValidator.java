package name.ulbricht.albedo.lang.html;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import name.ulbricht.albedo.spi.Diagnostic;
import name.ulbricht.albedo.spi.Fix;
import name.ulbricht.albedo.spi.Severity;
import name.ulbricht.albedo.spi.Validator;

/// Checks an HTML text as leniently as a browser reads it, so most findings are warnings.
///
/// Errors are a tag, a comment or the document type without its end, an end tag that closes no open element and an
/// end tag of a void element such as `</br>`. Warnings are an element that needs an end tag but has none, a start tag
/// of an HTML element that ends with `/>`, an attribute that a tag has twice, a named reference that HTML does not
/// know, an `id` that the text uses twice, and a document with an `html` element but without `<!DOCTYPE html>`.
/// Where a correction is clear, the problem brings it.
final class HtmlValidator implements Validator {

    /// How many elements still open at the end of the text a fix closes at most; those further out bring no fix.
    static final int MAX_CLOSED = 100;

    @Override
    public List<Diagnostic> validate(final String text) {
        final var tree = Tree.of(text);
        final var diagnostics = new ArrayList<Diagnostic>();
        checkItems(text, tree.items(), diagnostics);
        for (final var problem : tree.problems()) {
            diagnostics.add(diagnostic(text, problem));
        }
        checkDoctype(text, tree.items(), diagnostics);
        diagnostics.sort(Comparator.comparingInt(Diagnostic::offset));
        return diagnostics;
    }

    private static void checkItems(final String text, final List<Markup.Item> items,
            final List<Diagnostic> diagnostics) {
        final var ids = new HashMap<String, Integer>();
        final var lines = new LineCounter(text);
        for (final var item : items) {
            if (!item.ended()) {
                final var key = switch (item.kind()) {
                    case COMMENT -> "diagnostic.unendedComment";
                    case DOCTYPE -> "diagnostic.unendedDoctype";
                    default -> "diagnostic.unendedTag";
                };
                final var end = item.kind() == Markup.Kind.START || item.kind() == Markup.Kind.END ? item.nameEnd()
                        : Math.min(item.end(), item.start() + 4);
                diagnostics.add(new Diagnostic(item.start(), end - item.start(), Severity.ERROR, Texts.get(key)));
            }
            switch (item.kind()) {
                case TEXT, RCDATA -> references(text, item.start(), item.end(), diagnostics);
                case START -> {
                    checkAttributes(text, item, diagnostics);
                    checkId(text, item, ids, lines, diagnostics);
                }
                default -> {
                    // comments, the document type, end tags and scripts hold no references
                }
            }
        }
    }

    private static void checkAttributes(final String text, final Markup.Item item,
            final List<Diagnostic> diagnostics) {
        final var names = new HashSet<String>();
        for (final var attribute : item.attributes()) {
            if (attribute.valueStart() >= 0) {
                references(text, attribute.valueStart(), attribute.valueEnd(), diagnostics);
            }
            if (!names.add(Elements.key(attribute.name()))) {
                // from the white space before it, so no gap is left
                var from = attribute.start();
                while (from > item.nameEnd() && Markup.isSpace(text.charAt(from - 1))) {
                    from--;
                }
                diagnostics.add(new Diagnostic(attribute.start(), attribute.name().length(), Severity.WARNING,
                        Texts.format("diagnostic.duplicateAttribute", attribute.name())).withFixes(
                                Fix.delete(Texts.format("fix.removeAttribute", attribute.name()), from,
                                        attribute.end() - from)));
            }
        }
    }

    // an id that an element before has, remembered with the number of its line
    private static void checkId(final String text, final Markup.Item item, final Map<String, Integer> ids,
            final LineCounter lines, final List<Diagnostic> diagnostics) {
        for (final var attribute : item.attributes()) {
            if (Elements.key(attribute.name()).equals("id") && attribute.valueStart() >= 0
                    && attribute.valueEnd() > attribute.valueStart()) {
                final var id = attribute.value(text);
                final var first = ids.putIfAbsent(id, lines.lineOf(attribute.valueStart()));
                if (first != null) {
                    diagnostics.add(new Diagnostic(attribute.valueStart(), id.length(), Severity.WARNING,
                            Texts.format("diagnostic.duplicateId", id, String.valueOf(first + 1))));
                }
                return;
            }
        }
    }

    /// Counts the lines up to offsets that only grow, so the text is read once.
    private static final class LineCounter {

        private final String text;
        private int position;
        private int line;

        LineCounter(final String text) {
            this.text = text;
        }

        // the index of the line that holds an offset at or after the one asked for before
        int lineOf(final int offset) {
            while (this.position < offset) {
                if (this.text.charAt(this.position) == '\n') {
                    this.line++;
                }
                this.position++;
            }
            return this.line;
        }
    }

    // named references HTML does not know, between two indices
    private static void references(final String text, final int start, final int end,
            final List<Diagnostic> diagnostics) {
        // only the characters between the indices are looked at, so the whole text is read once over all items
        for (var amp = start; amp < end; amp++) {
            if (text.charAt(amp) == '&') {
                final var reference = References.at(text, amp);
                if (reference.isPresent() && reference.get().end() <= end && reference.get().name().isPresent()
                        && !References.known(reference.get().name().get())) {
                    final var name = reference.get().name().get();
                    diagnostics.add(new Diagnostic(amp, reference.get().end() - amp, Severity.WARNING,
                            Texts.format("diagnostic.unknownReference", name))
                            .withFixes(Fix.replace(Texts.get("fix.escapeAmp"), amp, 1, "&amp;")));
                }
            }
        }
    }

    private static Diagnostic diagnostic(final String text, final Tree.Problem problem) {
        return switch (problem.mistake()) {
            case STRAY_END -> strayEnd(problem);
            case VOID_END -> onTag(problem.item(), Severity.ERROR,
                    Texts.format("diagnostic.voidEnd", Elements.key(problem.item().name())))
                    .withFixes(removal(problem.item()));
            case UNCLOSED_BEFORE -> unclosedBefore(problem);
            case UNCLOSED -> unclosed(text, problem);
            case SELF_CLOSING -> selfClosing(text, problem.item());
        };
    }

    private static Diagnostic strayEnd(final Tree.Problem problem) {
        final var item = problem.item();
        final var name = item.name();
        final var fixes = new ArrayList<Fix>();
        if (!problem.elements().isEmpty()) {
            final var open = problem.elements().getFirst().startTag().name();
            fixes.add(Fix.replace(Texts.format("fix.renameEndTag", open), item.nameStart(), name.length(), open));
        }
        fixes.add(removal(item));
        return onTag(item, Severity.ERROR, Texts.format("diagnostic.strayEnd", name))
                .withFixes(fixes.toArray(Fix[]::new));
    }

    private static Diagnostic unclosedBefore(final Tree.Problem problem) {
        final var item = problem.item();
        final var tags = endTags(problem.elements());
        final var message = problem.elements().size() == 1
                ? Texts.format("diagnostic.unclosedBefore", problem.elements().getFirst().startTag().name(),
                        item.name())
                : Texts.format("diagnostic.unclosedManyBefore", tags, item.name());
        return onTag(item, Severity.WARNING, message)
                .withFixes(Fix.insert(Texts.format("fix.insertEndTags", tags), item.start(), tags));
    }

    private static Diagnostic unclosed(final String text, final Tree.Problem problem) {
        final var item = problem.item();
        final var diagnostic = new Diagnostic(item.nameStart(), item.name().length(), Severity.WARNING,
                Texts.format("diagnostic.unclosed", item.name()));
        // this element and those in it, so each warning brings its own correction
        final var most = Math.min(problem.elements().size(), MAX_CLOSED);
        var count = 1;
        while (count <= most && problem.elements().get(count - 1).startTag() != item) {
            count++;
        }
        if (count > most) {
            return diagnostic;
        }
        final var tags = endTags(problem.elements().subList(0, count));
        final var insert = text.endsWith("\n") ? tags + "\n" : tags;
        return diagnostic.withFixes(Fix.insert(Texts.format("fix.closeElements", tags), text.length(), insert));
    }

    // `<div />` becomes `<div></div>`
    private static Diagnostic selfClosing(final String text, final Markup.Item item) {
        final var name = item.name();
        var slash = item.end() - 2;
        while (slash > item.nameEnd() && Markup.isSpace(text.charAt(slash - 1))) {
            slash--;
        }
        return new Diagnostic(item.end() - 2, 2, Severity.WARNING, Texts.format("diagnostic.selfClosing", name))
                .withFixes(Fix.replace(Texts.format("fix.selfClosing", name), slash, item.end() - slash,
                        "></" + name + ">"));
    }

    private static Diagnostic onTag(final Markup.Item tag, final Severity severity, final String message) {
        return new Diagnostic(tag.start(), tag.end() - tag.start(), severity, message);
    }

    private static Fix removal(final Markup.Item endTag) {
        return Fix.delete(Texts.format("fix.removeEndTag", endTag.name()), endTag.start(),
                endTag.end() - endTag.start());
    }

    // a document with an html element should declare the document type before it
    private static void checkDoctype(final String text, final List<Markup.Item> items,
            final List<Diagnostic> diagnostics) {
        for (final var item : items) {
            switch (item.kind()) {
                case DOCTYPE -> {
                    return;
                }
                case START -> {
                    if (Elements.key(item.name()).equals("html")) {
                        final var lineStart = text.lastIndexOf('\n', item.start() - 1) + 1;
                        // at the start of the line, unless that is inside a comment
                        final var inside = items.stream().anyMatch(other -> other.kind() == Markup.Kind.COMMENT
                                && other.start() < lineStart && lineStart < other.end());
                        final var at = inside ? item.start() : lineStart;
                        diagnostics.add(new Diagnostic(item.nameStart(), item.name().length(), Severity.WARNING,
                                Texts.get("diagnostic.doctype")).withFixes(
                                        Fix.insert(Texts.get("fix.doctype"), at, "<!DOCTYPE html>\n")));
                    }
                    return;
                }
                default -> {
                    // text and comments may come first
                }
            }
        }
    }

    // the end tags of elements, the innermost first
    private static String endTags(final List<Tree.Element> elements) {
        return elements.stream().map(element -> "</" + element.startTag().name() + ">")
                .collect(Collectors.joining());
    }
}
