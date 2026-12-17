package name.ulbricht.albedo.lang.markdown;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;
import java.util.Optional;

import name.ulbricht.albedo.spi.Continuer.Continuation;

import org.junit.jupiter.api.Test;

final class ListContinuerTest {

    private final ListContinuer continuer = new ListContinuer();

    @Test
    void itemsGoOnWithTheirBulletOrTheNextNumber() {
        assertEquals(next("- "), this.continuer.continueAfter("- a", ""));
        assertEquals(next("  * "), this.continuer.continueAfter("  * a", ""));
        assertEquals(next("10. "), this.continuer.continueAfter("9. a", ""));
        assertEquals(next("3)  "), this.continuer.continueAfter("2)  a", ""));
        assertEquals(next("- [ ] "), this.continuer.continueAfter("- [x] done", ""));
        assertEquals(next("> - "), this.continuer.continueAfter("> - a", ""));
        assertEquals(next("> "), this.continuer.continueAfter("> quote", ""));
    }

    @Test
    void anEmptyItemMovesOutOrEndsTheList() {
        assertEquals(Optional.of(Continuation.replace("")), this.continuer.continueAfter("- ", ""));
        assertEquals(Optional.of(Continuation.replace("")), this.continuer.continueAfter("1. [ ] ", ""));
        assertEquals(Optional.of(Continuation.replace("- ")), this.continuer.continueAfter("  - ", ""));
        assertEquals(Optional.of(Continuation.replace("> ")), this.continuer.continueAfter("> - ", ""));
        assertEquals(Optional.of(Continuation.replace("")), this.continuer.continueAfter("> ", ""));
    }

    @Test
    void anItemWithTextAfterTheCaretIsSplit() {
        assertEquals(next("- "), this.continuer.continueAfter("- ", "foo"));
        assertEquals(next("> "), this.continuer.continueAfter("> ", "foo"));
    }

    @Test
    void aNumberGrowsToNineDigitsAtMost() {
        assertEquals(next("999999999. "), this.continuer.continueAfter("999999998. a", ""));
        assertEquals(Optional.empty(), this.continuer.continueAfter("999999999. a", ""));
    }

    @Test
    void otherLinesOnlyKeepTheirIndentation() {
        assertEquals(Optional.empty(), this.continuer.continueAfter("text", ""));
        assertEquals(Optional.empty(), this.continuer.continueAfter("* * *", ""));
        assertEquals(Optional.empty(), this.continuer.continueAfter("*emphasis*", ""));
        assertEquals(Optional.empty(), this.continuer.continueAfter("2024 was", ""));
    }

    @Test
    void aLineMayHoldALineSeparator() {
        assertEquals(next("2. "), this.continuer.continueAfter("1. a b", ""));
        assertEquals(next("> "), this.continuer.continueAfter("> a\u0085b", ""));
    }

    private static Optional<Continuation> next(final String start) {
        return Optional.of(Continuation.next(start));
    }

    @Test
    void longLines() {
        for (final var line : List.of("-".repeat(20_000), "- ".repeat(20_000), "> ".repeat(20_000) + "a")) {
            assertDoesNotThrow(() -> new ListContinuer().continueAfter(line, ""));
        }
    }
}
