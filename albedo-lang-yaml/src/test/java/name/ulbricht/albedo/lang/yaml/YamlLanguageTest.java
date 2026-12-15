package name.ulbricht.albedo.lang.yaml;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import name.ulbricht.albedo.spi.CommandContext;
import name.ulbricht.albedo.spi.CommandResult;
import name.ulbricht.albedo.spi.EditingRules.BracketPair;
import name.ulbricht.albedo.spi.FormatException;
import name.ulbricht.albedo.spi.Language;
import name.ulbricht.albedo.spi.LanguageCommand;
import name.ulbricht.albedo.spi.Match;

import org.junit.jupiter.api.Test;

final class YamlLanguageTest {

    private final YamlLanguage yaml = new YamlLanguage();

    @Test
    void isProvidedAsAService() {
        final var provides = YamlLanguage.class.getModule().getDescriptor().provides();
        assertEquals(1, provides.size());
        final var service = provides.iterator().next();
        assertEquals(Language.class.getName(), service.service());
        assertEquals(List.of(YamlLanguage.class.getName()), service.providers());
    }

    @Test
    void identifierExtensionsAndCharsets() {
        assertEquals("yaml", this.yaml.id());
        assertEquals(Set.of("yaml", "yml"), this.yaml.extensions());
        assertEquals(StandardCharsets.UTF_8, this.yaml.defaultCharset());
        assertEquals(Optional.empty(), this.yaml.fallbackCharset());
        assertEquals(Optional.empty(), this.yaml.escaper());
    }

    @Test
    void recognizedByDirectiveMarkerOrKey() {
        assertEquals(Match.CERTAIN, this.yaml.detect("%YAML 1.2\n---\n"));
        assertEquals(Match.LIKELY, this.yaml.detect("# config\n---\na: 1"));
        assertEquals(Match.LIKELY, this.yaml.detect("--- !tag"));
        assertEquals(Match.POSSIBLE, this.yaml.detect("name: value\n"));
        assertEquals(Match.POSSIBLE, this.yaml.detect("- name: value\n"));
        assertEquals(Match.NONE, this.yaml.detect("{\"a\": 1}"), "JSON stays JSON");
        assertEquals(Match.NONE, this.yaml.detect("[section]\nkey=1"));
        assertEquals(Match.NONE, this.yaml.detect("key = value"));
        assertEquals(Match.NONE, this.yaml.detect(""));
    }

    @Test
    void frontMatterAboveOtherTextIsOnlyPossible() {
        assertEquals(Match.POSSIBLE,
                this.yaml.detect("---\ntitle: x\n---\n# Title\n\nSome text with a [link](a.md).\n"));
        assertEquals(Match.POSSIBLE, this.yaml.detect("---\r\ntitle: x\r\n---\r\n\r\nSome text.\r\n"));
        assertEquals(Match.LIKELY, this.yaml.detect("---\n- a\n- b\n"), "one document");
        assertEquals(Match.LIKELY, this.yaml.detect("---\na: 1\n---\n# second\nb: 2\n"), "two documents");
        assertEquals(Match.LIKELY, this.yaml.detect("---\na: 1\n---\n- item\n"));
        assertEquals(Match.LIKELY, this.yaml.detect("---\na: 1\n---\n{b: 2}\n"));
        assertEquals(Match.LIKELY, this.yaml.detect("---\na: 1\n---\n\"b c\": 2\n"));
        assertEquals(Match.LIKELY, this.yaml.detect("---\na: 1\n---\n"), "nothing follows");
        assertEquals(Match.CERTAIN, this.yaml.detect("%YAML 1.2\n---\na: 1\n---\ntext\n"));
    }

    @Test
    void editingRules() {
        final var rules = this.yaml.editingRules();
        assertEquals(Optional.of("#"), rules.lineComment());
        assertEquals(List.of(new BracketPair('{', '}'), new BracketPair('[', ']')), rules.brackets());
        assertEquals("  ", rules.indent().unit());
        assertTrue(rules.indent().opens().test("jobs:"));
        assertTrue(rules.indent().opens().test("  - steps: # the steps"));
        assertFalse(rules.indent().opens().test("  - name: x # the name:"));
        assertFalse(rules.indent().opens().test("name: x"));
        assertTrue(rules.indent().opens().test("-"));
        assertTrue(rules.indent().opens().test("run: |"));
        assertTrue(rules.indent().opens().test("list: ["));
        assertFalse(rules.indent().opens().test("url: http://x"));
        assertFalse(rules.indent().opens().test("# comment:"));
        assertTrue(rules.quotes().where().test("key: "));
        assertTrue(rules.quotes().where().test("  - "));
        assertTrue(rules.quotes().where().test("[a, "));
        assertFalse(rules.quotes().where().test("text: don"));
    }

    @Test
    void aNewLineGoesWhereTheStructureWantsIt() {
        final var next = this.yaml.editingRules().indent().next().orElseThrow();
        assertEquals("  ", next.apply("env:", "  "));
        assertEquals("    ", next.apply("- env:", "  "), "below the key, not beside it");
        assertEquals("  ", next.apply("- name: x", "  "), "the next key of the item");
        assertEquals("", next.apply("- x", "  "), "the next item");
        assertEquals("    ", next.apply("  -", "  "));
        assertEquals("  ", next.apply("a: [", "  "));
        assertEquals("    ", next.apply("jobs:\n  run: |", "  "), "below the key of a block scalar");
        assertEquals("      ", next.apply("  run: |4", "  "), "as the indicator says");
        assertEquals("    ", next.apply("run: |\n    echo \"targets:\"", "  "), "the content keeps its indentation");
        assertEquals("    ", next.apply("run: |\n    docker run [", "  "));
        assertEquals("  ", next.apply("a: b\n  c: d", "  "));
        assertEquals("      ", next.apply("- env:", "    "), "the unit in use");
        assertEquals("  ", next.apply("a: 'open", "  "), "a string goes on below its key");
        assertEquals("   ", next.apply("a: 'open\n   more", "  "), "and keeps its indentation");
    }

    @Test
    void bringsItsFeatures() {
        assertTrue(this.yaml.highlighter().isPresent());
        assertTrue(this.yaml.validator().isPresent());
        assertTrue(this.yaml.outliner().isPresent());
        assertTrue(this.yaml.formatter().isPresent());
        assertEquals(List.of("sort-keys", "sort-keys-here", "copy-path"),
                this.yaml.commands().stream().map(LanguageCommand::id).toList());
    }

    @Test
    void commands() throws FormatException {
        final var text = "b: 1\na:\n  y: 2\n  x: 3\n";
        final var commands = this.yaml.commands();
        assertEquals(new CommandResult.Replace("a:\n  x: 3\n  y: 2\nb: 1\n"),
                commands.get(0).action().run(CommandContext.at(text, 0)));
        assertEquals(new CommandResult.Replace("b: 1\na:\n  x: 3\n  y: 2\n"),
                commands.get(1).action().run(CommandContext.at(text, text.indexOf('y'))));
        assertInstanceOf(CommandResult.Copy.class, commands.get(2).action().run(CommandContext.at(text, 0)));
        assertEquals(new CommandResult.Copy(".a.x"), commands.get(2).action().run(CommandContext.at(text,
                text.indexOf('3'))));
    }
}
