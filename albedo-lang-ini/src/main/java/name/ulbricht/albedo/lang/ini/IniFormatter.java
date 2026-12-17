package name.ulbricht.albedo.lang.ini;

import java.util.ArrayList;
import java.util.List;

import name.ulbricht.albedo.spi.FormatOption;
import name.ulbricht.albedo.spi.FormatSettings;
import name.ulbricht.albedo.spi.Formatter;

/// Lays an INI text out: every line loses the white space around it, every entry is written as `key = value` (or
/// `key: value` with a colon), and comments, blank lines and the names of sections stay as they are. Sections, keys
/// and values never change, so a program reads the same; lines that are not valid stay too. Lines in which a value
/// goes on keep their indentation, which makes them go on. An INI entry with both `=` and `:` stays as written: Windows
/// separates at the `=`, Python at the first of them, so white space next to either may belong to a key or a value. So
/// does an entry without white space after its colon, which may be a path or an address, such as `C:\Tools`.
final class IniFormatter implements Formatter {

    /// Aligns the separators of a block, that is entries without anything else between them.
    static final FormatOption<Boolean> ALIGN = FormatOption.flag("align", Texts.get("option.align"), false);

    private final Dialect dialect;

    /// Creates a formatter.
    ///
    /// @param dialect the dialect
    IniFormatter(final Dialect dialect) {
        this.dialect = dialect;
    }

    @Override
    public List<FormatOption<?>> options() {
        return List.of(ALIGN);
    }

    @Override
    public String format(final String text, final FormatSettings settings) {
        final var lines = IniLines.parse(text, this.dialect);
        final var widths = settings.get(ALIGN) ? widths(lines) : new int[lines.size()];
        final var result = new ArrayList<String>(lines.size());
        for (final var line : lines) {
            result.add(switch (line) {
                case IniLines.Blank _ -> "";
                case IniLines.Comment comment -> text.substring(comment.content(), comment.end()).stripTrailing();
                case IniLines.Section section -> text.substring(section.open(), section.contentEnd());
                case IniLines.Entry entry -> entry(text, entry, widths[entry.number()]);
                case IniLines.Continuation continuation -> text.substring(continuation.start(),
                        continuation.contentEnd());
                case IniLines.Invalid invalid -> text.substring(invalid.content(), invalid.contentEnd());
            });
        }
        return String.join("\n", result);
    }

    private String entry(final String text, final IniLines.Entry entry, final int width) {
        final var written = text.substring(entry.keyStart(), entry.valueEnd());
        if (this.dialect == Dialect.INI && written.indexOf('=') >= 0 && written.indexOf(':') >= 0) {
            // which one separates depends on the program, so white space next to either may count
            return written;
        }
        final var separator = text.charAt(entry.separator());
        if (separator == ':' && entry.valueStart() == entry.separator() + 1) {
            return written;
        }
        final var key = entry.key();
        final var padding = " ".repeat(Math.max(0, width - key.length()));
        final var head = separator == ':' ? key + ":" + padding : key + padding + " " + separator;
        return entry.value().isEmpty() ? head : head + " " + entry.value();
    }

    // the width of the longest key of the block of each entry, by the index of its line
    private static int[] widths(final List<IniLines.Line> lines) {
        final var widths = new int[lines.size()];
        var index = 0;
        while (index < lines.size()) {
            var end = index;
            var width = 0;
            while (end < lines.size() && lines.get(end) instanceof final IniLines.Entry entry) {
                width = Math.max(width, entry.key().length());
                end++;
            }
            for (var line = index; line < end; line++) {
                widths[line] = width;
            }
            index = Math.max(end, index + 1);
        }
        return widths;
    }
}
