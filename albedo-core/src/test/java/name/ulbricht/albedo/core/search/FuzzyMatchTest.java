package name.ulbricht.albedo.core.search;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.Test;

final class FuzzyMatchTest {

    @Test
    void everyCharacterMustBeFoundInItsOrder() {
        assertTrue(FuzzyMatch.match("msgde", "src/messages_de.properties").isPresent());
        assertEquals(Optional.empty(), FuzzyMatch.match("edm", "src/messages_de.properties"));
        assertEquals(Optional.empty(), FuzzyMatch.match("xyz", "src/messages_de.properties"));
    }

    @Test
    void anEmptyQueryFitsEveryPath() {
        assertEquals(Optional.of(new FuzzyMatch.Match(0, List.of())), FuzzyMatch.match(" ", "a/b.txt"));
    }

    @Test
    void thePositionsAreThoseOfTheBestFit() {
        assertEquals(List.of(5, 6, 7), positions("abc", "xabxxabc"),
                "characters together rate higher than spread out");
        assertEquals(List.of(4, 10), positions("et", "src/EditorTabs.java"), "word starts rate higher");
        assertEquals(List.of(0, 4), positions("Mv", "MainView.java"));
    }

    @Test
    void theCaseOfLettersDoesNotCount() {
        assertEquals(List.of(4, 5, 6, 7), positions("EDIT", "src/editor.txt"));
    }

    @Test
    void aFitInTheNameRatesHigherThanOneInThePath() {
        final var inName = score("tabs", "albedo-app/x/EditorTabs.java");
        final var inPath = score("tabs", "albedo-app/tabs/Editor.java");
        assertTrue(inName > inPath);
        assertTrue(inName >= FuzzyMatch.NAME);
        assertEquals(List.of(4, 6, 9), positions("tbe", "app/tabs/Editor.java"),
                "only in the whole path if the name does not have every character");
    }

    @Test
    void aQueryWithASlashIsLookedForInThePath() {
        assertEquals(List.of(4, 5, 6, 7, 8, 9, 10), positions("tabs/ed", "app/tabs/Editor.java"));
        assertTrue(score("tabs\\ed", "tabs/Editor.java") < FuzzyMatch.NAME, "a backslash is a slash");
    }

    @Test
    void wordStartsAndTheStartOfTheNameRateHigher() {
        assertTrue(score("mv", "a/MainView.java") > score("mv", "a/someview.java"));
        assertTrue(score("ma", "a/main.txt") > score("ma", "a/xmain.txt"));
        assertTrue(score("ab", "a/ab.txt") > score("ab", "a/a_xxxx_b.txt"), "a gap costs");
    }

    @Test
    void anUpperCaseLetterFoundAsItIsRatesALittleHigher() {
        assertTrue(score("M", "a/Main.txt") > score("M", "a/main.txt"));
        assertEquals(score("m", "a/Main.txt"), score("m", "a/main.txt"));
    }

    @Test
    void aVeryLongPathIsTakenWithTheFirstFit() {
        final var path = "a".repeat(2000) + "/b.txt";
        assertEquals(List.of(0, 2001), positions("ab", path));
    }

    private static List<Integer> positions(final String query, final String path) {
        return FuzzyMatch.match(query, path).orElseThrow().positions();
    }

    private static int score(final String query, final String path) {
        return FuzzyMatch.match(query, path).orElseThrow().score();
    }
}
