package name.ulbricht.albedo.core.language;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import name.ulbricht.albedo.core.testing.TestLanguage;
import name.ulbricht.albedo.spi.Language;
import name.ulbricht.albedo.spi.Match;

import org.junit.jupiter.api.Test;

final class LanguageResolverTest {

    private final TestLanguage alpha = new TestLanguage("alpha", "Alpha", Set.of("a", "shared"));
    private final TestLanguage beta = new TestLanguage("beta", "Beta", Set.of("b", "shared"));
    private final LanguageResolver resolver = new LanguageResolver(new LanguageRegistry(List.of(this.beta,
            this.alpha)));

    @Test
    void theExtensionDecidesWithoutCase() {
        assertEquals(Optional.of(this.alpha), this.resolver.byFileName(Path.of("dir", "notes.A")));
        assertEquals(Optional.of(this.beta), this.resolver.byFileName(Path.of("archive.tar.b")));
        assertTrue(this.resolver.byFileName(Path.of("notes")).isEmpty());
        assertTrue(this.resolver.byFileName(Path.of("notes.")).isEmpty());
        assertTrue(this.resolver.byFileName(Path.of("notes.c")).isEmpty());
    }

    @Test
    void anExactNameWinsOverTheExtension() {
        final var exact = new Exact("exact", Set.of("Build.a"));
        final var resolver = new LanguageResolver(new LanguageRegistry(List.of(this.alpha, exact)));
        assertEquals(Optional.of(exact), resolver.byFileName(Path.of("build.A")));
        assertEquals(Optional.of(this.alpha), resolver.byFileName(Path.of("other.a")));
    }

    @Test
    void twoLanguagesForOneExtensionGiveTheFirstById() {
        assertEquals(Optional.of(this.alpha), this.resolver.byFileName(Path.of("x.shared")));
    }

    @Test
    void theContentDecidesWhenItIsLikelyAndNoOtherLanguageIsAsSure() {
        assertEquals(Optional.of(this.beta), this.resolver.byContent("!beta\nB"));
        assertTrue(this.resolver.byContent("just text").isEmpty());
        final var rival = new Rival("rival", Match.LIKELY);
        final var tied = new LanguageResolver(new LanguageRegistry(List.of(this.beta, rival)));
        assertTrue(tied.byContent("!beta").isEmpty(), "a tie is no answer");
        final var possible = new LanguageResolver(new LanguageRegistry(List.of(new Rival("maybe", Match.POSSIBLE))));
        assertTrue(possible.byContent("anything").isEmpty(), "possible is not enough");
        final var certain = new Rival("certain", Match.CERTAIN);
        final var surer = new LanguageResolver(new LanguageRegistry(List.of(this.beta, rival, certain)));
        assertEquals(Optional.of(certain), surer.byContent("!beta"), "the best rating wins over a tie below it");
    }

    @Test
    void aLanguageWhoseDetectionFailsRatesNothing() {
        final var resolver = new LanguageResolver(new LanguageRegistry(List.of(new Failing(), this.beta)));
        assertEquals(Optional.of(this.beta), resolver.byContent("!beta"));
    }

    @Test
    void aLanguageWhoseFileNamesFailKnowsNone() {
        final var resolver = new LanguageResolver(new LanguageRegistry(List.of(new Failing(), this.beta)));
        assertEquals(Optional.of(this.beta), resolver.byFileName(Path.of("x.b")));
    }

    @Test
    void onlyTheStartOfTheTextIsRated() {
        final var text = "x".repeat(LanguageResolver.HEAD) + "\n!beta";
        assertTrue(this.resolver.byContent(text).isEmpty());
    }

    @Test
    void openingUsesTheNameThenTheContentThenPlainText() {
        assertEquals(new LanguageChoice.ByFileName(this.alpha),
                this.resolver.resolve(Optional.of(Path.of("x.a")), "!beta"));
        assertEquals(new LanguageChoice.ByContent(this.beta),
                this.resolver.resolve(Optional.of(Path.of("x.txt")), "!beta"));
        assertEquals(new LanguageChoice.ByContent(this.beta), this.resolver.resolve(Optional.empty(), "!beta"));
        assertEquals(new LanguageChoice.Fallback(), this.resolver.resolve(Optional.empty(), "text"));
    }

    @Test
    void onlyAGuessOrPlainTextFollowsTheContent() {
        final var user = new LanguageChoice.ByUser(Optional.of(this.alpha));
        assertEquals(user, this.resolver.changed(user, "!beta"));
        final var byName = new LanguageChoice.ByFileName(this.alpha);
        assertEquals(byName, this.resolver.changed(byName, "!beta"));
        assertEquals(new LanguageChoice.ByContent(this.beta),
                this.resolver.changed(new LanguageChoice.Fallback(), "!beta"));
        assertEquals(new LanguageChoice.Fallback(),
                this.resolver.changed(new LanguageChoice.ByContent(this.beta), "text"));
    }

    @Test
    void aNewNameStartsOver() {
        final var user = new LanguageChoice.ByUser(Optional.of(this.beta));
        assertEquals(new LanguageChoice.ByFileName(this.alpha), this.resolver.renamed(user, Path.of("x.a"), ""),
                "a known name wins over the user's choice");
        assertEquals(user, this.resolver.renamed(user, Path.of("x.cfg"), "!alpha"),
                "an unknown name keeps the user's choice");
        assertEquals(new LanguageChoice.ByContent(this.alpha),
                this.resolver.renamed(new LanguageChoice.ByFileName(this.beta), Path.of("x.cfg"), "!alpha"));
        assertEquals(new LanguageChoice.Fallback(),
                this.resolver.renamed(new LanguageChoice.ByFileName(this.beta), Path.of("x.cfg"), "text"));
    }

    @Test
    void whichChoicesFollowTheContent() {
        assertTrue(new LanguageChoice.Fallback().followsContent());
        assertTrue(new LanguageChoice.ByContent(this.alpha).followsContent());
        assertFalse(new LanguageChoice.ByUser(Optional.empty()).followsContent());
        assertFalse(new LanguageChoice.ByFileName(this.alpha).followsContent());
    }

    /// A language that knows exact file names.
    private record Exact(String id, Set<String> fileNames) implements Language {

        @Override
        public String displayName() {
            return this.id;
        }

        @Override
        public Set<String> extensions() {
            return Set.of();
        }
    }

    /// A language whose detection fails.
    private record Failing() implements Language {

        @Override
        public String id() {
            return "failing";
        }

        @Override
        public String displayName() {
            return "Failing";
        }

        @Override
        public Set<String> extensions() {
            return Set.of();
        }

        @Override
        public Set<String> fileNames() {
            throw new IllegalStateException("broken file names (expected by the test)");
        }

        @Override
        public Match detect(final CharSequence head) {
            throw new IllegalStateException("broken detection (expected by the test)");
        }
    }

    /// A language that rates every text the same.
    private record Rival(String id, Match match) implements Language {

        @Override
        public String displayName() {
            return this.id;
        }

        @Override
        public Set<String> extensions() {
            return Set.of();
        }

        @Override
        public Match detect(final CharSequence head) {
            return this.match;
        }
    }
}
