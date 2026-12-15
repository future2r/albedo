package name.ulbricht.albedo.lang.html;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;

import name.ulbricht.albedo.spi.Highlighter;

import org.junit.jupiter.api.Test;

final class HtmlHighlighterTest {

    private final HtmlHighlighter highlighter = new HtmlHighlighter();

    @Test
    void tagsAttributesValuesAndReferences() {
        assertEquals(List.of("< PUNCTUATION", "a NAME", "href ATTRIBUTE", "= OPERATOR", "'x? STRING",
                "&amp; ESCAPE", "y' STRING", "class ATTRIBUTE", "= OPERATOR", "big STRING", "hidden ATTRIBUTE",
                "> PUNCTUATION", "&euro; ESCAPE", "</ PUNCTUATION", "a NAME", "> PUNCTUATION",
                "<!-- c --> COMMENT", "< PUNCTUATION", "br NAME", "/> PUNCTUATION"),
                pieces("<a href='x?&amp;y' class=big hidden>Euro &euro; & more</a><!-- c --><br/>",
                        HtmlHighlighter.Start.TEXT));
    }

    @Test
    void aValueWithoutQuotesMayStartWithASlash() {
        assertEquals(List.of("< PUNCTUATION", "a NAME", "href ATTRIBUTE", "= OPERATOR", "/foo/ STRING",
                "> PUNCTUATION"), pieces("<a href=/foo/>", HtmlHighlighter.Start.TEXT));
        assertEquals(List.of("< PUNCTUATION", "a NAME", "href ATTRIBUTE", "= OPERATOR", "> PUNCTUATION"),
                pieces("<a href=>", HtmlHighlighter.Start.TEXT));
    }

    @Test
    void theDocumentType() {
        assertEquals(List.of("<!DOCTYPE KEYWORD", "html NAME", "> PUNCTUATION"),
                pieces("<!DOCTYPE html>", HtmlHighlighter.Start.TEXT));
        assertEquals(List.of("<!doctype KEYWORD", "HTML NAME", "PUBLIC KEYWORD",
                "\"-//W3C//DTD HTML 4.01//EN\" STRING", "> PUNCTUATION"),
                pieces("<!doctype HTML PUBLIC \"-//W3C//DTD HTML 4.01//EN\">", HtmlHighlighter.Start.TEXT));
    }

    @Test
    void aLessThanSignThatStartsNoTagIsText() {
        assertEquals(List.of(), pieces("a < b and c <= d & e", HtmlHighlighter.Start.TEXT));
        assertEquals(List.of("<?php echo 1 ?> COMMENT"), pieces("<?php echo 1 ?>", HtmlHighlighter.Start.TEXT));
    }

    @Test
    void quotesOutsideOfValuesAreErrors() {
        assertEquals(List.of("< PUNCTUATION", "a NAME", "\" ERROR", "x\" ATTRIBUTE", "> PUNCTUATION"),
                pieces("<a \"x\">", HtmlHighlighter.Start.TEXT));
    }

    @Test
    void scriptsAndStylesStayPlainUpToTheirEndTag() {
        assertEquals(List.of("< PUNCTUATION", "script NAME", "> PUNCTUATION", "</ PUNCTUATION", "script NAME",
                "> PUNCTUATION"), pieces("<script>if (a < b && c) { x = \"</div>\"; }</script>",
                        HtmlHighlighter.Start.TEXT));
        final var script = this.highlighter.highlight("<SCRIPT type=module>", HtmlHighlighter.Start.TEXT).next();
        assertEquals(new HtmlHighlighter.Start(HtmlHighlighter.Mode.RAW, ' ', "script", false, Foreign.NONE), script);
        final var inside = this.highlighter.highlight("  let a = '<b>&amp;';", script);
        assertEquals(List.of(), inside.tokens());
        assertEquals(script, inside.next());
        assertEquals(List.of("</ PUNCTUATION", "Script NAME", "> PUNCTUATION", "< PUNCTUATION", "p NAME",
                "> PUNCTUATION"), pieces("</Script><p>", script));
    }

    @Test
    void titlesAndTextAreasColourOnlyReferences() {
        assertEquals(List.of("< PUNCTUATION", "title NAME", "> PUNCTUATION", "&amp; ESCAPE", "</ PUNCTUATION",
                "title NAME", "> PUNCTUATION"),
                pieces("<title>Tom &amp; <b>Jerry</b></title>", HtmlHighlighter.Start.TEXT));
        final var area = this.highlighter.highlight("<textarea>", HtmlHighlighter.Start.TEXT).next();
        assertEquals(new HtmlHighlighter.Start(HtmlHighlighter.Mode.RCDATA, ' ', "textarea", false, Foreign.NONE),
                area);
        assertEquals(List.of("&lt; ESCAPE"), pieces("<p> &lt;", area));
    }

    @Test
    void commentsTagsAndValuesGoOnInTheNextLines() {
        final var comment = this.highlighter.highlight("x <!-- open", HtmlHighlighter.Start.TEXT).next();
        assertEquals(new HtmlHighlighter.Start(HtmlHighlighter.Mode.COMMENT, ' ', "", false, Foreign.NONE), comment);
        assertEquals(List.of("still --> COMMENT", "< PUNCTUATION", "a NAME"), pieces("still --> <a", comment));
        final var tag = this.highlighter.highlight("<a", HtmlHighlighter.Start.TEXT).next();
        assertEquals(new HtmlHighlighter.Start(HtmlHighlighter.Mode.TAG, ' ', "", false, Foreign.NONE), tag);
        final var value = this.highlighter.highlight("  title=\"one", tag);
        assertEquals(List.of("title ATTRIBUTE", "= OPERATOR", "\"one STRING"), pieces("  title=\"one", tag));
        assertEquals(new HtmlHighlighter.Start(HtmlHighlighter.Mode.VALUE, '"', "", false, Foreign.NONE), value.next());
        assertEquals(List.of("two\" STRING", "> PUNCTUATION"), pieces("two\">", value.next()));
        assertEquals(HtmlHighlighter.Start.TEXT, this.highlighter.highlight("two\">", value.next()).next());
        assertEquals(List.of("<!--> COMMENT", "< PUNCTUATION", "b NAME", "> PUNCTUATION"),
                pieces("<!--><b>", HtmlHighlighter.Start.TEXT));
    }

    @Test
    void aValueMayStartInTheLineAfterItsEquals() {
        final var tag = this.highlighter.highlight("<a href=", HtmlHighlighter.Start.TEXT).next();
        assertEquals(new HtmlHighlighter.Start(HtmlHighlighter.Mode.TAG, ' ', "", true, Foreign.NONE), tag);
        assertEquals(List.of("\"x\" STRING", "> PUNCTUATION"), pieces("  \"x\">", tag));
        assertEquals(List.of("x STRING", "> PUNCTUATION"), pieces("x>", tag));
    }

    @Test
    void aTagOfAScriptThatGoesOnStillLeadsIntoItsContent() {
        final var tag = this.highlighter.highlight("<script", HtmlHighlighter.Start.TEXT).next();
        assertEquals(new HtmlHighlighter.Start(HtmlHighlighter.Mode.TAG, ' ', "script", false, Foreign.NONE), tag);
        assertEquals(new HtmlHighlighter.Start(HtmlHighlighter.Mode.RAW, ' ', "script", false, Foreign.NONE),
                this.highlighter.highlight("  src=\"a.js\">", tag).next());
    }

    @Test
    void aScriptGoesOnAfterASelfClosingTagButNotInSvg() {
        assertEquals(List.of("< PUNCTUATION", "script NAME", "/> PUNCTUATION", "</ PUNCTUATION", "script NAME",
                "> PUNCTUATION"), pieces("<script/>a <b></script>", HtmlHighlighter.Start.TEXT));
        final var svg = this.highlighter.highlight("<svg", HtmlHighlighter.Start.TEXT).next();
        final var inside = this.highlighter.highlight(">", svg).next();
        assertEquals(List.of("< PUNCTUATION", "script NAME", "/> PUNCTUATION", "< PUNCTUATION", "g NAME",
                "> PUNCTUATION"), pieces("<script/><g>", inside));
        final var html = this.highlighter.highlight("<foreignObject>", inside).next();
        assertEquals(List.of("< PUNCTUATION", "script NAME", "/> PUNCTUATION"), pieces("<script/><g>", html));
        assertEquals(HtmlHighlighter.Start.TEXT, this.highlighter.highlight("</foreignObject></svg>", html).next());
        assertEquals(HtmlHighlighter.Start.TEXT, this.highlighter.highlight("<svg/>", HtmlHighlighter.Start.TEXT)
                .next());
    }

    private List<String> pieces(final String line, final Highlighter.State state) {
        return this.highlighter.highlight(line, state).tokens().stream()
                .map(token -> line.substring(token.start(), token.end()) + " " + token.type())
                .toList();
    }
}
