package name.ulbricht.albedo.lang.html;

import java.util.List;

import name.ulbricht.albedo.spi.FormatException;
import name.ulbricht.albedo.spi.FormatOption;
import name.ulbricht.albedo.spi.FormatSettings;
import name.ulbricht.albedo.spi.Formatter;

/// Lays out the blocks of an HTML text and leaves everything else as it is.
///
/// An element that is laid out as a block, such as a `div`, a list or a table, and holds only other blocks, comments
/// and white space gets lines of its own for its start tag, its content, indented one level deeper, and its end tag,
/// if it has one; one blank line between two parts stays. Every other element is written as it is, on a line of its
/// own: one with text or inline elements in it, such as a paragraph, whose white space a browser shows, one with
/// nothing in it, the elements of SVG and MathML, and `pre`, `textarea`, `script` and `style`. Tags, comments and the
/// document type stay as written; only an end tag on a line of its own moves to the indentation of its start tag,
/// except in SVG, MathML and the elements whose content is kept.
///
/// A text whose top holds text or inline elements is left as it is; a text with a tag or a comment without its end,
/// or with elements that are not nested properly or deeper than [Tree#MAX_DEPTH], is not formatted. A start tag of an
/// HTML element that ends with `/>` does not stop it: the element stays open, as in a browser.
final class HtmlFormatter implements Formatter {

    /// How many spaces one level is indented.
    static final FormatOption<Integer> INDENT = FormatOption.number("indent", Texts.get("option.indent"), 2, 1, 32);

    @Override
    public List<FormatOption<?>> options() {
        return List.of(INDENT);
    }

    @Override
    public String format(final String text, final FormatSettings settings) throws FormatException {
        if (Markup.isBlank(text)) {
            return text;
        }
        final var tree = Tree.of(text);
        for (final var item : tree.items()) {
            if (!item.ended()) {
                throw new FormatException(Texts.get("format.unended"), item.start());
            }
        }
        // `<div/>` is only a warning: the element stays open as in a browser, and the tree says so
        for (final var problem : tree.problems()) {
            if (problem.mistake() != Tree.Mistake.SELF_CLOSING) {
                throw new FormatException(Texts.get("format.structure"), problem.item().start());
            }
        }
        if (!blocks(text, tree.roots())) {
            return text;
        }
        final var out = new StringBuilder(text.length());
        write(text, tree.roots(), 0, settings.indentUnit(INDENT), out);
        if (text.endsWith("\n")) {
            out.append('\n');
        }
        return out.toString();
    }

    // writes some parts, each on a line of its own
    private static void write(final String text, final List<Tree.Node> nodes, final int depth, final String unit,
            final StringBuilder out) throws FormatException {
        if (depth > Tree.MAX_DEPTH) {
            throw new FormatException(Texts.get("format.depth"), nodes.getFirst().start());
        }
        var first = true;
        var blank = false;
        for (final var node : nodes) {
            if (node instanceof final Tree.Leaf leaf && leaf.item().kind() == Markup.Kind.TEXT) {
                // only white space stands between blocks
                blank = !first && endsWithBlankLine(text, leaf.start(), leaf.end());
                continue;
            }
            if (!out.isEmpty()) {
                out.append('\n');
                if (blank) {
                    out.append('\n');
                }
            }
            first = false;
            out.append(unit.repeat(depth));
            switch (node) {
                case Tree.Element element when laidOut(text, element) -> {
                    out.append(element.startTag().text(text));
                    write(text, element.children(), depth + 1, unit, out);
                    if (element.endTag().isPresent()) {
                        out.append('\n').append(unit.repeat(depth)).append(element.endTag().get().text(text));
                    }
                }
                case Tree.Element element -> verbatim(text, element, unit.repeat(depth), out);
                default -> out.append(text, node.start(), node.end());
            }
            // the white space after an element without an end tag is in the element
            blank = node instanceof final Tree.Element element && element.endTag().isEmpty()
                    && endsWithBlankLine(text, element.startTag().end(), element.end());
        }
    }

    // an element as written; an end tag on a line of its own gets the indentation of the start tag, unless the white
    // space before it is content that counts, as in `pre`
    private static void verbatim(final String text, final Tree.Element element, final String indentation,
            final StringBuilder out) {
        final var endTag = element.endTag();
        if (endTag.isEmpty()) {
            // an element that ends without its end tag ends before the white space after it
            var end = element.end();
            while (end > element.startTag().end() && Markup.isSpace(text.charAt(end - 1))) {
                end--;
            }
            out.append(text, element.start(), end);
            return;
        }
        var lineStart = endTag.get().start();
        while (lineStart > element.startTag().end() && isIndentation(text.charAt(lineStart - 1))) {
            lineStart--;
        }
        if (element.foreign() || Elements.PRESERVED.contains(element.name())
                || lineStart == element.startTag().end() || text.charAt(lineStart - 1) != '\n') {
            out.append(text, element.start(), element.end());
            return;
        }
        out.append(text, element.start(), lineStart).append(indentation).append(text, endTag.get().start(),
                element.end());
    }

    // whether the white space at the end of a range has more than one line break
    private static boolean endsWithBlankLine(final String text, final int start, final int end) {
        var breaks = 0;
        for (var index = end; index > start && breaks < 2 && Markup.isSpace(text.charAt(index - 1)); index--) {
            if (text.charAt(index - 1) == '\n') {
                breaks++;
            }
        }
        return breaks > 1;
    }

    private static boolean isIndentation(final char c) {
        return c == ' ' || c == '\t';
    }

    // whether an element gets lines of its own for its content
    private static boolean laidOut(final String text, final Tree.Element element) {
        return !element.foreign() && Elements.BLOCK.contains(element.name())
                && !Elements.PRESERVED.contains(element.name())
                && element.children().stream().anyMatch(node -> !isText(node))
                && blocks(text, element.children());
    }

    // whether some parts are only blocks, comments, the document type and white space
    private static boolean blocks(final String text, final List<Tree.Node> nodes) {
        for (final var node : nodes) {
            final var block = switch (node) {
                case Tree.Element element -> !element.foreign() && Elements.BLOCK.contains(element.name());
                case Tree.Leaf leaf -> switch (leaf.item().kind()) {
                    case COMMENT, DOCTYPE -> true;
                    case TEXT -> Markup.isBlank(text.subSequence(leaf.start(), leaf.end()));
                    default -> false;
                };
            };
            if (!block) {
                return false;
            }
        }
        return true;
    }

    private static boolean isText(final Tree.Node node) {
        return node instanceof final Tree.Leaf leaf && leaf.item().kind() == Markup.Kind.TEXT;
    }
}
