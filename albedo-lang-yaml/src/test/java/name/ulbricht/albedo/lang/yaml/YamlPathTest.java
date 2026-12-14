package name.ulbricht.albedo.lang.yaml;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

final class YamlPathTest {

    private static final String TEXT = """
            jobs:
              build:
                steps:
                  - uses: checkout
                  - name: Build
                    run: make
            "two words": {a: [x, y]}
            """;

    @Test
    void keysAndIndexes() {
        assertEquals(".jobs.build.steps[1].run", YamlPath.at(TEXT, TEXT.indexOf("make")));
        assertEquals(".jobs.build.steps[1].run", YamlPath.at(TEXT, TEXT.indexOf("run")));
        assertEquals(".jobs.build.steps[0].uses", YamlPath.at(TEXT, TEXT.indexOf("checkout") + 3));
        assertEquals(".jobs.build", YamlPath.at(TEXT, TEXT.indexOf("build")));
        assertEquals(".\"two words\".a[1]", YamlPath.at(TEXT, TEXT.indexOf('y')));
        assertEquals(".jobs.\"runs-on\"", YamlPath.at("jobs:\n  runs-on: x\n", 12), "a minus needs quotes");
    }

    @Test
    void outsideOfEveryKeyIsTheRoot() {
        assertEquals(".", YamlPath.at("", 0));
        assertEquals(".", YamlPath.at("# comment\na: 1", 3));
    }

    @Test
    void theDocumentThatHoldsTheCaret() {
        final var text = "a: 1\n---\nb:\n  c: 2\n";
        assertEquals(".b.c", YamlPath.at(text, text.indexOf('2')));
    }
}
