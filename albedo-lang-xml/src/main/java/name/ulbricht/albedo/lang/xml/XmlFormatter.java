package name.ulbricht.albedo.lang.xml;

import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

import name.ulbricht.albedo.spi.FormatException;
import name.ulbricht.albedo.spi.FormatOption;
import name.ulbricht.albedo.spi.FormatSettings;
import name.ulbricht.albedo.spi.Formatter;

/// Puts every tag, comment, instruction and the document type of an XML text on a line of its own, indented by its
/// depth, and keeps a blank line between siblings. An element whose content holds text, such as `<name>Ada</name>`
/// or a paragraph with markup in it, keeps its content as it is, and so does one with `xml:space="preserve"`; the
/// items themselves, tags with their attributes too, are kept as written.
///
/// Compact, the items follow each other without the white space between them that spans lines; white space within
/// a line inside an element stays, since it may separate words. Every tag outside of the elements that are kept is
/// written with as little white space inside it as it needs; comments, instructions, references and the document
/// type stay as written.
///
/// The well-formedness is checked with the JDK's parser first; a text with an error is not formatted. The JDK's own
/// serializer is not used for the layout, since it would change what it writes: it resolves references and drops
/// the document type.
final class XmlFormatter implements Formatter {

    /// How many spaces one level is indented.
    static final FormatOption<Integer> INDENT = FormatOption.number("indent", Texts.get("option.indent"), 2, 1, 16);

    /// Whether everything is written without white space between the items.
    static final FormatOption<Boolean> COMPACT = FormatOption.flag("compact", Texts.get("option.compact"), false);

    private static final Pattern PRESERVE = Pattern.compile("\\sxml:space\\s*=\\s*([\"'])preserve\\1");

    @Override
    public List<FormatOption<?>> options() {
        return List.of(INDENT, COMPACT);
    }

    @Override
    public String format(final String text, final FormatSettings settings) throws FormatException {
        if (Markup.isBlank(text)) {
            return text;
        }
        final var error = Wellformedness.check(text);
        if (error.isPresent()) {
            throw new FormatException(error.get().message(), error.get().offset());
        }
        final var items = Markup.items(text);
        final var ends = new HashMap<Integer, Integer>();
        final var kept = kept(text, items, ends);
        if (settings.get(COMPACT)) {
            return compact(text, items, kept, ends);
        }
        final var unit = settings.indentUnit(INDENT);
        final var out = new StringBuilder(text.length());
        var depth = 0;
        var blank = false;
        for (var i = 0; i < items.size(); i++) {
            final var item = items.get(i);
            if (item.kind() == Markup.Kind.TEXT) {
                // only white space stands between the items written here; anything else would be lost
                if (!Markup.isBlank(item.text(text))) {
                    throw new FormatException(Texts.get("format.text"), item.start());
                }
                blank = item.text(text).chars().filter(c -> c == '\n').count() > 1;
                continue;
            }
            if (item.kind() == Markup.Kind.END) {
                depth--;
            }
            if (!out.isEmpty()) {
                out.append('\n');
                if (blank && item.kind() != Markup.Kind.END && !opened(items, i)) {
                    out.append('\n');
                }
            }
            blank = false;
            out.append(unit.repeat(Math.max(depth, 0)));
            if (item.kind() == Markup.Kind.START && kept.contains(i)) {
                final var end = ends.get(i);
                out.append(text, item.start(), items.get(end).end());
                i = end;
            } else {
                out.append(item.text(text));
                if (item.kind() == Markup.Kind.START) {
                    depth++;
                }
            }
        }
        if (text.endsWith("\n")) {
            out.append('\n');
        }
        return out.toString();
    }

    // the items one after the other, without the white space between them that spans lines; white space within a line
    // inside an element may separate words, such as between two emphasized ones in a paragraph, so it stays
    private static String compact(final String text, final List<Markup.Item> items, final Set<Integer> kept,
            final Map<Integer, Integer> ends) throws FormatException {
        final var out = new StringBuilder(text.length());
        var depth = 0;
        for (var i = 0; i < items.size(); i++) {
            final var item = items.get(i);
            switch (item.kind()) {
                case TEXT -> {
                    final var space = item.text(text);
                    if (!Markup.isBlank(space)) {
                        throw new FormatException(Texts.get("format.text"), item.start());
                    }
                    if (depth > 0 && space.indexOf('\n') < 0) {
                        out.append(space);
                    }
                }
                case END -> {
                    depth--;
                    out.append(Markup.normalizeTag(item.text(text)));
                }
                case START -> {
                    out.append(Markup.normalizeTag(item.text(text)));
                    depth++;
                    if (kept.contains(i)) {
                        // the content stays as it is; only its own tags lose their white space
                        final var end = ends.get(i);
                        out.append(text, item.end(), items.get(end).start())
                                .append(Markup.normalizeTag(items.get(end).text(text)));
                        i = end;
                        depth--;
                    }
                }
                case EMPTY -> out.append(Markup.normalizeTag(item.text(text)));
                default -> out.append(item.text(text));
            }
        }
        if (text.endsWith("\n")) {
            out.append('\n');
        }
        return out.toString();
    }

    // the start tags whose elements are kept as they are, with the index of each end tag: those with text in them,
    // those without other items in them, which may hold white space that counts, and those that preserve their space
    private static Set<Integer> kept(final String text, final List<Markup.Item> items,
            final Map<Integer, Integer> ends) {
        final var kept = new HashSet<Integer>();
        final var structured = new HashSet<Integer>();
        final var open = new ArrayDeque<Integer>();
        for (var i = 0; i < items.size(); i++) {
            final var item = items.get(i);
            switch (item.kind()) {
                case START -> {
                    if (!open.isEmpty()) {
                        structured.add(open.peek());
                    }
                    open.push(i);
                    if (PRESERVE.matcher(item.text(text)).find()) {
                        kept.add(i);
                    }
                }
                case END -> {
                    if (!open.isEmpty()) {
                        final var start = open.pop();
                        ends.put(start, i);
                        if (!structured.contains(start)) {
                            kept.add(start);
                        }
                    }
                }
                case TEXT, CDATA -> {
                    if (!open.isEmpty()
                            && (item.kind() == Markup.Kind.CDATA || !Markup.isBlank(item.text(text)))) {
                        kept.add(open.peek());
                    }
                }
                default -> {
                    // an empty element, a comment or an instruction: the element has items of its own
                    if (!open.isEmpty()) {
                        structured.add(open.peek());
                    }
                }
            }
        }
        return kept;
    }

    // whether the item is the first one in an element, right after its start tag
    private static boolean opened(final List<Markup.Item> items, final int index) {
        var before = index - 1;
        while (before >= 0 && items.get(before).kind() == Markup.Kind.TEXT) {
            before--;
        }
        return before >= 0 && items.get(before).kind() == Markup.Kind.START;
    }
}
