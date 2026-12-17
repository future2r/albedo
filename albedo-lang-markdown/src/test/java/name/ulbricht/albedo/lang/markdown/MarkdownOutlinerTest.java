package name.ulbricht.albedo.lang.markdown;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Map;

import name.ulbricht.albedo.lang.markdown.LineScanner.Kind;
import name.ulbricht.albedo.spi.Symbol;
import name.ulbricht.albedo.spi.SymbolKind;

import org.junit.jupiter.api.Test;

final class MarkdownOutlinerTest {

    @Test
    void headingsFormATree() {
        final var text = "# A\ntext\n## B\n### C\n## *D*\nE\n=\n```\n# no\n```\n";
        final var outline = new MarkdownOutliner().outline(text);
        assertTrue(outline.complete());
        assertEquals(List.of("A", "E"), outline.roots().stream().map(Symbol::name).toList());
        final var a = outline.roots().get(0);
        assertEquals(List.of("B", "D"), a.children().stream().map(Symbol::name).toList());
        assertEquals(List.of("C"), a.children().get(0).children().stream().map(Symbol::name).toList());
        assertEquals(0, a.start());
        assertEquals(text.indexOf("E\n="), a.end());
        assertEquals(2, a.offset());
        assertEquals(SymbolKind.OBJECT, a.kind());
        assertEquals(text.length(), outline.roots().get(1).end());
    }

    @Test
    void namesAndAnchorsAreTheShownText() {
        final var titles = Map.of("`List<String>` usage", List.of("List<String> usage", "liststring-usage"),
                "_Optional_ step", List.of("Optional step", "optional-step"),
                "Use a\\*b", List.of("Use a*b", "use-ab"),
                "Q&amp;A", List.of("Q&A", "qa"),
                "`` a`b `` &#x41;&#66;&#0;&unknown;", List.of("a`b AB\uFFFD&unknown;", "ab-abunknown"),
                "snake_case **b** ~~c~~ <i>d</i>", List.of("snake_case b c d", "snake_case-b-c-d"),
                "[*a*](/x \"t\") ![b](y.png) [c][d] [e]", List.of("a b c [e]", "a-b-c-e"),
                "[![Build](b.svg)](x) Name", List.of("Build Name", "build-name"),
                "<https://a.org> https://b.org", List.of("https://a.org https://b.org", "httpsaorg-httpsborg"));
        titles.forEach((title, expected) -> {
            final var name = new MarkdownOutliner().outline("## " + title + "\n").roots().get(0).name();
            assertEquals(expected, List.of(name, Slugs.slug(title)), title);
        });
    }

    @Test
    void aBreakAfterAListIsNoHeading() {
        for (final var text : List.of("1. Step one\n   with details\n---\n\n# Next\n", "> a\nlazy\n---\n# Next\n",
                "---\n# Next\n")) {
            assertEquals(List.of("Next"), new MarkdownOutliner().outline(text).roots().stream().map(Symbol::name)
                    .toList(), text);
        }
        assertEquals(List.of("b"), new MarkdownOutliner().outline("- a\n\n  b\n  ---\n").roots().stream()
                .map(Symbol::name).toList(), "an underline in the same item");
    }

    @Test
    void everyAnchorIsGivenOnce() {
        assertEquals(List.of("a", "a-1", "a-1-1", "a-2"),
                Slugs.anchors(Document.parse("# a\n# a\n# a-1\n# a\n").headings()));
        assertEquals(List.of("a-1", "a", "a-2"), Slugs.anchors(Document.parse("# a-1\n# a\n# a\n").headings()));
    }

    @Test
    void headingsInItems() {
        final var text = "- + a\n    *b*\n    ---\n- # c\n  d\n  ===\n- > e\n  lazy\n  ---\n";
        final var headings = Document.parse(text).headings();
        assertEquals(List.of("a *b*", "d"), headings.stream().map(Document.Heading::title).toList());
        assertEquals(List.of(text.indexOf("a"), text.indexOf("d")),
                headings.stream().map(Document.Heading::titleOffset).toList());
        assertEquals(List.of("Head"), new MarkdownOutliner().outline("1. ```\n   # a\n   ```\n\n# Head\n").roots()
                .stream().map(Symbol::name).toList(), "code is no heading");
    }

    @Test
    void theParagraphOfAnItemOrAQuoteGoesOn() {
        assertEquals(List.of(Kind.ITEM, Kind.TEXT, Kind.TEXT), kinds("- [ ] a\n      b\n    c"));
        assertEquals(List.of(Kind.QUOTE, Kind.TEXT, Kind.TEXT, Kind.BREAK), kinds("> a\n    b\nc\n---"));
        assertEquals(List.of(Kind.ITEM, Kind.UNDERLINE, Kind.TEXT, Kind.UNDERLINE, Kind.TEXT, Kind.UNDERLINE),
                kinds("- a\n   ===\nb\n=====\nc\n---"));
        for (final var first : List.of("# a", "[a]: /x", "~~~", "***", "     a", "")) {
            assertEquals(List.of(Kind.ITEM, first.equals("~~~") ? Kind.FENCE_CODE : Kind.INDENTED_CODE),
                    kinds("- " + first + "\n          b"), first);
        }
        assertEquals(List.of("a", "b", "c"), Document.parse("- x\n- a\n  ---\n\nb\n=\nc\n-\n").headings().stream()
                .map(Document.Heading::title).toList());
    }

    @Test
    void htmlInAnItemEndsWithTheItem() {
        assertEquals(List.of(Kind.ITEM, Kind.BLANK, Kind.HTML, Kind.HTML, Kind.HTML, Kind.HEADING),
                kinds("- a\n\n  <details>\n  x\n  </details>\n# b"));
        for (final var html : List.of("<div>", "<!-- x", "<pre>")) {
            final var kind = html.startsWith("<!") ? Kind.COMMENT : Kind.HTML;
            assertEquals(List.of(Kind.ITEM, kind, Kind.ITEM), kinds("- a\n  " + html + "\n- b"));
            assertEquals(List.of(Kind.ITEM, kind, Kind.ITEM), kinds("- " + html + "\n  # a\n- b"));
        }
    }

    @Test
    void anchorsKeepMarksAndConnectors() {
        assertEquals("️-setup", Slugs.slug("⚙️ Setup"));
        assertEquals("हिन्दी", Slugs.slug("हिन्दी"));
        assertEquals("a‿b⃣", Slugs.slug("a‿b⃣!"));
    }

    @Test
    void aTabInAQuoteReachesToTheColumnOfTheLine() {
        assertEquals(List.of(Kind.QUOTE, Kind.TEXT, Kind.BREAK), kinds("> \t1. a\nb\n---"));
        assertEquals(List.of(Kind.QUOTE, Kind.TEXT, Kind.UNDERLINE), kinds(">\t\tcode\nb\n---"));
    }

    @Test
    void anItemAfterALazyLineOfAQuoteStartsAList() {
        assertEquals(List.of(Kind.QUOTE, Kind.TEXT, Kind.ITEM, Kind.ITEM), kinds("> q\nlazy\n-\n*   v"));
        assertEquals(List.of(Kind.QUOTE, Kind.TEXT, Kind.ITEM), kinds("> q\nlazy\n2. x"));
        assertEquals(List.of("H"), new MarkdownOutliner().outline("> q\nlazy\n-\nH\n---\n").roots().stream()
                .map(Symbol::name).toList());
        assertEquals(List.of(Kind.TEXT, Kind.TEXT), kinds("a\n2. x"), "a paragraph outside of a quote goes on");
    }

    @Test
    void anEmptyItemEndsAtABlankLine() {
        assertEquals(List.of("b"), new MarkdownOutliner().outline("-\n\n  b\n---\n").roots().stream().map(Symbol::name)
                .toList());
        assertEquals(List.of(Kind.ITEM, Kind.BLANK, Kind.TEXT, Kind.BREAK), kinds("- -\n\n  b\n---"),
                "the item around it goes on");
        assertEquals(List.of(Kind.ITEM, Kind.TEXT, Kind.BLANK, Kind.TEXT, Kind.BREAK), kinds("-\n  a\n\n  b\n---"),
                "an item whose text starts on the next line goes on");
    }

    private static List<Kind> kinds(final String text) {
        return Document.parse(text).lines().stream().map(entry -> entry.line().kind()).toList();
    }
}
