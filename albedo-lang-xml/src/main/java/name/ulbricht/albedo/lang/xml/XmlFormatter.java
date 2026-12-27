package name.ulbricht.albedo.lang.xml;

import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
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
    static final FormatOption<Integer> INDENT = FormatOption.number("indent", Texts.get("option.indent"), 2, 1, 32);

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
        final var layout = new Layout(text);
        final var formatted = settings.get(COMPACT) ? layout.compact() : layout.lines(settings.indentUnit(INDENT));
        return text.endsWith("\n") ? formatted + "\n" : formatted;
    }

    /// Lays out one text.
    private static final class Layout {

        private final String text;

        private final List<Markup.Item> items;

        // the start tags of the elements that are kept as they are, each with the index of its end tag
        private final Map<Integer, Integer> kept;

        Layout(final String text) {
            this.text = text;
            this.items = Markup.items(text);
            this.kept = kept(text, this.items);
        }

        // every item on a line of its own
        String lines(final String unit) throws FormatException {
            final var out = new StringBuilder(this.text.length());
            var depth = 0;
            var blank = false;
            for (var i = 0; i < this.items.size(); i++) {
                final var item = this.items.get(i);
                if (item.kind() == Markup.Kind.TEXT) {
                    blank = space(item).chars().filter(c -> c == '\n').count() > 1;
                    continue;
                }
                if (item.kind() == Markup.Kind.END) {
                    depth--;
                }
                if (!out.isEmpty()) {
                    out.append(blank && item.kind() != Markup.Kind.END && !opened(i) ? "\n\n" : "\n");
                }
                blank = false;
                out.append(unit.repeat(Math.max(depth, 0)));
                final var end = this.kept.get(i);
                if (end != null) {
                    out.append(this.text, item.start(), this.items.get(end).end());
                    i = end;
                } else {
                    out.append(item.text(this.text));
                    if (item.kind() == Markup.Kind.START) {
                        depth++;
                    }
                }
            }
            return out.toString();
        }

        // the items one after the other, without the white space between them that spans lines; white space within a
        // line inside an element may separate words, such as between two emphasized ones in a paragraph, so it stays
        String compact() throws FormatException {
            final var out = new StringBuilder(this.text.length());
            var depth = 0;
            for (var i = 0; i < this.items.size(); i++) {
                final var item = this.items.get(i);
                switch (item.kind()) {
                    case TEXT -> {
                        final var space = space(item);
                        if (depth > 0 && space.indexOf('\n') < 0) {
                            out.append(space);
                        }
                    }
                    case END -> {
                        depth--;
                        out.append(normalized(item));
                    }
                    case START -> {
                        out.append(normalized(item));
                        final var end = this.kept.get(i);
                        if (end == null) {
                            depth++;
                        } else {
                            // the content stays as it is; only its own tags lose their white space
                            final var endTag = this.items.get(end);
                            out.append(this.text, item.end(), endTag.start()).append(normalized(endTag));
                            i = end;
                        }
                    }
                    case EMPTY -> out.append(normalized(item));
                    default -> out.append(item.text(this.text));
                }
            }
            return out.toString();
        }

        private String normalized(final Markup.Item tag) {
            return Markup.normalizeTag(tag.text(this.text));
        }

        // the white space between two items; anything else would be lost
        private String space(final Markup.Item item) throws FormatException {
            final var space = item.text(this.text);
            if (!Markup.isBlank(space)) {
                throw new FormatException(Texts.get("format.text"), item.start());
            }
            return space;
        }

        // whether the item is the first one in an element, right after its start tag
        private boolean opened(final int index) {
            var before = index - 1;
            while (before >= 0 && this.items.get(before).kind() == Markup.Kind.TEXT) {
                before--;
            }
            return before >= 0 && this.items.get(before).kind() == Markup.Kind.START;
        }

        // the elements that are kept as they are: those with text in them, those without other items in them, which
        // may hold white space that counts, and those that preserve their space
        private static Map<Integer, Integer> kept(final String text, final List<Markup.Item> items) {
            final var kept = new HashMap<Integer, Integer>();
            final var verbatim = new HashSet<Integer>();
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
                            verbatim.add(i);
                        }
                    }
                    case END -> {
                        if (!open.isEmpty()) {
                            final var start = open.pop();
                            if (verbatim.contains(start) || !structured.contains(start)) {
                                kept.put(start, i);
                            }
                        }
                    }
                    case TEXT, CDATA -> {
                        if (!open.isEmpty()
                                && (item.kind() == Markup.Kind.CDATA || !Markup.isBlank(item.text(text)))) {
                            verbatim.add(open.peek());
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
    }
}
