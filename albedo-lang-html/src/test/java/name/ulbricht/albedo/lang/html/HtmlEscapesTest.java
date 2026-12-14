package name.ulbricht.albedo.lang.html;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.nio.charset.StandardCharsets;

import org.junit.jupiter.api.Test;

final class HtmlEscapesTest {

    @Test
    void textTitlesAndValuesGetReferencesScriptsAndCommentsKeepTheirCharacters() {
        final var text = "<p title=\"€\" class=ü>€ &amp; ü 😀</p><title>€</title><script>x='€'</script><!-- € -->";
        assertEquals("<p title=\"&#x20AC;\" class=&#xFC;>&#x20AC; &amp; &#xFC; &#x1F600;</p><title>&#x20AC;</title>"
                + "<script>x='€'</script><!-- € -->",
                new HtmlEscapes().escape(text, StandardCharsets.US_ASCII.newEncoder()));
    }
}
