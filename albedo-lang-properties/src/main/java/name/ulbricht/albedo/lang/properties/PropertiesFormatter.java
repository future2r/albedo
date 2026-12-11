package name.ulbricht.albedo.lang.properties;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;

import name.ulbricht.albedo.spi.FormatOption;
import name.ulbricht.albedo.spi.FormatSettings;
import name.ulbricht.albedo.spi.Formatter;

/// Lays a Properties file out: every key and value is separated by ` = `, white space at the start of lines is
/// removed, lines that go on are indented evenly, comments and blank lines stay. Nothing a program reads
/// changes; white space at the end of a value counts, so it stays.
final class PropertiesFormatter implements Formatter {

    /// Aligns the separators of the keys of a block, that is lines without blank lines or comments between.
    static final FormatOption<Boolean> ALIGN = FormatOption.flag("align", Texts.get("option.align"), false);

    /// The indentation of the lines that go on from the line before.
    static final FormatOption<Integer> INDENT = FormatOption.number("indent", Texts.get("option.indent"), 4, 0, 16);

    @Override
    public List<FormatOption<?>> options() {
        return List.of(ALIGN, INDENT);
    }

    @Override
    public String format(final String text, final FormatSettings settings) {
        final var align = settings.get(ALIGN);
        final var indent = " ".repeat(settings.get(INDENT));
        final var entries = Entries.parse(text);
        final var lines = new ArrayList<String>();
        var index = 0;
        while (index < entries.size()) {
            final var entry = entries.get(index);
            switch (entry) {
                case Entries.Blank _ -> lines.add("");
                case Entries.Comment comment -> lines.add(comment.text().stripTrailing());
                case Entries.Property _ -> {
                    // a block: the properties up to the next blank line or comment
                    final var block = new ArrayList<Entries.Property>();
                    while (index < entries.size() && entries.get(index) instanceof final Entries.Property property) {
                        block.add(property);
                        index++;
                    }
                    final var width = align
                            ? block.stream().filter(Entries.Property::simple)
                                    .mapToInt(Entries.Property::keyEnd).max().orElse(0)
                            : 0;
                    block.forEach(property -> lines.addAll(format(property, width, indent)));
                    continue;
                }
            }
            index++;
        }
        return lines.stream().collect(Collectors.joining("\n"));
    }

    private static List<String> format(final Entries.Property property, final int width, final String indent) {
        final var pieces = property.pieces();
        final var lines = new ArrayList<String>();
        if (property.simple()) {
            final var first = pieces.getFirst().text();
            final var key = property.rawKey();
            final var value = first.substring(property.valueStart());
            final var head = key + " ".repeat(Math.max(0, width - key.length())) + " =";
            lines.add(value.isEmpty() && !pieces.getFirst().joined() ? head : head + " " + value);
        } else {
            lines.add(pieces.getFirst().text());
        }
        for (var index = 1; index < pieces.size(); index++) {
            final var piece = pieces.get(index).text();
            lines.add(piece.isEmpty() ? "" : indent + piece);
        }
        for (var index = 0; index < pieces.size(); index++) {
            if (pieces.get(index).joined()) {
                lines.set(index, lines.get(index) + "\\");
            }
        }
        return lines;
    }
}
