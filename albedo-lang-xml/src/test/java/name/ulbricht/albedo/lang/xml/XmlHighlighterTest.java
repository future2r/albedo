package name.ulbricht.albedo.lang.xml;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;

import name.ulbricht.albedo.spi.Highlighter;

import org.junit.jupiter.api.Test;

final class XmlHighlighterTest {

    private final XmlHighlighter highlighter = new XmlHighlighter();

    @Test
    void tagsAttributesValuesAndReferences() {
        assertEquals(List.of("<? PUNCTUATION", "xml KEYWORD", "version ATTRIBUTE", "= OPERATOR", "\"1.0\" STRING",
                "?> PUNCTUATION"), pieces("<?xml version=\"1.0\"?>", XmlHighlighter.Start.TEXT));
        assertEquals(List.of("< PUNCTUATION", "a NAME", "href ATTRIBUTE", "= OPERATOR", "'x? STRING",
                "&amp; ESCAPE", "y' STRING", "> PUNCTUATION", "&#x20AC; ESCAPE", "</ PUNCTUATION", "a NAME",
                "> PUNCTUATION", "<!-- c --> COMMENT", "< PUNCTUATION", "br NAME", "/> PUNCTUATION"),
                pieces("<a href='x?&amp;y'>Euro &#x20AC;</a><!-- c --><br/>", XmlHighlighter.Start.TEXT));
    }

    @Test
    void mistakesAreErrors() {
        assertEquals(List.of("& ERROR", "< ERROR", "]]> ERROR"), pieces("A & B < 3 ]]> x", XmlHighlighter.Start.TEXT));
        assertEquals(List.of("< PUNCTUATION", "a NAME", "b ATTRIBUTE", "= OPERATOR", "\" STRING", "< ERROR",
                "\" STRING", "! ERROR", "> PUNCTUATION"), pieces("<a b=\"<\"!>", XmlHighlighter.Start.TEXT));
    }

    @Test
    void commentsCdataTagsAndValuesGoOnInTheNextLines() {
        final var comment = this.highlighter.highlight("x <!-- open", XmlHighlighter.Start.TEXT).next();
        assertEquals(new XmlHighlighter.Start(XmlHighlighter.Mode.COMMENT, ' ', XmlHighlighter.Mode.CONTENT), comment);
        assertEquals(List.of("still --> COMMENT", "< PUNCTUATION", "a NAME"), pieces("still --> <a", comment));
        final var tag = this.highlighter.highlight("<a", XmlHighlighter.Start.TEXT).next();
        final var value = this.highlighter.highlight("  b=\"one", tag).next();
        assertEquals(new XmlHighlighter.Start(XmlHighlighter.Mode.VALUE, '"', XmlHighlighter.Mode.TAG), value);
        assertEquals(List.of("two\" STRING", "> PUNCTUATION"), pieces("two\">", value));
        final var cdata = this.highlighter.highlight("<![CDATA[ a < b", XmlHighlighter.Start.TEXT).next();
        assertEquals(List.of("]]> PUNCTUATION"), pieces("c ]]>", cdata));
    }

    @Test
    void theDocumentTypeWithItsSubset() {
        final var start = this.highlighter.highlight("<!DOCTYPE note SYSTEM \"note.dtd\" [", XmlHighlighter.Start.TEXT);
        assertEquals(List.of("<!DOCTYPE KEYWORD", "note NAME", "SYSTEM KEYWORD", "\"note.dtd\" STRING",
                "[ PUNCTUATION"), pieces("<!DOCTYPE note SYSTEM \"note.dtd\" [", XmlHighlighter.Start.TEXT));
        assertEquals(List.of("<!ENTITY KEYWORD", "e NAME", "\"&#169;\" STRING", "> PUNCTUATION"),
                pieces("<!ENTITY e \"&#169;\">", start.next()));
        assertEquals(List.of("] PUNCTUATION", "> PUNCTUATION", "< PUNCTUATION", "note NAME"),
                pieces("]> <note", start.next()));
    }

    private List<String> pieces(final String line, final Highlighter.State state) {
        return this.highlighter.highlight(line, state).tokens().stream()
                .map(token -> line.substring(token.start(), token.end()) + " " + token.type())
                .toList();
    }
}
