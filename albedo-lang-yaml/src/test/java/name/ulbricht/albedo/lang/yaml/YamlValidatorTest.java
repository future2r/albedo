package name.ulbricht.albedo.lang.yaml;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Locale;

import name.ulbricht.albedo.spi.Diagnostic;
import name.ulbricht.albedo.spi.Fix;
import name.ulbricht.albedo.spi.Severity;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

final class YamlValidatorTest {

    /// A workflow as continuous integration services read it.
    static final String WORKFLOW = """
            # Build on every push
            name: Build
            on:
              push:
                branches: [ main, 'release/**' ]
              pull_request: {}
            env:
              JAVA: "27"
            jobs:
              build:
                runs-on: ${{ matrix.os }}
                strategy:
                  matrix:
                    os: [ubuntu-latest, windows-latest]
                steps:
                  - uses: actions/checkout@v4
                  - name: Build
                    run: |
                      ./mvnw verify
                      echo "done: ${JAVA}"

                  - name: Upload
                    if: success()
                    with:
                      path: >-
                        target/*.jar
                        target/*.zip
            """;

    /// Services of a container composition, with anchors, aliases and merge keys.
    static final String COMPOSE = """
            x-defaults: &defaults
              restart: unless-stopped
              environment:
                - TZ=Europe/Berlin
            services:
              web:
                <<: *defaults
                image: "nginx:1.27"
                ports:
                - "80:80"
                - 443:443
              db:
                <<: *defaults
                image: postgres   # the database
                command: ["postgres", "-c", "max_connections=200"]
            """;

    /// Two documents, with a directive, tags, explicit keys and a plain scalar on several lines.
    static final String STREAM = """
            %YAML 1.2
            ---
            !!map
            ? complex key
            : value
            text: a plain value
              on two lines
            empty:
            nulls: [~, null, ]
            single: 'it''s'
            escaped: "tab\\there \\u20AC"
            ...
            --- # second
            - a
            - - nested
              - more
            - key: value
              other: 2
            -
            - {a: 1, b: [x, y]}
            """;

    private final YamlValidator validator = new YamlValidator();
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
    void validTextsHaveNoProblems() {
        assertEquals(List.of(), this.validator.validate(WORKFLOW));
        assertEquals(List.of(), this.validator.validate(COMPOSE));
        assertEquals(List.of(), this.validator.validate(STREAM));
        assertEquals(List.of(), this.validator.validate(""));
        assertEquals(List.of(), this.validator.validate("# only a comment\n"));
        assertEquals(List.of(), this.validator.validate("just a scalar"));
        assertEquals(List.of(), this.validator.validate("--- |\n  literal\n   text\n...\n"));
        assertEquals(List.of(), this.validator.validate("url: http://example.org:8080/a#b\ntime: 12:30"));
        assertEquals(List.of(), this.validator.validate("{\"json\": [1, 2, {\"x\":true}]}"));
    }

    @Test
    void tabsInTheIndentationAreErrors() {
        final var text = "a:\n\tb: 1";
        final var problem = first(this.validator.validate(text));
        assertEquals(List.of(3, 1, Severity.ERROR), List.of(problem.offset(), problem.length(), problem.severity()));
        assertEquals("a:\n  b: 1", apply(text, problem.fixes().getFirst()));
        assertEquals(List.of(), this.validator.validate(apply(text, problem.fixes().getFirst())));
    }

    @Test
    void indentationThatMatchesNoLevel() {
        final var text = "a:\n    b: 1\n  c: 2\nd: 3";
        final var problem = only(this.validator.validate(text));
        assertEquals(List.of(text.indexOf('c'), 1), List.of(problem.offset(), problem.length()));
        assertEquals("a:\n    b: 1\nc: 2\nd: 3", apply(text, only(problem.fixes())));
        assertEquals("Indent like line 1", only(problem.fixes()).title());
    }

    @Test
    void aLineWithoutColonInAMapping() {
        final var text = "a: 1\nb\nc: 3";
        final var problem = only(this.validator.validate(text));
        assertEquals(List.of(5, 1), List.of(problem.offset(), problem.length()));
        assertEquals("a: 1\nb:\nc: 3", apply(text, only(problem.fixes())));

        final var glued = "a: 1\nb:2";
        assertEquals("a: 1\nb: 2", apply(glued, only(only(this.validator.validate(glued)).fixes())));
    }

    @Test
    void aMappingOnTheLineOfAKey() {
        final var text = "a: b: c # note";
        final var problem = only(this.validator.validate(text));
        assertEquals(List.of(4, 1), List.of(problem.offset(), problem.length()));
        assertEquals("a: 'b: c' # note", apply(text, only(problem.fixes())));

        final var sequence = "a: - b";
        final var item = only(this.validator.validate(sequence));
        assertEquals(List.of(3, 1), List.of(item.offset(), item.length()));
        assertEquals("a: '- b'", apply(sequence, only(item.fixes())));
    }

    @Test
    void duplicateKeysAreErrors() {
        final var text = "a: 1\nb:\n  x: 1\na: 2\n";
        final var problem = only(this.validator.validate(text));
        assertEquals(List.of(text.lastIndexOf('a'), 1, Severity.ERROR),
                List.of(problem.offset(), problem.length(), problem.severity()));
        assertEquals("Duplicate key \"a\", already in line 1", problem.message());
        assertEquals("Duplicate key \"a\", already in line 1",
                this.validator.validate("a: 1\n\"a\": 2\n").getFirst().message(), "not quoted twice");
        assertEquals("a: 1\nb:\n  x: 1\n", apply(text, problem.fixes().get(0)));
        assertEquals("b:\n  x: 1\na: 2\n", apply(text, problem.fixes().get(1)));
    }

    @Test
    void aDuplicateKeyInBracesIsRemovedWithItsCommaButWithoutItsComment() {
        final var flow = "{a: 1, b: 2, a: 3}";
        final var flowProblem = only(this.validator.validate(flow));
        assertEquals("{a: 1, b: 2}", apply(flow, flowProblem.fixes().get(0)));
        assertEquals("{b: 2, a: 3}", apply(flow, flowProblem.fixes().get(1)));

        final var remarks = "{a: 1, # note\n a: 2}";
        final var remarked = only(this.validator.validate(remarks));
        assertEquals("{a: 1 # note\n }", apply(remarks, remarked.fixes().get(0)), "the comment stays");
        assertEquals("{ # note\n a: 2}", apply(remarks, remarked.fixes().get(1)), "and is still a comment");
        final var before = "{a: 1 # one\n , a: 2}";
        assertEquals("{ # one\n a: 2}", apply(before, only(this.validator.validate(before)).fixes().get(1)));
    }

    @Test
    void keysAreComparedByTheirValue() {
        assertEquals(List.of(), this.validator.validate("1: a\n'1': b\n"), "a number and a string");
        assertEquals(1, this.validator.validate("'x': a\n\"x\": b\n").size());
        for (final var same : List.of("true: a\nTrue: b", "~: a\nnull: b", "0x10: a\n16: b",
                "0o17: a\n15: b", "1e3: a\n1000.0: b", "-.inf: a\n-.Inf: b")) {
            assertEquals(1, this.validator.validate(same).size(), same);
        }
        for (final var different : List.of("1: a\n1.0: b", "true: a\n'true': b", "0x10: a\n10: b")) {
            assertEquals(List.of(), this.validator.validate(different), different);
        }
    }

    @Test
    void stringsNeedTheirClosingQuote() {
        final var text = "a: \"open\nb: 1";
        final var problem = only(this.validator.validate(text));
        assertEquals(List.of(3, 1), List.of(problem.offset(), problem.length()));
        assertEquals("a: \"open\"\nb: 1", apply(text, only(problem.fixes())));
    }

    @Test
    void unknownEscapes() {
        final var text = "a: \"C:\\dir\"";
        final var problem = only(this.validator.validate(text));
        assertEquals(List.of(6, 2), List.of(problem.offset(), problem.length()));
        assertEquals("a: \"C:\\\\dir\"", apply(text, only(problem.fixes())));
        assertEquals(1, this.validator.validate("a: \"\\x4\"").size());
        assertEquals(List.of(), this.validator.validate("a: 'C:\\dir'"));
    }

    @Test
    void reservedCharactersCannotStartAPlainValue() {
        final var text = "a: @home";
        final var problem = only(this.validator.validate(text));
        assertEquals(List.of(3, 1), List.of(problem.offset(), problem.length()));
        assertEquals("a: '@home'", apply(text, only(problem.fixes())));
    }

    @Test
    void flowCollections() {
        final var unclosed = "a: [1, 2\nb: 3";
        final var open = first(this.validator.validate(unclosed));
        assertEquals(List.of(3, 1), List.of(open.offset(), open.length()));

        final var mismatch = "a: [1, 2}";
        assertEquals("a: [1, 2]", apply(mismatch, only(only(this.validator.validate(mismatch)).fixes())));

        assertEquals(List.of(), this.validator.validate("a: [1 2]"), "one plain value with a space");
        final var comma = "a: [\"1\" 2]";
        assertEquals("a: [\"1\", 2]", apply(comma, only(only(this.validator.validate(comma)).fixes())));
        final var empty = "a: [1,, 2]";
        assertEquals("a: [1, 2]", apply(empty, only(only(this.validator.validate(empty)).fixes())));

        final var stray = "a: 1\n]";
        final var close = only(this.validator.validate(stray));
        assertEquals("a: 1\n", apply(stray, only(close.fixes())));
    }

    @Test
    void anchorsAndAliases() {
        final var unknown = only(this.validator.validate("a: *nowhere"));
        assertEquals(List.of(3, 8, Severity.ERROR), List.of(unknown.offset(), unknown.length(), unknown.severity()));
        final var twice = only(this.validator.validate("a: &x 1\nb: &x 2\nc: *x"));
        assertEquals(Severity.WARNING, twice.severity());
        assertEquals("Anchor x is already defined in line 1", twice.message());
        assertEquals(1, this.validator.validate("a: &x 1\n---\nb: *x").size(), "anchors end with their document");
    }

    @Test
    void aTagInAngleBracketsMayHoldAnyCharacter() {
        for (final var text : List.of("t: !<tag:yaml.org,2002:map>\n  a: 1\n", "[!<tag:yaml.org,2002:str> 12, b]",
                "!<tag:yaml.org,2002:str> k: &x !<!a[1]> v\n")) {
            assertEquals(List.of(), this.validator.validate(text), text);
        }
        assertEquals(List.of(new Diagnostic(14, 1, Severity.ERROR, "Duplicate key \"a\", already in line 2")),
                this.validator.validate("t: !<tag\na: 1\na: 2>\n").stream()
                        .map(problem -> new Diagnostic(problem.offset(), problem.length(), problem.severity(),
                                problem.message())).toList(), "an open bracket ends with its line");
    }

    @Test
    void anAliasHasNeitherAnAnchorNorATag() {
        for (final var use : List.of("b: &y *x", "b: !t *x", "b: &y\n  *x", "b: [&y *x]", "b: {k: !t *x}", "&y *x : 1",
                "b:\n  - &y *x")) {
            final var text = "a: &x 1\n" + use;
            final var problem = only(this.validator.validate(text));
            assertEquals(List.of(text.indexOf("*x"), 2, Severity.ERROR),
                    List.of(problem.offset(), problem.length(), problem.severity()), use);
        }
        assertEquals(List.of(), this.validator.validate("a: &x 1\nb: &y\n  *x : 1\n"), "the anchor of the mapping");
    }

    @Test
    void explicitKeysWithTheirValuesOnLinesOfTheirOwn() {
        assertEquals(List.of(), this.validator.validate("? a\n: 1\n? b\n: 2\n"));
        assertEquals(List.of(), this.validator.validate(
                "x:\n  ? a\n  : one\n    two\n  ? b\n  : |\n   text\n  c: 1\n"));
    }

    @Test
    void aBlockScalarBelowAKeyWithAnAnchorOrATag() {
        for (final var text : List.of("&k a: |\n  text\n", "!!str a: |\n  text\n", "&k !!str a: >-\n text\nb: 1\n",
                "- &k a: |\n   text\n  b: 1\n", "&k a: plain\n  text\n")) {
            assertEquals(List.of(), this.validator.validate(text), text);
        }
    }

    @Test
    void theContentOfABlockScalarIsIndentedDeeperThanItsKeyNotItsHeader() {
        for (final var text : List.of("b: &x\n    |\n  text\n", "b:\n    >-\n  text\nc: 1\n",
                "-\n   !t\n\n   # c\n   |\n text\n",
                "? a\n:\n    |2\n  text\n", "--- &x\n   |\n text\n", "a:\n    one\n  \"two\" three\n")) {
            assertEquals(List.of(), this.validator.validate(text), text);
        }
        assertEquals(1, this.validator.validate("a:\n  b: &x\n      |\n  text\n").size(), "not deeper than the key");
    }

    @Test
    void blockScalars() {
        assertEquals(List.of(), this.validator.validate("a: |+\n  x\n\n  y\nb: >2\n   z\n"));
        final var junk = "a: | text\n  x";
        final var problem = only(this.validator.validate(junk));
        assertEquals(List.of(5, 4), List.of(problem.offset(), problem.length()));
        assertEquals("a: | \n  x", apply(junk, only(problem.fixes())));
    }

    @Test
    void directives() {
        final var missing = "%YAML 1.2\na: 1";
        assertEquals("%YAML 1.2\n---\na: 1", apply(missing, only(only(this.validator.validate(missing)).fixes())));
        assertEquals(Severity.WARNING, only(this.validator.validate("%YAML 1.3\n---\na")).severity());
        assertEquals(Severity.ERROR, only(this.validator.validate("%YAML 2.0\n---\na")).severity());
        assertEquals(Severity.WARNING, only(this.validator.validate("%FOO bar\n---\na")).severity());
    }

    @Test
    void textAfterTheRootIsAnError() {
        assertEquals(1, this.validator.validate("- a\nb: c").size());
        assertEquals(1, this.validator.validate("a: 1\n... x").size());
    }

    @Test
    void everyFixRepairsWhatItSays() {
        for (final var text : List.of("a:\n\tb: 1", "a: 1\nb", "a: b: c", "a: \"open", "a: [1, 2}", "a: @x",
                "%YAML 1.2\na: 1", "a: | x\n  y")) {
            for (final var problem : this.validator.validate(text)) {
                for (final var fix : problem.fixes()) {
                    final var fixed = apply(text, fix);
                    assertTrue(this.validator.validate(fixed).stream().noneMatch(p -> p.offset() == problem.offset()
                            && p.message().equals(problem.message())), () -> text + " -> " + fixed);
                }
            }
        }
    }

    @Test
    void aNumberWithAHugeExponentIsAKeyLikeAnyOther() {
        assertEquals(List.of(), this.validator.validate("1e9999999999: a\n1e-9999999999: b\n"));
        assertEquals(List.of(), this.validator.validate("1e999999999: a\n1e999999998: b\n"));
        assertEquals(1, this.validator.validate("1e999999999: a\n10e999999998: b\n").size(), "the same number");
        assertEquals(1, this.validator.validate("1e9999999999: a\n1E9999999999: b\n").size());
        assertEquals(1, this.validator.validate("1e3: a\n1000.0: b\n").size());
    }

    @Test
    void aFurtherLineOfAPlainValueMayStartWithAnyCharacter() {
        for (final var more : List.of("\"foo\" to", "'b' c", "`foo` bar", "@b", "%b", "*b* c", "& b", "! b", "!b",
                "| b", "> b", "[b] c", "] b", "{{ b }}", ", b", "? b", "\"b", ":b", "-b", "\"b\" # note")) {
            assertEquals(List.of(), this.validator.validate("a: run\n  " + more + "\nc: 1\n"), more);
            assertEquals(List.of(), this.validator.validate("- run\n\n  " + more + "\n- 1\n"), more);
        }
        assertEquals(List.of(), this.validator.validate("one\n\"two\" three\n"), "also without a key");
    }

    @Test
    void aFurtherLineOfAPlainValueThatLooksLikeAnEntryIsOne() {
        for (final var entry : List.of("- b", "b: c", "\"b\": c", "'b: c': d", "*b : c")) {
            assertEquals(Severity.ERROR, first(this.validator.validate("a: run\n  " + entry)).severity(), entry);
        }
    }

    @Test
    void theClosingQuoteIsNotEscapedByABackslashBeforeIt() {
        for (final var text : List.of("a: \"C:\\temp\\", "a: \"C:\\temp\\ ", "a: \"\\\\\\")) {
            final var problem = only(this.validator.validate(text));
            final var fixed = apply(text, only(problem.fixes()));
            assertEquals(List.of(), this.validator.validate(fixed), fixed);
        }
        assertEquals("a: \"x\\\\\"", apply("a: \"x\\\\", only(only(this.validator.validate("a: \"x\\\\"))
                .fixes())), "an escaped backslash escapes nothing");
    }

    @Test
    void aVersionWithAnyNumberOfDigits() {
        assertEquals(Severity.WARNING, only(this.validator.validate("%YAML 1.99999999999\n---\na")).severity());
        assertEquals(List.of(), this.validator.validate("%YAML 1.1\n---\na"));
        assertEquals(Severity.WARNING, only(this.validator.validate("%YAML 1.10\n---\na")).severity());
    }

    @Test
    void nestingHasALimit() {
        assertEquals(List.of(), this.validator.validate("[".repeat(Parser.MAX_DEPTH - 1)
                + "]".repeat(Parser.MAX_DEPTH - 1)));
        for (final var open : List.of("[", "{a: ", "- ", "? ", "[a: {b: ")) {
            final var problem = only(this.validator.validate(open.repeat(10_000)));
            assertEquals(List.of(Severity.ERROR, "Nested too deeply"),
                    List.of(problem.severity(), problem.message()), open);
        }
        assertEquals(Parser.MAX_DEPTH * 2, only(this.validator.validate("- ".repeat(10_000))).offset());
    }

    static <T> T only(final List<T> list) {
        assertEquals(1, list.size(), list::toString);
        return list.getFirst();
    }

    private static Diagnostic first(final List<Diagnostic> diagnostics) {
        assertTrue(!diagnostics.isEmpty(), "no problem");
        return diagnostics.getFirst();
    }

    static String apply(final String text, final Fix fix) {
        final var result = new StringBuilder(text);
        for (final var replacement : fix.replacements().reversed()) {
            result.replace(replacement.offset(), replacement.offset() + replacement.length(), replacement.text());
        }
        return result.toString();
    }
}
