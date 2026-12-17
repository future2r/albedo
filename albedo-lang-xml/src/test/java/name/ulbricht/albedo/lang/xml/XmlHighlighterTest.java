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

    @Test
    void aQuoteInAnInstructionDoesNotHideItsEnd() {
        final var line = this.highlighter.highlight("<?note it's a draft?>", XmlHighlighter.Start.TEXT);
        assertEquals(XmlHighlighter.Start.TEXT, line.next());
        assertEquals(List.of("<? PUNCTUATION", "note KEYWORD", "it ATTRIBUTE", "'s a draft STRING", "?> PUNCTUATION"),
                pieces("<?note it's a draft?>", XmlHighlighter.Start.TEXT));
        assertEquals(List.of("< PUNCTUATION", "root NAME", "attr ATTRIBUTE", "= OPERATOR", "\"x\" STRING",
                "/> PUNCTUATION"), pieces("<root attr=\"x\"/>", line.next()));
    }

    @Test
    void anInstructionInTheSubsetEndsThere() {
        final var subset = this.highlighter.highlight("<!DOCTYPE a [", XmlHighlighter.Start.TEXT).next();
        final var line = "<?note it's a draft?><!ENTITY e \"x\">";
        assertEquals(List.of("<? PUNCTUATION", "note KEYWORD", "it ATTRIBUTE", "'s a draft STRING", "?> PUNCTUATION",
                "<!ENTITY KEYWORD", "e NAME", "\"x\" STRING", "> PUNCTUATION"), pieces(line, subset));
        assertEquals(subset, this.highlighter.highlight(line, subset).next());
        final var open = this.highlighter.highlight("<?note it's", subset).next();
        assertEquals(List.of("a ] > draft STRING", "?> PUNCTUATION", "] PUNCTUATION"), pieces("a ] > draft?>]", open),
                "also in the next line");
    }

    @Test
    void theMarkOfAParameterEntityIsNoError() {
        final var subset = this.highlighter.highlight("<!DOCTYPE a [", XmlHighlighter.Start.TEXT).next();
        assertEquals(List.of("<!ENTITY KEYWORD", "% PUNCTUATION", "common NAME", "SYSTEM KEYWORD",
                "\"c.ent\" STRING", "> PUNCTUATION", "%common; ESCAPE"),
                pieces("<!ENTITY % common SYSTEM \"c.ent\"> %common;", subset));
    }

    @Test
    void aCommentEndsOnlyAfterItsStart() {
        final var comment = this.highlighter.highlight("<!--> still comment", XmlHighlighter.Start.TEXT);
        assertEquals(List.of("<!--> still comment COMMENT"), pieces("<!--> still comment", XmlHighlighter.Start.TEXT));
        assertEquals(new XmlHighlighter.Start(XmlHighlighter.Mode.COMMENT, ' ', XmlHighlighter.Mode.CONTENT),
                comment.next());
        assertEquals(List.of("--> COMMENT"), pieces("-->", comment.next()));
        assertEquals(XmlHighlighter.Mode.COMMENT,
                ((XmlHighlighter.Start) this.highlighter.highlight("<!--->", XmlHighlighter.Start.TEXT).next()).mode());
        final var subset = this.highlighter.highlight("<!DOCTYPE a [", XmlHighlighter.Start.TEXT).next();
        assertEquals(new XmlHighlighter.Start(XmlHighlighter.Mode.COMMENT, ' ', XmlHighlighter.Mode.SUBSET),
                this.highlighter.highlight("<!-->", subset).next());
    }

    @Test
    void aLiteralInTheDocumentTypeGoesOnInTheNextLine() {
        final var subset = this.highlighter.highlight("<!DOCTYPE a [", XmlHighlighter.Start.TEXT).next();
        final var literal = this.highlighter.highlight("<!ENTITY e \"one", subset).next();
        assertEquals(new XmlHighlighter.Start(XmlHighlighter.Mode.VALUE, '"', XmlHighlighter.Mode.SUBSET), literal);
        assertEquals(List.of("two > ] x\" STRING", "> PUNCTUATION"), pieces("two > ] x\">", literal));
        assertEquals(subset, this.highlighter.highlight("two > ] x\">", literal).next());
    }

    private List<String> pieces(final String line, final Highlighter.State state) {
        return this.highlighter.highlight(line, state).tokens().stream()
                .map(token -> line.substring(token.start(), token.end()) + " " + token.type())
                .toList();
    }
}
