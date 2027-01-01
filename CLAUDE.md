# Albedo

A small IDE for text files with Java 27 and JavaFX 27.

## Build

- Maven Wrapper. Maven runs on JDK 27 (`JAVA_HOME`); compiling, tests, `exec:exec`,
  jlink and jpackage use the JDK 27 toolchain from `~/.m2/toolchains.xml`.
- `mvnw verify`: compiles with `-Xlint:all -Werror`, runs Checkstyle (`config/checkstyle/checkstyle.xml`,
  also on test code), all tests, and javadoc with doclint on the main code (every public and
  protected element needs a complete doc comment; warnings fail the build).
- `mvnw -pl albedo-dist -am package -DskipTests exec:exec`: starts the application with every language module as a
  plugin from `albedo-dist/target/plugins`.
- `mvnw -Ppackage package`: runtime image `albedo-dist/target/image` (jlink), application in
  `albedo-dist/target/dist` (jpackage; on Windows the folder `Albedo` with `Albedo.exe`) and a ZIP of it.
- Project-specific values go into the parent POM's "Project" properties and the dependencies. All plugin
  and library versions are pinned as properties ("Libraries", "Plugins"); check for updates with `mvnw versions:display-plugin-updates versions:display-property-updates`.

## Rules

- Never start the application without asking first: it opens a window on the user's PC.
- Run `mvnw verify` before every commit and commit only if it passes. Then review the diff for
  leftovers (debug output, commented-out code, missing tests).
- Code, identifiers, Javadoc and all documentation are in English.
- Documentation describes the current state briefly: no history, no user manual, nothing the code already says.
- Doc comments are Markdown only (`///`, JEP 467); never write `/** */`.
- Local variables use `var` wherever the type stays exactly the same (not with `null`, lambdas,
  array initializers, numeric widening or boxing).
- `final` wherever possible: local and pattern variables, parameters and catch parameters that are not reassigned. Every
  instance field is accessed with `this.` (Checkstyle enforces both).
- Entry point: `Main` in the root package only launches the application; the JavaFX application class is `<Name>App`.
- Settings are stored with `java.util.prefs` under the node `name/ulbricht/albedo`; tests use in-memory preferences.
- Text files follow `.editorconfig`.

## Project specifics

- Modules: `albedo-spi` (the contract of a language module, depends on `java.base` only), `albedo-core` (everything
  without user interface), `albedo-app` (the JavaFX application), `albedo-lang-*` (one per format, each depends on the
  SPI only), `albedo-dist` (collects the plugins, starts and packages the application), `albedo-e2e` (end-to-end tests).
- Plugins are loaded at the start from the folder `plugins` next to the launcher, or from the folder in the system
  property `albedo.plugins`; the rules are in `PluginLoader`.
- **Format neutrality:** everything that concerns one file format lives only in its module `albedo-lang-<id>`;
  SPI, core and application know formats only through `Language`. The Enforcer rules in the module POMs and
  `FormatNeutralityTest` check this; tests of core and application use `TestLanguage`, never a real language module.
- A new language module goes into the parent's `<modules>` and `dependencyManagement`, into the dependencies of
  `albedo-dist` with scope `provided` (which copies it into the plugin folder) and into `AllPluginsIT`.
  Language modules are plugins, never part of the runtime image, and can use only the modules the
  application loads itself; adding a module of the JDK to `jlink.modules` does not make it available to them.
- New methods of `Language` are `default` methods, so existing language modules keep working.
- User interface texts: `messages.properties` (English) and `messages_de.properties` with the same keys; a language
  module brings its own texts. FXML files refer to them as `%key`.
- Views are FXML, in MVVM: the view class (`<Name>View` or `<Name>Dialog`) loads `<class>.fxml` with `Views.load` and
  is what the rest of the application uses; the `<Name>Controller` only binds and forwards; the `<Name>ViewModel` holds
  state and logic and is tested without FXML. A view without state needs no view model. Only what is made from data
  (menu items, rows, tabs, tree cells) is built in code; plain questions and messages are `Alert`s. A package with
  controllers is `opens … to javafx.fxml` in `module-info.java`. FXML files have no `<?xml …?>` declaration:
  `FormatNeutralityTest` rejects the word.
- Listeners on an `ObservableValue` use `subscribe`, not `addListener`; `ObservableList`/`Map`/`Set` listeners stay
  `addListener`.
- What fails without a message to the user goes to `Log.application()`, never straight to `System.err`.
- Nothing blocks the JavaFX thread: file access and other slow work run in the background.
- Look at the user interface without opening a window: `mvnw test -pl albedo-app -am -Dtest=ScreenshotTest
  -Dsurefire.failIfNoSpecifiedTests=false -Dshots=<directory>` (light and dark).
- End-to-end tests (`*IT` in `albedo-e2e`) run headless in `mvnw verify`; no window opens, so they need no permission.
  One class per scenario, since JavaFX starts an application once per JVM. They operate Albedo only through
  `RunningAlbedo`, never name a language module as a dependency, and cover only how the parts work together.
- Generated files, never edited by hand: the icons (`java tools/IconGenerator.java` from the project root, after
  changing the motif) and, after visible changes to the main window, `docs/screenshot.png`: `mvnw verify -pl albedo-e2e
  -am -Dtest=NoUnitTest -Dsurefire.failIfNoSpecifiedTests=false -Dit.test=ReadmeScreenshotIT
  -Dscreenshot=docs/screenshot.png`. Commit the output.
