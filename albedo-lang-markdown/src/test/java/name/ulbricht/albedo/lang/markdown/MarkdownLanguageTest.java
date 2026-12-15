package name.ulbricht.albedo.lang.markdown;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import java.text.MessageFormat;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.ResourceBundle;
import java.util.Set;

import name.ulbricht.albedo.spi.Language;
import name.ulbricht.albedo.spi.LanguageCommand;
import name.ulbricht.albedo.spi.Match;

import org.junit.jupiter.api.Test;

final class MarkdownLanguageTest {

    private final MarkdownLanguage markdown = new MarkdownLanguage();

    @Test
    void isProvidedAsAService() {
        final var provides = MarkdownLanguage.class.getModule().getDescriptor().provides();
        assertEquals(1, provides.size());
        final var service = provides.iterator().next();
        assertEquals(Language.class.getName(), service.service());
        assertEquals(List.of(MarkdownLanguage.class.getName()), service.providers());
    }

    @Test
    void claimsItsExtensionsAndBringsItsFeatures() {
        assertEquals("markdown", this.markdown.id());
        assertEquals(Set.of("md", "markdown", "mdown", "mkd", "mkdn"), this.markdown.extensions());
        assertTrue(this.markdown.highlighter().isPresent());
        assertTrue(this.markdown.validator().isPresent());
        assertTrue(this.markdown.formatter().isPresent());
        assertTrue(this.markdown.outliner().isPresent());
        assertTrue(this.markdown.escaper().isEmpty());
        assertEquals(StandardCharsets.UTF_8, this.markdown.defaultCharset());
        assertEquals(List.of("toc", "align-table", "copy-anchor", "toggle-task"),
                this.markdown.commands().stream().map(LanguageCommand::id).toList());
    }

    @Test
    void aHeadingAtTheStartIsPossibleAndMoreMarkupLikely() {
        assertEquals(Match.POSSIBLE, this.markdown.detect("# Title\n\nSome text."));
        assertEquals(Match.LIKELY, this.markdown.detect("\n# Title\n\n- item\n"));
        assertEquals(Match.LIKELY, this.markdown.detect("# Title\nSee [x](y)."));
        assertEquals(Match.POSSIBLE, this.markdown.detect("---\ntitle: x\n---\n"));
        assertEquals(Match.LIKELY, this.markdown.detect("---\ntitle: x\n---\n# Title\n\nSee [x](y)."));
        assertEquals(Match.LIKELY, this.markdown.detect("---\r\ntitle: x\r\n...\r\n\r\n> quote\r\n"));
        assertEquals(Match.POSSIBLE, this.markdown.detect("---\n- a\n- b\n"), "YAML: the front matter has no end");
        assertEquals(Match.POSSIBLE, this.markdown.detect("---\ntags:\n  - a\n---\n"),
                "a list in the front matter is no Markdown");
        assertEquals(Match.NONE, this.markdown.detect("#comment\nkey=value"));
        assertEquals(Match.NONE, this.markdown.detect("text"));
        assertEquals(Match.NONE, this.markdown.detect(""));
    }

    @Test
    void commentsBracketsAndContinuedLists() {
        final var rules = this.markdown.editingRules();
        assertEquals(Optional.of(new name.ulbricht.albedo.spi.EditingRules.BlockComment("<!--", "-->")),
                rules.blockComment());
        assertEquals(List.of('(', '['), rules.brackets().stream().map(pair -> pair.open()).toList());
        assertEquals("  ", rules.indent().unit());
        assertTrue(!rules.indent().opens().test("text ("), "a bracket does not indent");
        assertTrue(rules.continuer().isPresent());
    }

    @Test
    void textsExistInEnglishAndGermanAndAreValidPatterns() {
        final var name = "name.ulbricht.albedo.lang.markdown.messages";
        final var english = ResourceBundle.getBundle(name, Locale.ROOT);
        final var german = ResourceBundle.getBundle(name, Locale.GERMAN);
        assertEquals(english.keySet(), german.keySet());
        for (final var bundle : List.of(english, german)) {
            for (final var key : bundle.keySet()) {
                MessageFormat.format(bundle.getString(key), "x", "y");
            }
        }
        assertEquals("Inhaltsverzeichnis einfügen", german.getString("command.toc"));
    }
}
