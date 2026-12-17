package name.ulbricht.albedo.core.language;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.jar.JarOutputStream;
import java.util.spi.ToolProvider;
import java.util.zip.ZipEntry;

import name.ulbricht.albedo.core.testing.TestLanguage;
import name.ulbricht.albedo.spi.Language;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

final class PluginLoaderTest {

    @TempDir
    private Path folder;

    // the sources of the plugins, apart from the plugin folder
    @TempDir
    private Path work;

    @Test
    void aPluginBringsItsLanguagesInALayerOfItsOwn() throws IOException {
        plugin("one", "plugin.one", "first");
        plugin("two", "plugin.two", "second");
        Files.writeString(this.folder.resolve("readme.txt"), "not a plugin");

        final var registry = LanguageRegistry.load(this.folder, Set.of());

        assertEquals(List.of("first", "second"), registry.languages().stream().map(Language::id).toList());
        assertEquals(List.of(), registry.problems());
        assertEquals(this.folder, registry.pluginFolder().orElseThrow());
        final var first = registry.languages().getFirst().getClass().getModule();
        assertEquals("plugin.one", first.getName());
        assertNotSame(ModuleLayer.boot(), first.getLayer());
        assertNotSame(first.getLayer(), registry.languages().getLast().getClass().getModule().getLayer());
    }

    @Test
    void aMissingFolderHasNoPlugins() {
        final var registry = LanguageRegistry.load(this.folder.resolve("missing"), Set.of());
        assertTrue(registry.languages().isEmpty());
        assertTrue(registry.problems().isEmpty());
    }

    @Test
    void brokenPluginsAreLeftOutAndTheOthersLoad() throws IOException {
        plugin("good", "plugin.good", "good");
        Files.writeString(this.folder.resolve("broken.jar"), "not a JAR");
        plugin("needs", "plugin.needs", "needs", "requires missing.module;");
        plugin("empty", "plugin.empty", null);
        plugin("throws", "plugin.failing", "THROW");
        plugin("nameless", "plugin.nameless", "NULL");
        // an identifier names a node of the preferences: a slash would make it a path
        plugin("slash", "plugin.slash", "a/b");
        plugin("upper", "plugin.upper", "Upper");

        final var registry = LanguageRegistry.load(this.folder, Set.of());

        assertEquals(List.of("good"), registry.languages().stream().map(Language::id).toList());
        assertEquals(List.of("broken.jar:UNREADABLE", "empty:NO_LANGUAGE", "nameless:FAILED", "needs:UNRESOLVED",
                "slash:FAILED", "throws:FAILED", "upper:FAILED"),
                registry.problems().stream().map(PluginLoaderTest::describe).toList());
    }

    @Test
    void aModuleOrALanguageThatComesTwiceIsRefusedInEveryPlugin() throws IOException {
        plugin("a", "plugin.same", "a");
        plugin("b", "plugin.same", "b");
        plugin("c", "plugin.c", "twice");
        plugin("d", "plugin.d", "twice");
        plugin("e", "plugin.e", "alpha");

        final var problems = PluginLoader.load(this.folder, List.of(TestLanguage.of("alpha")), Set.of()).problems();

        assertEquals(List.of("a:DUPLICATE_MODULE:plugin.same", "b:DUPLICATE_MODULE:plugin.same",
                "c:DUPLICATE_LANGUAGE:twice", "d:DUPLICATE_LANGUAGE:twice", "e:DUPLICATE_LANGUAGE:alpha"),
                problems.stream().map(problem -> describe(problem) + ":" + problem.detail()).toList());
    }

    @Test
    void aPluginThatIsSwitchedOffRunsNoCodeAndLeavesItsDuplicatesToTheOthers() throws IOException {
        plugin("good", "plugin.good", "twice");
        // its language fails as soon as it is asked for its identifier
        plugin("off", "plugin.off", "THROW");
        plugin("same", "plugin.good", "other");

        final var result = PluginLoader.load(this.folder, List.of(), Set.of("off", "same"));

        assertEquals(List.of(), result.problems());
        assertEquals(List.of("twice"), result.languages().stream().map(Language::id).toList());
        assertEquals(List.of("good:Loaded", "off:Disabled", "same:Disabled"),
                result.plugins().stream().map(PluginLoaderTest::describe).toList());
        final var off = result.plugins().get(1);
        assertEquals(List.of(new Plugin.ModuleVersion("plugin.off", Optional.empty())), off.modules());
        assertEquals(List.of(), off.languages());
        assertTrue(off.switchable());
        assertEquals(Optional.of("off"), off.fileName());
    }

    @Test
    void everyEntryOfTheFolderIsAPluginWithItsState() throws IOException {
        plugin("one", "plugin.one", "first");
        Files.writeString(this.folder.resolve("broken.jar"), "not a JAR");

        final var registry = LanguageRegistry.load(this.folder, Set.of());

        assertEquals(List.of("broken.jar:Failed", "one:Loaded"),
                registry.plugins().stream().map(PluginLoaderTest::describe).toList());
        final var broken = registry.plugins().getFirst();
        assertEquals(List.of(), broken.modules());
        assertEquals(registry.problems().getFirst(), ((Plugin.Failed) broken.state()).problem());
        assertEquals(List.of("first"), registry.plugins().getLast().languages().stream().map(Language::id).toList());
    }


    @Test
    void aJarThatIsNoModuleIsRefused() throws IOException {
        plugin("good", "plugin.good", "good");
        // Java would make an automatic module of this JAR, whose language would work
        plugin("plain", "plugin.plain", "plain");
        final var module = Files.move(this.folder.resolve("plain"), this.work.resolve("plain"));
        try (var jar = new JarOutputStream(Files.newOutputStream(this.folder.resolve("plain.jar")))) {
            jar.putNextEntry(new ZipEntry("plugin_plain/Lang.class"));
            jar.write(Files.readAllBytes(module.resolve("plugin_plain/Lang.class")));
            jar.putNextEntry(new ZipEntry("META-INF/services/" + Language.class.getName()));
            jar.write("plugin_plain.Lang".getBytes(StandardCharsets.UTF_8));
        }

        final var registry = LanguageRegistry.load(this.folder, Set.of());

        assertEquals(List.of("good:Loaded", "plain.jar:Failed"),
                registry.plugins().stream().map(PluginLoaderTest::describe).toList());
        assertEquals("plain.jar:UNREADABLE", describe(registry.problems().getFirst()));
        assertEquals(List.of(), registry.plugins().getLast().modules());
    }

    @Test
    void aLanguageWithoutFileNamesIsRefused() throws IOException {
        plugin("names", "plugin.names", "NAMES");

        final var problem = LanguageRegistry.load(this.folder, Set.of()).problems().getFirst();

        assertEquals("names:FAILED", describe(problem));
        assertTrue(problem.detail().contains("file names"), problem.detail());
    }

    // "THROW" makes a language whose identifier fails, "NULL" one without an identifier
    private static String id(final String language) {
        return switch (String.valueOf(language)) {
            case "THROW" -> "throw new IllegalStateException(\"broken\");";
            case "NULL" -> "return null;";
            case "NAMES" -> "return \"names\";";
            default -> "return \"" + language + "\";";
        };
    }

    @Test
    void aPluginFolderThatCannotBeListedIsOneProblemThatCannotBeSwitched() throws IOException {
        final var file = Files.writeString(this.folder.resolve("plugins.txt"), "no folder");

        final var plugins = PluginLoader.load(file, List.of(), Set.of("plugins.txt")).plugins();

        assertEquals(List.of("plugins.txt:Failed"), plugins.stream().map(PluginLoaderTest::describe).toList());
        assertFalse(plugins.getFirst().switchable(), "the folder is no plugin to switch off");
    }

    private static String describe(final Plugin plugin) {
        return plugin.fileName().orElse("") + ":" + plugin.state().getClass().getSimpleName();
    }

    private static String describe(final PluginProblem problem) {
        return problem.path().getFileName() + ":" + problem.kind();
    }

    /// Compiles an exploded module into the plugin folder; with a language identifier it provides a language.
    private void plugin(final String folderName, final String module, final String language, final String... more)
            throws IOException {
        final var sources = Files.createTempDirectory(this.work, "src");
        final var pkg = module.replace('.', '_');
        final var provides = language == null ? ""
                : "provides name.ulbricht.albedo.spi.Language with " + pkg + ".Lang;";
        final var info = Files.writeString(sources.resolve("module-info.java"), "module " + module
                + " { requires name.ulbricht.albedo.spi; " + String.join(" ", more) + " " + provides + " }");
        final var lang = Files.writeString(Files.createDirectories(sources.resolve(pkg)).resolve("Lang.java"),
                "package " + pkg + "; public final class Lang implements name.ulbricht.albedo.spi.Language {"
                + " public String id() { " + id(language) + " }"
                + " public String displayName() { return \"" + language + "\"; }"
                + ("NAMES".equals(language) ? " public java.util.Set<String> fileNames() { return null; }" : "")
                + " public java.util.Set<String> extensions() { return java.util.Set.of(); } }");
        final var spi = ModuleLayer.boot().configuration().findModule("name.ulbricht.albedo.spi").orElseThrow()
                .reference().location().map(Path::of).orElseThrow();
        // a module that requires a missing module is compiled against a stand-in
        final var stub = Files.createTempDirectory(this.work, "stub");
        Files.writeString(stub.resolve("module-info.java"), "module missing.module { }");
        final var stubClasses = stub.resolve("classes");
        javac("-d", stubClasses.toString(), stub.resolve("module-info.java").toString());
        javac("--module-path", spi + java.io.File.pathSeparator + stubClasses, "-d",
                this.folder.resolve(folderName).toString(), info.toString(), lang.toString());
    }

    private static void javac(final String... arguments) {
        final var output = new StringWriter();
        final var javac = ToolProvider.findFirst("javac").orElseThrow();
        final var result = javac.run(new PrintWriter(output), new PrintWriter(output), arguments);
        assertEquals(0, result, output.toString());
    }
}
