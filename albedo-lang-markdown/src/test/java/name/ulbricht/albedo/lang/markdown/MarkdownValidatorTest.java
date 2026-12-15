package name.ulbricht.albedo.lang.markdown;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;
import java.util.Optional;

import name.ulbricht.albedo.spi.Diagnostic;
import name.ulbricht.albedo.spi.Fix;
import name.ulbricht.albedo.spi.ValidationContext;

import org.junit.jupiter.api.Test;

final class MarkdownValidatorTest {

    private final MarkdownValidator validator = new MarkdownValidator();

    @Test
    void aCleanTextHasNoProblems() {
        assertEquals(List.of(), this.validator.validate("""
                # Title

                ## Part

                See [the part](#part), [a][ref] and [ref][].

                | a | b |
                |---|---|
                | 1 | 2 |

                ```
                [x][nowhere]
                ```

                [ref]: https://example.org
                """));
    }

    @Test
    void aLabelWithoutDefinitionGetsOneAtTheEnd() {
        final var text = "See [a][Missing Label].\n";
        final var problem = single(text);
        assertEquals(text.indexOf("Missing"), problem.offset());
        assertEquals("See [a][Missing Label].\n\n[Missing Label]: <>\n", apply(text, problem.fixes().get(0)));
        assertEquals(List.of(), this.validator.validate(apply(text, problem.fixes().get(0))));
        assertEquals(List.of(), this.validator.validate("[a][x]\n\n[X]: /y\n"), "labels ignore case");
    }

    @Test
    void aLabelDefinedTwiceCanLoseEitherDefinition() {
        final var text = "[a]: /one\n[A]: /two\n";
        final var problem = single(text);
        assertEquals(text.indexOf("[A]"), problem.offset());
        assertEquals("[a]: /one\n", apply(text, problem.fixes().get(0)));
        assertEquals("[A]: /two\n", apply(text, problem.fixes().get(1)));
    }

    @Test
    void anOpenFenceIsClosedAtTheEnd() {
        final var text = "Text\n  ~~~~ sh\n  echo\n";
        final var problem = single(text);
        assertEquals(text.indexOf("~~~~"), problem.offset());
        assertEquals("Text\n  ~~~~ sh\n  echo\n  ~~~~\n", apply(text, problem.fixes().get(0)));
        assertEquals("```\nx\n```\n", apply("```\nx", single("```\nx").fixes().get(0)));
    }

    @Test
    void aHeadingThatSkipsALevelMovesUp() {
        final var text = "# A\n\n### C\n";
        final var problem = single(text);
        assertEquals(text.indexOf("C"), problem.offset());
        assertEquals("# A\n\n## C\n", apply(text, problem.fixes().get(0)));
        assertEquals(List.of(), this.validator.validate("### Only\n## Then\n### Back\n"), "the first may be deep");
    }

    @Test
    void rowsOfTablesGetTheCellsOfTheHeader() {
        final var few = "| a | b | c |\n|---|---|---|\n| 1 |\n";
        assertEquals("| a | b | c |\n|---|---|---|\n| 1 | | |\n", apply(few, single(few).fixes().get(0)));
        final var open = "a | b\n--|--\n1\n";
        assertEquals("a | b\n--|--\n1 | |\n", apply(open, single(open).fixes().get(0)));
        final var many = "| a |\n|---|\n| 1 | 2 | 3 |\n";
        assertEquals("| a |\n|---|\n| 1 |\n", apply(many, single(many).fixes().get(0)));
    }

    @Test
    void anAnchorThatNoHeadingHasLinksToTheClosest() {
        final var text = "# Getting Started\n\n[go](#getting-startd)\n";
        final var problem = single(text);
        assertEquals("# Getting Started\n\n[go](#getting-started)\n", apply(text, problem.fixes().get(0)));
        assertEquals(List.of(), this.validator.validate("<a id=\"here\"></a>\n\n[x](#here)\n"));
        assertEquals(List.of(), this.validator.validate("# A\n# A\n\n[x](#a-1)\n"), "the second gets a number");
        assertEquals(List.of(), this.validator.validate("# Über uns\n\n[x](#%C3%BCber-uns)\n"), "escapes are decoded");
    }

    @Test
    void aLinkToAFileOfTheFolderNeedsTheFile() {
        final var context = new ValidationContext() {

            @Override
            public Optional<String> fileName() {
                return Optional.of("README.md");
            }

            @Override
            public List<String> siblings() {
                return List.of("LICENSE", "my notes.md");
            }

            @Override
            public Optional<String> read(final String name) {
                return Optional.empty();
            }
        };
        final var text = "[l](LICENSE) [n](my%20notes.md#x) [s](README.md) [w](https://a.org) [d](docs/a.md)"
                + " [m](missing.md)\n";
        final var problems = this.validator.validate(text, context);
        assertEquals(1, problems.size(), problems.toString());
        assertEquals(text.indexOf("missing.md"), problems.get(0).offset());
        assertEquals(List.of(), this.validator.validate(text), "a text without a file checks no files");
        assertEquals(List.of(), this.validator.validate(
                "Mail <foo@example.org>, see www.example.com or <https://example.org>.\n", context),
                "addresses in the text are no files");
        assertEquals(List.of(), this.validator.validate("[up](..) [here](.) [top](../)\n", context),
                "folders that are always there");
        assertEquals(1, this.validator.validate("[x](www.example.com)\n", context).size(),
                "without a scheme a link leads to a file");
    }

    private Diagnostic single(final String text) {
        final var problems = this.validator.validate(text);
        assertEquals(1, problems.size(), problems.toString());
        return problems.get(0);
    }

    /// Applies a fix to a text.
    static String apply(final String text, final Fix fix) {
        final var result = new StringBuilder(text);
        for (final var replacement : fix.replacements().reversed()) {
            result.replace(replacement.offset(), replacement.offset() + replacement.length(), replacement.text());
        }
        return result.toString();
    }
}
