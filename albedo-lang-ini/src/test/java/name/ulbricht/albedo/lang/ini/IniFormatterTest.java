package name.ulbricht.albedo.lang.ini;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;

import name.ulbricht.albedo.spi.FormatSettings;

import org.junit.jupiter.api.Test;

final class IniFormatterTest {

    private static final String MESSY = """
              ; settings  \s
            global=1
            [server]\s
            host :  example.org\s
            very_long_key=  a ; b
                and more \s
            path = C:\\Tools:x

            [ client ]
            empty =
            not valid  \s
            [unclosed
            """;

    private final IniFormatter formatter = new IniFormatter(Dialect.INI);

    @Test
    void entriesAreWrittenEvenlyAndTheRestStays() {
        assertEquals("""
                ; settings
                global = 1
                [server]
                host: example.org
                very_long_key = a ; b
                    and more
                path = C:\\Tools:x

                [ client ]
                empty =
                not valid
                [unclosed
                """, this.formatter.format(MESSY, FormatSettings.defaults()));
    }

    @Test
    void separatorsOfABlockCanBeAligned() {
        final var aligned = FormatSettings.defaults().with(IniFormatter.ALIGN, true);
        assertEquals("a   = 1\nbbb = 2\n\nc = 3", this.formatter.format("a=1\nbbb=2\n\nc=3", aligned));
        assertEquals("a:   1\nbbb: 2", this.formatter.format("a: 1\nbbb : 2", aligned));
        assertEquals("a = 1\n[s]\nbb = 2", this.formatter.format("a=1\n[s]\nbb=2", aligned), "a section ends a block");
    }

    @Test
    void whatAProgramReadsStays() {
        for (final var align : List.of(false, true)) {
            final var settings = FormatSettings.defaults().with(IniFormatter.ALIGN, align);
            final var formatted = this.formatter.format(MESSY, settings);
            assertEquals(read(MESSY), read(formatted));
            assertEquals(formatted, this.formatter.format(formatted, settings), "formatting twice changes nothing");
        }
    }

    @Test
    void indentedValuesKeepTheirIndentation() {
        final var text = "  [options]\n  install_requires =\n      requests\n    ; note\n      click  ";
        assertEquals("[options]\ninstall_requires =\n      requests\n; note\n      click",
                this.formatter.format(text, FormatSettings.defaults()));
    }

    @Test
    void valuesThatGoOnAfterBlankLinesKeepTheirIndentation() {
        assertEquals("help = first\n\n    second: part = 2\n\n  [more]\nb = 1", this.formatter.format(
                "help=first\n \n    second: part = 2 \n\n  [more]\nb=1", FormatSettings.defaults()));
        assertEquals("a = 1\n\nb = 2", this.formatter.format("  a=1\n\n  b=2", FormatSettings.defaults()),
                "a line that is not deeper is an entry of its own");
    }

    @Test
    void anIniEntryWithBothSeparatorsStaysAsWritten() {
        assertEquals("C:\\Tools=1\nurl:  http://host?a=b",
                this.formatter.format("  C:\\Tools=1\nurl:  http://host?a=b ", FormatSettings.defaults()));
        assertEquals("a = b:c", new IniFormatter(Dialect.EDITORCONFIG).format("a=b:c", FormatSettings.defaults()));
    }

    @Test
    void anEntryWithoutWhiteSpaceAfterItsColonStaysAsWritten() {
        final var text = "[paths]\nC:\\Tools\nhttp://example.com/a\nhost:2222\nempty:";
        for (final var align : List.of(false, true)) {
            assertEquals(text, this.formatter.format(text, FormatSettings.defaults().with(IniFormatter.ALIGN, align)));
        }
    }

    @Test
    void anEmptyTextStaysEmpty() {
        assertEquals("", this.formatter.format("", FormatSettings.defaults()));
        assertEquals("\n", this.formatter.format("  \n", FormatSettings.defaults()));
    }

    @Test
    void editorConfigFilesAreFormattedAlike() {
        assertEquals("root = true\n[*]\nindent_size = 2", new IniFormatter(Dialect.EDITORCONFIG)
                .format("root=true\n  [*]\nindent_size  =2", FormatSettings.defaults()));
    }

    // the sections with their keys and values, as a program reads them
    private static List<String> read(final String text) {
        return IniLines.parse(text, Dialect.INI).stream()
                .map(line -> switch (line) {
                    case IniLines.Section section -> "[" + section.name() + "]" + section.closed();
                    case IniLines.Entry entry -> entry.key() + "=" + entry.value();
                    case IniLines.Continuation continuation -> "+" + text.substring(continuation.content(),
                            continuation.contentEnd());
                    default -> "";
                })
                .filter(line -> !line.isEmpty())
                .toList();
    }
}
