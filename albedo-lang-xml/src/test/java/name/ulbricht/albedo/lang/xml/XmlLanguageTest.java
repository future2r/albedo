package name.ulbricht.albedo.lang.xml;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.ResourceBundle;
import java.util.Set;

import name.ulbricht.albedo.spi.FormatOption;
import name.ulbricht.albedo.spi.Language;
import name.ulbricht.albedo.spi.Match;

import org.junit.jupiter.api.Test;

final class XmlLanguageTest {

    private final XmlLanguage language = new XmlLanguage();

    @Test
    void isProvidedAsService() {
        // The module descriptor names the class as provider of the service
        final var provides = XmlLanguage.class.getModule().getDescriptor().provides();
        assertEquals(1, provides.size());
        final var service = provides.iterator().next();
        assertEquals(Language.class.getName(), service.service());
        assertEquals(List.of(XmlLanguage.class.getName()), service.providers());
    }

    @Test
    void claimsItsExtensions() {
        assertEquals(Set.of("xml", "xsd", "xsl", "xslt", "svg", "pom"), this.language.extensions());
    }

    @Test
    void aDeclarationIsCertainAndATagLikely() {
        assertEquals(Match.CERTAIN, this.language.detect("<?xml version=\"1.0\"?>\n<a/>"));
        assertEquals(Match.LIKELY, this.language.detect("  <project>"));
        assertEquals(Match.LIKELY, this.language.detect("<!-- note -->\n<a/>"));
        assertEquals(Match.LIKELY, this.language.detect("<!DOCTYPE note>"));
        assertEquals(Match.NONE, this.language.detect("< 3 is less"));
        assertEquals(Match.NONE, this.language.detect("{\"a\": 1}"));
        assertEquals(Match.NONE, this.language.detect("<?xmlish?>"));
        assertEquals(Match.NONE, this.language.detect("<!DOCTYPE html>\n<html><br>"));
        assertEquals(Match.NONE, this.language.detect("<HTML>"));
        assertEquals(Match.NONE, this.language.detect("<!-- note -->\n<html>"), "HTML after a comment");
        assertEquals(Match.NONE, this.language.detect("<!-- a -->\n<!-- b -->\n<!doctype html>"));
        assertEquals(Match.LIKELY, this.language.detect("<htmlReport>"), "another element");
        assertEquals(Match.LIKELY, this.language.detect("<!DOCTYPE htmlReport>"));
        assertEquals(Match.LIKELY, this.language.detect("<!-- open"));
        assertEquals(Match.LIKELY, this.language.detect("<!-- alone -->"));
        assertEquals(Match.NONE, this.language.detect("<!-- note -->\ntext"));
        assertEquals(Match.CERTAIN, this.language.detect("<?xml version=\"1.0\"?>\n"
                + "<html xmlns=\"http://www.w3.org/1999/xhtml\"/>"));
    }

    @Test
    void theDeclarationNamesTheCharset() {
        assertEquals(Optional.of(StandardCharsets.ISO_8859_1),
                this.language.declaredCharset(bytes("<?xml version=\"1.0\" encoding=\"ISO-8859-1\"?>\n<a/>")));
        assertEquals(Optional.of(Charset.forName("windows-1252")),
                this.language.declaredCharset(bytes("<?xml version='1.0' encoding='windows-1252' ?><a/>")));
        assertEquals(Optional.empty(), this.language.declaredCharset(bytes("<?xml version=\"1.0\"?><a/>")));
        assertEquals(Optional.empty(), this.language.declaredCharset(bytes("<a encoding=\"ISO-8859-1\"/>")));
        assertEquals(Optional.empty(),
                this.language.declaredCharset(bytes("<?xml version=\"1.0\" encoding=\"no-such-charset\"?>")));
        assertEquals(Optional.of(StandardCharsets.UTF_16LE),
                this.language.declaredCharset("<?xml version=\"1.0\"?>".getBytes(StandardCharsets.UTF_16LE)));
        assertEquals(Optional.of(StandardCharsets.UTF_16BE), this.language.declaredCharset(
                "<?xml version=\"1.0\" encoding=\"UTF-16\"?>".getBytes(StandardCharsets.UTF_16BE)));
        for (final var name : List.of("UTF-16", "utf-16le", "UTF-32", "UTF-32BE")) {
            assertEquals(Optional.empty(), this.language.declaredCharset(
                    bytes("<?xml version=\"1.0\" encoding=\"" + name + "\"?><a/>")), "bytes in ASCII are no " + name);
        }
    }

    @Test
    void theDeclarationNamesTheCharsetASavedFileIsIn() {
        final var latin = StandardCharsets.ISO_8859_1;
        assertEquals("<?xml version=\"1.0\" encoding='ISO-8859-1'?>\n<a/>",
                this.language.declareCharset("<?xml version=\"1.0\" encoding='UTF-8'?>\n<a/>", latin));
        assertEquals("<?xml version=\"1.0\" encoding=\"ISO-8859-1\" standalone=\"yes\"?><a/>",
                this.language.declareCharset("<?xml version=\"1.0\" standalone=\"yes\"?><a/>", latin));
        assertEquals("<?xml version=\"1.0\" encoding=\"ISO-8859-1\"?>\n<a/>",
                this.language.declareCharset("<a/>", latin));
        assertEquals("<a/>", this.language.declareCharset("<a/>", StandardCharsets.UTF_8));
        assertEquals("<?xml version=\"1.0\"?><a/>",
                this.language.declareCharset("<?xml version=\"1.0\"?><a/>", StandardCharsets.UTF_8));
        final var same = "<?xml version=\"1.0\" encoding=\"latin1\"?><a/>";
        assertEquals(same, this.language.declareCharset(same, latin), "another name of the same charset stays");
    }

    @Test
    void blockCommentsAndALineAfterAStartTagGoesDeeper() {
        final var rules = this.language.editingRules();
        assertEquals("<!--", rules.blockComment().orElseThrow().open());
        assertEquals("\"'", rules.quotes().characters());
        assertTrue(rules.quotes().where().test("<a x= "), "a value");
        assertFalse(rules.quotes().where().test("<p>He said "), "text");
        assertEquals(List.of("</"), rules.completions().stream().map(completion -> completion.trigger()).toList());
        for (final var line : List.of("<a>", "  <b x=\"1\">  ", "<a><b>")) {
            assertTrue(rules.indent().opens().test(line), line);
        }
        assertTrue(rules.indent().opens().test("<\u00DCbersicht>"), "a name may hold any letter");
        assertTrue(rules.indent().opens().test("<gr\u00F6\u00DFe x=\"1\">"));
        assertFalse(rules.indent().opens().test("<\u00DCbersicht/>"));
        for (final var line : List.of("<a/>", "<a>text</a>", "</a>", "<?xml version=\"1.0\"?>", "<!-- c -->", "text")) {
            assertFalse(rules.indent().opens().test(line), line);
        }
    }

    @Test
    void bringsItsFeatures() {
        assertTrue(this.language.highlighter().isPresent());
        assertTrue(this.language.validator().isPresent());
        assertTrue(this.language.formatter().isPresent());
        assertEquals(List.of("indent", "compact"),
                this.language.formatter().orElseThrow().options().stream().map(FormatOption::id).toList());
        assertTrue(this.language.escaper().isPresent());
        assertEquals(StandardCharsets.UTF_8, this.language.defaultCharset());
    }

    @Test
    void textsExistInEnglishAndGerman() {
        final var english = ResourceBundle.getBundle("name.ulbricht.albedo.lang.xml.messages", Locale.ROOT);
        final var german = ResourceBundle.getBundle("name.ulbricht.albedo.lang.xml.messages", Locale.GERMAN);
        assertEquals(english.keySet(), german.keySet());
        assertEquals("Als Zeichenreferenzen schreiben", german.getString("escaper.action"));
    }

    private static byte[] bytes(final String text) {
        return text.getBytes(StandardCharsets.US_ASCII);
    }
}
