package name.ulbricht.albedo.lang.ini;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Duration;
import java.util.List;
import java.util.Locale;

import name.ulbricht.albedo.spi.Fix;
import name.ulbricht.albedo.spi.Severity;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

final class IniValidatorTest {

    private final IniValidator ini = new IniValidator(Dialect.INI);
    private final IniValidator editorConfig = new IniValidator(Dialect.EDITORCONFIG);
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
    void aValidTextHasNoProblems() {
        assertEquals(List.of(), this.ini.validate("; settings\nglobal = 1\n\n[server]\nhost: example.org\nport = 80\n"
                + "[client]\nport = 81\n"));
        assertEquals(List.of(), this.ini.validate(""));
    }

    @Test
    void aLineThatIsNothingIsAnError() {
        final var text = "[s]\n  oops";
        final var problem = only(this.ini.validate(text));
        assertEquals(List.of(6, 4, Severity.ERROR), List.of(problem.offset(), problem.length(), problem.severity()));
        assertEquals("[s]\n  ; oops", apply(text, only(problem.fixes())));
        assertEquals("[s]\n  # oops", apply(text, only(only(this.editorConfig.validate(text)).fixes())));
    }

    @Test
    void sectionsNeedAClosingBracketAndAName() {
        final var unclosed = only(this.ini.validate("[a "));
        assertEquals(List.of(0, 2, Severity.ERROR), List.of(unclosed.offset(), unclosed.length(), unclosed.severity()));
        assertEquals("[a] ", apply("[a ", only(unclosed.fixes())));

        final var after = only(this.ini.validate("[a] x"));
        assertEquals(List.of(3, 2), List.of(after.offset(), after.length()));
        assertEquals("[a]", apply("[a] x", only(after.fixes())));

        final var empty = only(this.ini.validate("[ ]"));
        assertEquals(List.of(0, 3, Severity.ERROR), List.of(empty.offset(), empty.length(), empty.severity()));
        assertEquals("The section has no name", empty.message());
    }

    @Test
    void aSectionTwiceIsAWarningInIniFilesOnly() {
        final var problem = only(this.ini.validate("[a]\nx=1\n[ A ]\ny=2"));
        assertEquals(List.of(9, 3, Severity.WARNING), List.of(problem.offset(), problem.length(), problem.severity()));
        assertEquals("Duplicate section \"A\", already in line 1", problem.message());
        assertEquals(List.of(), this.editorConfig.validate("[*]\nindent_size=2\n[*]\nindent_size=4"));
    }

    @Test
    void aKeyTwiceInASectionIsAWarningWithFixes() {
        final var text = "[s]\nk=1\nother=2\nK = 3";
        final var problem = only(this.ini.validate(text));
        assertEquals(List.of(text.indexOf("K"), 1, Severity.WARNING),
                List.of(problem.offset(), problem.length(), problem.severity()));
        assertEquals("Duplicate key \"K\", already in line 2", problem.message());
        assertEquals("[s]\nk=1\nother=2", apply(text, problem.fixes().get(0)), "the last line takes the separator");
        assertEquals("[s]\nother=2\nK = 3", apply(text, problem.fixes().get(1)));
        assertEquals(List.of(), this.ini.validate("[a]\nk=1\n[b]\nk=2\n"), "in different sections");
        assertEquals(1, this.ini.validate("k=1\nk=2\n[a]").size(), "before the first section");
    }

    @Test
    void editorConfigFilesFollowTheSpecification() {
        assertEquals(List.of(), this.editorConfig.validate("""
                # top
                root = TRUE

                [*]
                indent_style = space
                indent_size = 4
                tab_width = unset
                end_of_line = CRLF
                charset = utf-8-bom
                trim_trailing_whitespace = false
                insert_final_newline = true
                max_line_length = off

                [*.{js,py}]
                indent_size = tab
                quote_type = single
                """));
    }

    @Test
    void onlyRootCountsBeforeTheFirstSection() {
        final var preamble = only(this.editorConfig.validate("indent_style = tab\n[*]"));
        assertEquals(List.of(0, 12, Severity.WARNING),
                List.of(preamble.offset(), preamble.length(), preamble.severity()));
        assertEquals("[*]", apply("indent_style = tab\n[*]", only(preamble.fixes())));

        final var text = "[*]\nroot = true\n";
        final var root = only(this.editorConfig.validate(text));
        assertEquals("root counts only before the first section", root.message());
        assertEquals("[*]\n", apply(text, only(root.fixes())));
        assertEquals(List.of(), this.ini.validate("x = 1\n[s]\nroot = 2"), "INI files know no root");
    }

    @Test
    void valuesOfKnownPropertiesAreChecked() {
        final var text = "[*]\nindent_style = spaces";
        final var problem = only(this.editorConfig.validate(text));
        assertEquals(List.of(text.indexOf("spaces"), 6, Severity.ERROR),
                List.of(problem.offset(), problem.length(), problem.severity()));
        assertEquals("Invalid value \"spaces\" of indent_style; allowed: tab, space", problem.message());
        assertEquals(List.of("[*]\nindent_style = tab", "[*]\nindent_style = space"),
                problem.fixes().stream().map(fix -> apply(text, fix)).toList());

        final var size = only(this.editorConfig.validate("[*]\nindent_size = 0"));
        assertEquals("Invalid value \"0\" of indent_size; allowed: a positive number, tab", size.message());
        assertEquals(List.of("Change to tab"), size.fixes().stream().map(Fix::title).toList());
        assertTrue(only(this.editorConfig.validate("[*]\ntab_width = x")).fixes().isEmpty());

        final var missing = only(this.editorConfig.validate("[*]\ninsert_final_newline ="));
        assertEquals("insert_final_newline has no value; allowed: true, false", missing.message());
        assertEquals("[*]\ninsert_final_newline = true", apply("[*]\ninsert_final_newline =",
                missing.fixes().getFirst()));
        assertEquals("[*]\nx_y=1\ninsert_final_newline= false", apply("[*]\nx_y=1\ninsert_final_newline=",
                only(this.editorConfig.validate("[*]\nx_y=1\ninsert_final_newline=")).fixes().get(1)));
        assertEquals("[*]\nindent_style = tab", apply("[*]\nindent_style =   ",
                only(this.editorConfig.validate("[*]\nindent_style =   ")).fixes().getFirst()),
                "without the white space after the separator");
    }

    @Test
    void aWidthThatAlbedoDoesNotFollowIsAWarning() {
        assertEquals(List.of(), this.editorConfig.validate("[*]\nindent_size = 32\ntab_width = 32\n"));
        final var problem = only(this.editorConfig.validate("[*]\nindent_size = 33"));
        assertEquals(List.of(18, 2, Severity.WARNING),
                List.of(problem.offset(), problem.length(), problem.severity()));
        assertEquals("Albedo follows indent_size only up to 32 columns", problem.message());
        assertEquals(1, this.editorConfig.validate("[*]\nTab_Width = 999999999").size());
        assertEquals(List.of(), this.editorConfig.validate("[*]\nmax_line_length = 120"), "no width of a level");
    }

    @Test
    void aMisspeltPropertyIsAWarning() {
        final var text = "[*]\nindnet_style = tab";
        final var problem = only(this.editorConfig.validate(text));
        assertEquals(List.of(4, 12, Severity.WARNING), List.of(problem.offset(), problem.length(), problem.severity()));
        assertEquals("Unknown property \"indnet_style\"; did you mean indent_style?", problem.message());
        assertEquals("[*]\nindent_style = tab", apply(text, only(problem.fixes())));
        assertEquals(List.of(), this.editorConfig.validate("[*]\nmy_own_setting = x\nab = 1"));
        assertEquals(List.of(), this.editorConfig.validate("[*]\nroots = true"), "root has no meaning in a section");
    }

    @Test
    void globsShouldCloseTheirBracketsAndBraces() {
        final var brace = only(this.editorConfig.validate("[*.{js,py]\n"));
        assertEquals(List.of(3, 1, Severity.WARNING), List.of(brace.offset(), brace.length(), brace.severity()));
        assertEquals("The { is not closed and matches itself", brace.message());
        assertEquals(3, only(this.editorConfig.validate("[a/[bc]")).offset());
        final var bracket = only(this.editorConfig.validate("[{a,[b}]"));
        assertEquals(4, bracket.offset(), "the [ inside the braces, not the closed {");
        assertEquals("The [ is not closed and matches itself", bracket.message());
        assertEquals(List.of(), this.editorConfig.validate("[*.[ch]]\n[{a,{b,c}}]\n[\\{x]\n"));
        assertEquals(List.of(), this.editorConfig.validate("[[]{]x]\n[[!]{]x]\n"), "a ] that comes first");
        assertEquals(2, only(this.editorConfig.validate("[x[]]")).offset());
        assertEquals(List.of(), this.ini.validate("[{x]"), "INI sections are no globs");
    }

    @Test
    void aColonInEditorConfigCanBecomeAnEqualsSign() {
        final var text = "[*]\nindent_size: 4";
        final var problem = only(this.editorConfig.validate(text));
        assertEquals(List.of("Separate with =", "Comment the line out"),
                problem.fixes().stream().map(Fix::title).toList());
        assertEquals("[*]\nindent_size = 4", apply(text, problem.fixes().getFirst()));
        assertEquals("[*]\nindent_size = 4", apply("[*]\nindent_size : 4",
                only(this.editorConfig.validate("[*]\nindent_size : 4")).fixes().getFirst()));
    }

    @Test
    void valuesGoOnInIndentedLinesOfIniFilesOnly() {
        assertEquals(List.of(), this.ini.validate("[testenv]\ncommands =\n    pytest {posargs}\n; note\n"
                + "    flake8 --max-line-length=100\ndeps = pytest\n"));
        assertEquals(1, this.editorConfig.validate("[*]\nindent_size = 2\n    more").size());
        assertEquals(List.of(), this.ini.validate("[s]\nk =\n  a\n\n \n  b"), "a blank line does not end the value");
        assertEquals(1, this.ini.validate("[s]\n\n  b").size(), "a section has no value");
    }

    @Test
    void aDuplicateKeyIsRemovedWithItsValue() {
        final var text = "[s]\nk =\n  a\n  b\nk = 2";
        final var fixes = only(this.ini.validate(text)).fixes();
        assertEquals("[s]\nk =\n  a\n  b", apply(text, fixes.get(0)));
        assertEquals("[s]\nk = 2", apply(text, fixes.get(1)));

        final var spaced = "[s]\nk =\n  a\n\n  b\n\nk = 2\n\n";
        final var spacedFixes = only(this.ini.validate(spaced)).fixes();
        assertEquals("[s]\nk =\n  a\n\n  b\n\n\n", apply(spaced, spacedFixes.get(0)), "blank lines after it stay");
        assertEquals("[s]\n\nk = 2\n\n", apply(spaced, spacedFixes.get(1)), "blank lines within it go");
    }

    @Test
    void manyDuplicatesOfAKeyWithManyCommentsBelowItAreCheckedInTime() {
        final var duplicates = 100_000;
        final var text = "[s]\nk=1\n" + "; note\n".repeat(200_000) + "k=2\n".repeat(duplicates);
        assertEquals(duplicates, assertTimeoutPreemptively(Duration.ofSeconds(15), () -> this.ini.validate(text))
                .size());
    }

    @Test
    void problemsAreOrderedByTheirOffset() {
        final var problems = this.ini.validate("[a]\nk=1\nk=2\nbad\n[a]");
        assertEquals(3, problems.size());
        assertTrue(problems.get(0).offset() < problems.get(1).offset());
        assertTrue(problems.get(1).offset() < problems.get(2).offset());
    }

    private static <T> T only(final List<T> list) {
        assertEquals(1, list.size(), String.valueOf(list));
        return list.getFirst();
    }

    // applies a correction as Albedo does
    private static String apply(final String text, final Fix fix) {
        final var result = new StringBuilder(text);
        for (final var replacement : fix.replacements().reversed()) {
            result.replace(replacement.offset(), replacement.offset() + replacement.length(), replacement.text());
        }
        return result.toString();
    }
}
