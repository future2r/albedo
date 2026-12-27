package name.ulbricht.albedo.lang.markdown;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;

import java.time.Duration;
import java.util.List;
import java.util.Optional;
import java.util.Random;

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
        final var context = new Readme();
        final var text = "[l](LICENSE) [n](my%20notes.md#x) [s](README.md) [w](https://a.org) [d](docs/a.md)"
                + " [m](missing.md)\n";
        final var problems = this.validator.validate(text, context);
        assertEquals(1, problems.size(), problems.toString());
        assertEquals(text.indexOf("missing.md"), problems.get(0).offset());
        assertEquals(List.of(), this.validator.validate(text), "a text without a file checks no files");
        assertEquals(List.of(), this.validator.validate(
                "Mail <foo@example.org>, see www.example.com or <https://example.org>.\n", context),
                "addresses in the text are no files");
        assertEquals(1, this.validator.validate("[x](www.example.com)\n", context).size(),
                "without a scheme a link leads to a file");
    }

    @Test
    void aLinkToAFolderNeedsTheFolder() {
        final var context = new Readme();
        assertEquals(List.of(), this.validator.validate("[up](..) [here](.) [top](../)\n", context),
                "folders that are always there");
        assertEquals(List.of(), this.validator.validate("[docs](docs) [docs](./docs#a) [docs](docs/)\n", context));
        assertEquals(1, this.validator.validate("[x](other)\n", context).size(), "there is no such folder");
    }

    /// The file `README.md` in a folder with two other files and a folder.
    private static final class Readme implements ValidationContext {

        @Override
        public Optional<String> fileName() {
            return Optional.of("README.md");
        }

        @Override
        public List<String> siblings() {
            return List.of("LICENSE", "my notes.md");
        }

        @Override
        public List<String> folders() {
            return List.of("docs");
        }

        @Override
        public Optional<String> read(final String name) {
            return Optional.empty();
        }
    }

    @Test
    void theTopOfThePageIsAlwaysThere() {
        assertEquals(List.of(), this.validator.validate("# A\n\n[back to top](#top) [up](#TOP)\n"));
    }

    @Test
    void theFirstOfTheClosestAnchorsIsSuggested() {
        final var text = "# xb\n# xa\n# xd\n# xc\n# xf\n# xe\n\n[x](#xx)\n";
        assertEquals(text.replace("#xx", "#xb"), apply(text, single(text).fixes().get(0)));
    }

    @Test
    void definitionsInQuotesCount() {
        assertEquals(List.of(), this.validator.validate("> [ref]: https://x\n\n[a][ref]\n"));
        assertEquals(List.of(), this.validator.validate("> text\n>\n> > [ref]: https://x\n\n[a][ref]\n"));
        assertEquals(1, this.validator.validate("> text\n> [ref]: https://x\n\n[a][ref]\n").size(),
                "text of a paragraph is no definition");
        assertEquals(1, this.validator.validate("> ```\n> [ref]: https://x\n> ```\n\n[a][ref]\n").size(),
                "code is no definition");
    }

    @Test
    void anImageInALinkNeedsItsFile() {
        final var context = new ValidationContext() {

            @Override
            public Optional<String> fileName() {
                return Optional.of("README.md");
            }

            @Override
            public List<String> siblings() {
                return List.of("ok.md");
            }

            @Override
            public Optional<String> read(final String name) {
                return Optional.empty();
            }
        };
        for (final var text : List.of("[![x](missing.png)](ok.md)\n", "[a ![x](missing.png) b][ok]\n\n[ok]: ok.md\n")) {
            assertEquals(List.of(text.indexOf("missing.png")), this.validator.validate(text, context).stream()
                    .map(Diagnostic::offset).toList(), text);
        }
        assertEquals(List.of(), this.validator.validate("[[x](missing.md)](ok.md)\n", context),
                "a link holds no links");
        assertEquals(List.of(), this.validator.validate("[![x](ok.md](ok.md) missing.png)\n", context),
                "an image ends within the text of its link");
    }

    @Test
    void anOpenFenceOnTheLineOfAnItem() {
        final var text = "1. ~~~ sh\n   echo\n";
        final var problem = single(text);
        assertEquals(text.indexOf("~~~"), problem.offset());
        assertEquals("1. ~~~ sh\n   echo\n   ~~~\n", apply(text, problem.fixes().get(0)));
        assertEquals(List.of(), this.validator.validate("- ```\n  [x][nowhere]\n  ```\n"));
        assertEquals(1, this.validator.validate("- ```\n  a\n  ```\n\n[x][nowhere]\n").size());
    }

    @Test
    void manyBrokenAnchorsTakeNoTime() {
        final var random = new Random(27);
        final var text = new StringBuilder();
        for (var index = 0; index < 1500; index++) {
            text.append("# ").append(letters(random)).append("\n\n[x](#").append(letters(random)).append(")\n\n");
        }
        assertTimeoutPreemptively(Duration.ofSeconds(10),
                () -> assertEquals(1500, this.validator.validate(text.toString()).size()));
    }

    private static String letters(final Random random) {
        return random.ints(60 + random.nextInt(20), 'a', 'z' + 1)
                .collect(StringBuilder::new, StringBuilder::appendCodePoint, StringBuilder::append).toString();
    }

    @Test
    void textThatGoesOnWithAnItemIsCheckedAndHtmlIsNot() {
        assertEquals(1, this.validator.validate("- [ ] a task\n      see **b** [x](#nope)\n").size());
        assertEquals(List.of(), this.validator.validate(
                "- item\n\n  <details>\n  x\n  </details>\n# Head\n\n[a](#head)"));
        assertEquals(List.of(), this.validator.validate("- <div>[x](#nope)\n"));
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
