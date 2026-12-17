package name.ulbricht.albedo.lang.html;

import java.nio.charset.Charset;
import java.util.Locale;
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

/// HTML files. The charset comes from a `meta` element at the start when the file has no byte order mark; new files
/// are UTF-8, and a file that is neither valid UTF-8 nor declares a charset is read as windows-1252, as browsers do.
public final class HtmlLanguage implements Language {

    // a line that ends with a start tag, whose element the next line is in, unless it is a void element
    private static final Pattern OPENS = Pattern.compile("<([A-Za-z][^\\s/>]*)(?:\\s[^<>]*)?(?<!/)>\\s*$");
    // the end of a line up to the caret where a quote starts a value: after the = of an attribute
    private static final Pattern VALUE = Pattern.compile("=\\s*$");
    // the start of an html element
    private static final Pattern HTML = Pattern.compile("<html[\\s>]");
    // the document type of HTML, not that of an element whose name only starts with html
    private static final Pattern DOCTYPE = Pattern.compile("<!doctype\\s*html(?:[\\s>]|$)");

    /// Created by [java.util.ServiceLoader].
    public HtmlLanguage() {
    }

    @Override
    public String id() {
        return "html";
    }

    @Override
    public String displayName() {
        return Texts.get("language.name");
    }

    @Override
    public Set<String> extensions() {
        return Set.of("html", "htm");
    }

    /// Rates the first characters: `<!DOCTYPE html>` says that the text is HTML, an `html` element at the start makes
    /// it likely. Comments may come before them.
    @Override
    public Match detect(final CharSequence head) {
        var text = head.toString().stripLeading();
        while (text.startsWith("<!--")) {
            final var end = text.indexOf("-->");
            if (end < 0) {
                return Match.NONE;
            }
            text = text.substring(end + 3).stripLeading();
        }
        final var lower = text.toLowerCase(Locale.ROOT);
        if (DOCTYPE.matcher(lower).lookingAt()) {
            return Match.CERTAIN;
        }
        return HTML.matcher(lower).lookingAt() ? Match.LIKELY : Match.NONE;
    }

    @Override
    public Optional<Charset> declaredCharset(final byte[] head) {
        return Prescan.charset(head);
    }

    @Override
    public Optional<Charset> fallbackCharset() {
        return Optional.of(Charset.forName("windows-1252"));
    }

    /// Names the charset in the `meta` element, so that a browser reads the file in the charset it is saved in, or in a
    /// larger one with the same characters, such as windows-1252 for ISO-8859-1.
    @Override
    public String declareCharset(final String text, final Charset charset) {
        return Prescan.declare(text, charset);
    }

    /// Block comments `<!-- -->`; the line after a start tag goes one level deeper, by two spaces as the formatter
    /// indents, unless it is a void element such as `<br>`; quotes are closed after the `=` of an attribute, and `</`
    /// is completed to the end tag of the open element.
    @Override
    public EditingRules editingRules() {
        return EditingRules.NONE.withBlockComment("<!--", "-->")
                .withIndent(new IndentRule("  ", HtmlLanguage::opens))
                .withQuotes("\"'", before -> VALUE.matcher(before).find()).withCompletion("</", new EndTags());
    }

    @Override
    public Optional<Highlighter> highlighter() {
        return Optional.of(new HtmlHighlighter());
    }

    @Override
    public Optional<Validator> validator() {
        return Optional.of(new HtmlValidator());
    }

    /// The elements, as [HtmlOutliner] finds them.
    @Override
    public Optional<Outliner> outliner() {
        return Optional.of(new HtmlOutliner());
    }

    @Override
    public Optional<Formatter> formatter() {
        return Optional.of(new HtmlFormatter());
    }

    @Override
    public Optional<CharacterEscaper> escaper() {
        return Optional.of(new HtmlEscapes());
    }

    // whether the line after a line goes one level deeper
    private static boolean opens(final String line) {
        final var matcher = OPENS.matcher(line);
        return matcher.find() && !Elements.VOID.contains(Elements.key(matcher.group(1)));
    }
}
