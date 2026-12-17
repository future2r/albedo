package name.ulbricht.albedo.lang.html;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;

import java.time.Duration;
import java.util.List;
import java.util.Locale;

import name.ulbricht.albedo.spi.Diagnostic;
import name.ulbricht.albedo.spi.Fix;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

final class HtmlValidatorTest {

    private final HtmlValidator validator = new HtmlValidator();
    private Locale locale;

    @BeforeEach
    void english() {
        this.locale = Locale.getDefault();
        Locale.setDefault(Locale.ROOT);
    }

    @AfterEach
    void restore() {
        Locale.setDefault(this.locale);
    }

    @Test
    void aProperDocumentHasNoProblems() {
        assertValid("<!DOCTYPE html>\n<html lang=en>\n<head><meta charset=utf-8><title>T &amp; U</title></head>\n"
                + "<body><p>a &amp; b &copy; &#169; &#x20AC; & c<br><img src=x alt=''>\n"
                + "<ul><li>one<li>two</ul><svg><circle r=\"1\"/></svg>\n"
                + "<script>if (a < b && c) { d('</p>'); }</script></body>\n</html>\n");
        assertValid("<p>A fragment needs no document type</p>");
    }

    @Test
    void anEndTagWithoutAnOpenElement() {
        final var text = "<div>x</dvi>";
        final var diagnostics = this.validator.validate(text);
        assertEquals(List.of("1 WARNING <div> is not closed",
                "6 ERROR There is no open element <dvi> that this end tag closes"), describe(diagnostics));
        assertValid(apply(text, fix(text, "Change to </div>")));
        assertEquals("<div>x", apply(text, fix(text, "Remove </dvi>")));
    }

    @Test
    void anEndTagOfAVoidElement() {
        final var text = "<p>a<br></br></p>";
        assertEquals(List.of("8 ERROR <br> is a void element and has no end tag"),
                describe(this.validator.validate(text)));
        assertValid(apply(text, fix(text, "Remove </br>")), "<p>a<br></p>");
    }

    @Test
    void anElementClosedByTheEndTagOfAnElementAroundIt() {
        final var text = "<b><i>x</b>";
        assertEquals(List.of("7 WARNING <i> is not closed before </b>"), describe(this.validator.validate(text)));
        assertValid(apply(text, fix(text, "Insert </i> before")), "<b><i>x</i></b>");
        final var two = "<div><b><i>x</div>";
        assertEquals(List.of("12 WARNING </i></b> are missing before </div>"),
                describe(this.validator.validate(two)));
        assertValid(apply(two, fix(two, "Insert </i></b> before")), "<div><b><i>x</i></b></div>");
    }

    @Test
    void elementsOpenAtTheEnd() {
        final var text = "<div>\n  <span>x\n";
        assertEquals(List.of("1 WARNING <div> is not closed", "9 WARNING <span> is not closed"),
                describe(this.validator.validate(text)));
        assertValid(apply(text, fix(text, "Add </span></div> at the end")), text + "</span></div>\n");
        final var inner = apply(text, fix(text, "Add </span> at the end"));
        assertEquals(text + "</span>\n", inner, "the inner element alone");
        assertEquals(List.of("1 WARNING <div> is not closed"), describe(this.validator.validate(inner)));
        assertValid("<ul><li>a<li>b</ul><p>x<p>y<table><tr><td>1</table>");
    }

    @Test
    void aSelfClosingTagOfAnHtmlElement() {
        final var text = "<div />text";
        assertEquals(List.of("5 WARNING In HTML, /> does not close <div>; it stays open"),
                describe(this.validator.validate(text)));
        assertValid(apply(text, fix(text, "Write <div></div>")), "<div></div>text");
        assertValid("<br/><img src=x /><svg><path d=\"M0\"/></svg>");
    }

    @Test
    void anAttributeTwice() {
        final var text = "<a href=\"x\" class=c HREF='y'>t</a>";
        assertEquals(List.of("20 WARNING The attribute HREF is set twice; the browser ignores the second one"),
                describe(this.validator.validate(text)));
        assertValid(apply(text, fix(text, "Remove the second HREF")), "<a href=\"x\" class=c>t</a>");
    }

    @Test
    void unknownNamedReferences() {
        final var text = "<p title=\"&bar;\">&foo; &amp; &#169; &euro;</p><script>a &baz; b</script>";
        assertEquals(List.of("10 WARNING &bar; is not a character reference of HTML",
                "17 WARNING &foo; is not a character reference of HTML"), describe(this.validator.validate(text)));
        final var single = "<p>&foo;</p>";
        assertValid(apply(single, fix(single, "Write & as &amp;")), "<p>&amp;foo;</p>");
    }

    @Test
    void anIdTwice() {
        assertEquals(List.of("21 WARNING The id \"a\" is used in line 1 already"),
                describe(this.validator.validate("<p id=a></p>\n<div id=a></div><b id=b></b>")));
    }

    @Test
    void aDocumentWithoutItsType() {
        final var text = "<!-- c -->\n<html><body></body></html>";
        assertEquals(List.of("12 WARNING The document has no <!DOCTYPE html>; browsers show it in quirks mode"),
                describe(this.validator.validate(text)));
        assertValid(apply(text, fix(text, "Insert <!DOCTYPE html>")),
                "<!-- c -->\n<!DOCTYPE html>\n<html><body></body></html>");
    }

    @Test
    void theTypeIsNotInsertedIntoAComment() {
        for (final var comment : List.of("<!--\n copyright\n-->", "<!--\n a --> <!-- b -->\t")) {
            final var text = comment + "<html></html>";
            assertValid(apply(text, fix(text, "Insert <!DOCTYPE html>")),
                    comment + "<!DOCTYPE html>\n<html></html>");
        }
        final var indented = "<!-- c -->\n  <html></html>";
        assertValid(apply(indented, fix(indented, "Insert <!DOCTYPE html>")),
                "<!-- c -->\n<!DOCTYPE html>\n  <html></html>");
    }

    @Test
    void manyOpenElementsAreCheckedQuickly() {
        final var count = 50_000;
        final var diagnostics = assertTimeoutPreemptively(Duration.ofSeconds(20),
                () -> this.validator.validate("<b>".repeat(count)));
        assertEquals(count, diagnostics.size());
        final var fixes = diagnostics.stream().map(Diagnostic::fixes).toList();
        assertEquals("Add </b></b> at the end", fixes.get(count - 2).getFirst().title());
        assertEquals(1, fixes.get(count - HtmlValidator.MAX_CLOSED).size());
        assertEquals(List.of(), fixes.get(count - HtmlValidator.MAX_CLOSED - 1), "too many end tags for one fix");
    }

    @Test
    void tagsAndCommentsWithoutTheirEnd() {
        assertEquals(List.of("0 ERROR This tag has no closing >"),
                describe(this.validator.validate("<p class=\"a>x")));
        assertEquals(List.of("3 ERROR This comment is not closed with -->"),
                describe(this.validator.validate("<p><!-- x")));
    }

    private void assertValid(final String text) {
        assertEquals(List.of(), describe(this.validator.validate(text)), text);
    }

    private void assertValid(final String text, final String expected) {
        assertEquals(expected, text);
        assertValid(text);
    }

    private static List<String> describe(final List<Diagnostic> diagnostics) {
        return diagnostics.stream().map(diagnostic -> diagnostic.offset() + " " + diagnostic.severity() + " "
                + diagnostic.message()).toList();
    }

    private Fix fix(final String text, final String title) {
        return this.validator.validate(text).stream().flatMap(diagnostic -> diagnostic.fixes().stream())
                .filter(fix -> fix.title().equals(title)).findFirst()
                .orElseThrow(() -> new AssertionError("No fix " + title + " for " + text));
    }

    private static String apply(final String text, final Fix fix) {
        final var result = new StringBuilder(text);
        for (final var replacement : fix.replacements().reversed()) {
            result.replace(replacement.offset(), replacement.offset() + replacement.length(), replacement.text());
        }
        return result.toString();
    }
}
