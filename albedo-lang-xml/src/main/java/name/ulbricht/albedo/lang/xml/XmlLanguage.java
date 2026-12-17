package name.ulbricht.albedo.lang.xml;

import java.nio.charset.Charset;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;

import name.ulbricht.albedo.spi.CharacterEscaper;
import name.ulbricht.albedo.spi.EditingRules;
import name.ulbricht.albedo.spi.Formatter;
import name.ulbricht.albedo.spi.Highlighter;
import name.ulbricht.albedo.spi.IndentRule;
import name.ulbricht.albedo.spi.Language;
import name.ulbricht.albedo.spi.Match;
import name.ulbricht.albedo.spi.Outliner;
import name.ulbricht.albedo.spi.Validator;

/// XML files, also schemas, stylesheets, SVG graphics and Maven POMs. The charset comes from the XML declaration
/// when the file has no byte order mark; new files are UTF-8, the default of XML.
public final class XmlLanguage implements Language {

    // a line that ends with a start tag, not with an empty-element tag; its name as Names knows it
    private static final Pattern OPENS = Pattern.compile("<[A-Za-z_:[^\\x00-\\x7F]][-\\w.:[^\\x00-\\x7F]]*"
            + "(?:\\s[^<>]*)?(?<!/)>\\s*$");
    // the end of a line up to the caret where a quote starts a value: after the = of an attribute
    private static final Pattern VALUE = Pattern.compile("=\\s*$");
    // the document type or the root element of HTML, not an element whose name only starts with html
    private static final Pattern HTML = Pattern.compile("(?i)<(?:!doctype\\s*)?html(?:[\\s>]|$)");

    /// Created by [java.util.ServiceLoader].
    public XmlLanguage() {
    }

    @Override
    public String id() {
        return "xml";
    }

    @Override
    public String displayName() {
        return Texts.get("language.name");
    }

    @Override
    public Set<String> extensions() {
        return Set.of("xml", "xsd", "xsl", "xslt", "svg", "pom");
    }

    /// Rates the first characters: an XML declaration says that the text is XML; a tag or a document type at the
    /// start or after comments makes it likely, unless it is HTML, and so do comments alone.
    @Override
    public Match detect(final CharSequence head) {
        final var text = head.toString().stripLeading();
        if (text.startsWith("<?xml") && text.length() > 5 && Character.isWhitespace(text.charAt(5))) {
            return Match.CERTAIN;
        }
        var content = text;
        while (content.startsWith("<!--")) {
            final var end = content.indexOf("-->");
            if (end < 0) {
                return Match.LIKELY;
            }
            content = content.substring(end + 3).stripLeading();
        }
        if (HTML.matcher(content).lookingAt()) {
            // HTML, which is no XML unless it says so with a declaration
            return Match.NONE;
        }
        if (content.isEmpty() && !text.isEmpty() || content.startsWith("<!DOCTYPE")
                || content.length() > 1 && content.charAt(0) == '<' && Names.isStart(content.charAt(1))) {
            return Match.LIKELY;
        }
        return Match.NONE;
    }

    @Override
    public Optional<Charset> declaredCharset(final byte[] head) {
        return Prolog.charset(head);
    }

    /// Names the charset in the XML declaration, so that a reader takes the charset the file is saved in.
    @Override
    public String declareCharset(final String text, final Charset charset) {
        return Prolog.declare(text, charset);
    }

    /// Block comments `<!-- -->`; the line after a start tag goes one level deeper, by two spaces as the formatter
    /// indents; quotes are closed after the `=` of an attribute, and `</` is completed to the end tag of the open
    /// element.
    @Override
    public EditingRules editingRules() {
        return EditingRules.NONE.withBlockComment("<!--", "-->")
                .withIndent(new IndentRule("  ", line -> OPENS.matcher(line).find()))
                .withQuotes("\"'", before -> VALUE.matcher(before).find()).withCompletion("</", new EndTags());
    }

    @Override
    public Optional<Highlighter> highlighter() {
        return Optional.of(new XmlHighlighter());
    }

    @Override
    public Optional<Validator> validator() {
        return Optional.of(new XmlValidator());
    }

    /// The elements, as [XmlOutliner] finds them.
    @Override
    public Optional<Outliner> outliner() {
        return Optional.of(new XmlOutliner());
    }

    @Override
    public Optional<Formatter> formatter() {
        return Optional.of(new XmlFormatter());
    }

    @Override
    public Optional<CharacterEscaper> escaper() {
        return Optional.of(new XmlEscapes());
    }
}
