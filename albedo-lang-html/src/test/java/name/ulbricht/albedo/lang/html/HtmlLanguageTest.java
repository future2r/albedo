package name.ulbricht.albedo.lang.html;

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

final class HtmlLanguageTest {

    private static final Charset WINDOWS_1252 = Charset.forName("windows-1252");

    private final HtmlLanguage language = new HtmlLanguage();

    @Test
    void isProvidedAsService() {
        final var provides = HtmlLanguage.class.getModule().getDescriptor().provides();
        assertEquals(1, provides.size());
        final var service = provides.iterator().next();
        assertEquals(Language.class.getName(), service.service());
        assertEquals(List.of(HtmlLanguage.class.getName()), service.providers());
    }

    @Test
    void claimsItsExtensions() {
        assertEquals("html", this.language.id());
        assertEquals(Set.of("html", "htm"), this.language.extensions());
    }

    @Test
    void theDocumentTypeIsCertainAndAnHtmlElementLikely() {
        assertEquals(Match.CERTAIN, this.language.detect("<!DOCTYPE html>\n<html>"));
        assertEquals(Match.CERTAIN, this.language.detect("  <!doctype HTML>"));
        assertEquals(Match.CERTAIN, this.language.detect("<!-- generated -->\n<!DOCTYPE html PUBLIC \"x\">"));
        assertEquals(Match.LIKELY, this.language.detect("<html lang=\"en\">"));
        assertEquals(Match.LIKELY, this.language.detect("<HTML>"));
        assertEquals(Match.NONE, this.language.detect("<?xml version=\"1.0\"?><html>"));
        assertEquals(Match.NONE, this.language.detect("<!DOCTYPE note>"));
        assertEquals(Match.NONE, this.language.detect("<!DOCTYPE htmlReport>"));
        assertEquals(Match.NONE, this.language.detect("<htmlish>"));
        assertEquals(Match.NONE, this.language.detect("<div>"));
        assertEquals(Match.NONE, this.language.detect("<!-- open"));
    }

    @Test
    void aMetaElementNamesTheCharset() {
        assertEquals(Optional.of(StandardCharsets.ISO_8859_1),
                this.language.declaredCharset(bytes("<html><head><meta charset=\"ISO-8859-1\">")));
        assertEquals(Optional.of(WINDOWS_1252), this.language.declaredCharset(bytes(
                "<meta http-equiv=\"Content-Type\" content=\"text/html; charset=windows-1252\">")));
        assertEquals(Optional.of(StandardCharsets.UTF_8), this.language.declaredCharset(bytes("<meta charset=utf-16>")),
                "a file without a byte order mark is no UTF-16");
        assertEquals(Optional.empty(), this.language.declaredCharset(bytes("<meta charset=\"no-such-charset\">")));
        assertEquals(Optional.empty(), this.language.declaredCharset(bytes("<!-- <meta charset=latin1> -->")));
        assertEquals(Optional.empty(), this.language.declaredCharset(bytes("<meta content=\"charset=latin1\">")));
        assertEquals(Optional.empty(), this.language.declaredCharset(
                bytes(" ".repeat(Prescan.LIMIT) + "<meta charset=latin1>")), "too late");
        assertEquals(Optional.of(WINDOWS_1252), this.language.fallbackCharset());
        assertEquals(StandardCharsets.UTF_8, this.language.defaultCharset());
    }

    @Test
    void theMetaElementNamesTheCharsetASavedFileIsIn() {
        final var latin = StandardCharsets.ISO_8859_1;
        assertEquals("<head>\n  <meta charset=\"ISO-8859-1\">\n",
                this.language.declareCharset("<head>\n  <meta charset=\"utf-8\">\n", latin));
        assertEquals("<meta http-equiv=\"Content-Type\" content=\"text/html; charset=ISO-8859-1\">",
                this.language.declareCharset(
                        "<meta http-equiv=\"Content-Type\" content=\"text/html; charset=utf-8\">", latin));
        final var same = "<meta charset=latin1>";
        assertEquals(same, this.language.declareCharset(same, latin), "another name of the same charset stays");
        assertEquals("<html>\n<head>\n  <meta charset=\"windows-1252\">\n  <title>x</title>\n</head>",
                this.language.declareCharset("<html>\n<head>\n  <title>x</title>\n</head>", WINDOWS_1252));
        assertEquals("<head><meta charset=\"ISO-8859-1\"></head>",
                this.language.declareCharset("<head></head>", latin));
        assertEquals("<!DOCTYPE html>\n<meta charset=\"ISO-8859-1\">\n<p>x",
                this.language.declareCharset("<!DOCTYPE html>\n<p>x", latin));
        assertEquals("<p>x", this.language.declareCharset("<p>x", StandardCharsets.UTF_8));
        assertEquals("<meta charset=latin1>", this.language.declareCharset("<meta charset=latin1>",
                StandardCharsets.UTF_16LE), "a Unicode charset has a byte order mark");
        assertEquals("<meta charset=\"ISO-8859-1\">\n<body><meta charset=utf-8>",
                this.language.declareCharset("<body><meta charset=utf-8>", latin), "only the head counts");
    }

    @Test
    void aMetaElementBeyondTheFirstBytesIsRenamedAndANewOneAddedAtTheStart() {
        final var latin = StandardCharsets.ISO_8859_1;
        final var style = "<style>" + "x".repeat(Prescan.LIMIT) + "</style>";
        final var text = "<head>\n" + style + "\n<meta charset=\"utf-8\">\n</head>";
        final var declared = this.language.declareCharset(text, latin);
        assertEquals("<head>\n  <meta charset=\"ISO-8859-1\">\n" + style + "\n<meta charset=\"ISO-8859-1\">\n</head>",
                declared);
        assertEquals(Optional.of(latin), this.language.declaredCharset(declared.getBytes(latin)));
        assertEquals(text.replace("utf-8", "UTF-8"), this.language.declareCharset(text.replace("utf-8", "latin1"),
                StandardCharsets.UTF_8), "UTF-8 needs no declaration at the start");
    }

    @Test
    void blockCommentsQuotesEndTagsAndALineAfterAStartTagGoesDeeper() {
        final var rules = this.language.editingRules();
        assertEquals("<!--", rules.blockComment().orElseThrow().open());
        assertEquals("\"'", rules.quotes().characters());
        assertTrue(rules.quotes().where().test("<a href= "), "a value");
        assertFalse(rules.quotes().where().test("<p>He said "), "text");
        assertEquals(List.of("</"), rules.completions().stream().map(completion -> completion.trigger()).toList());
        for (final var line : List.of("<div>", "  <ul class=\"a\">  ", "<html><body>", "<P>")) {
            assertTrue(rules.indent().opens().test(line), line);
        }
        for (final var line : List.of("<br>", "  <img src=x>", "<meta charset=utf-8>", "<p>text</p>", "</div>",
                "<div/>", "<!-- c -->", "text")) {
            assertFalse(rules.indent().opens().test(line), line);
        }
    }

    @Test
    void bringsItsFeatures() {
        assertTrue(this.language.highlighter().isPresent());
        assertTrue(this.language.validator().isPresent());
        assertTrue(this.language.outliner().isPresent());
        assertEquals(List.of("indent"),
                this.language.formatter().orElseThrow().options().stream().map(FormatOption::id).toList());
        assertTrue(this.language.escaper().isPresent());
    }

    @Test
    void textsExistInEnglishAndGerman() {
        final var english = ResourceBundle.getBundle("name.ulbricht.albedo.lang.html.messages", Locale.ROOT);
        final var german = ResourceBundle.getBundle("name.ulbricht.albedo.lang.html.messages", Locale.GERMAN);
        assertEquals(english.keySet(), german.keySet());
        assertEquals("Als Zeichenreferenzen schreiben", german.getString("escaper.action"));
    }

    private static byte[] bytes(final String text) {
        return text.getBytes(StandardCharsets.US_ASCII);
    }
}
