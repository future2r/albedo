# Albedo

A small IDE for text files, built with Java 27 and JavaFX 27 – written to learn how an IDE works inside: documents and
encodings, a workspace tree, incremental syntax highlighting, formatting, and language support that comes from
separate modules.

![Albedo: the tree of an opened folder on the left, a JSON file with coloured syntax and a marked problem in the editor, its encoding and language in the status bar](docs/screenshot.png)

## Features

- **Editor** – tabs, syntax highlighting, find and replace, bracket matching, word wrap, visible whitespace and zoom
- **Files** – any encoding of the JDK with or without a byte order mark, LF, CRLF and CR, `.editorconfig`, and a
  comparison with the file on the disk
- **Folder** – a tree that follows changes on the disk, file operations, search in all files, and Quick Open for
  files, lines and symbols
- **Languages** – CSV and TSV, HTML, INI and EditorConfig, JSON and JSON with comments, log files, Markdown,
  Properties, XML and YAML; depending on the language with validation, quick fixes, formatting, structure view and
  commands
- **User interface** – light and dark theme, English and German, and a window that never blocks: files are read and
  written in the background

## Architecture

| Module | Content |
|---|---|
| `albedo-spi` | The contract of a language module: `Language` and what it may bring; depends on `java.base` only |
| `albedo-core` | Documents, encodings, search, comparison, settings and the plugin loader, without user interface |
| `albedo-app` | The JavaFX application, with views in FXML (MVVM) |
| `albedo-lang-*` | The language modules; each depends on the SPI only |
| `albedo-dist` | Collects the plugins, starts the application and packages it |
| `albedo-e2e` | End-to-end tests of the whole application |

Albedo itself knows only plain text. Everything that concerns a file format lives in its language module, and the build
checks that.

## Plugins

Language modules are plugins. Albedo loads them at the start from the folder `plugins` next to its launcher, or from
the folder the system property `albedo.plugins` names.

- A plugin is a modular JAR, an exploded module or a folder of modules that belong together. It provides
  `name.ulbricht.albedo.spi.Language` as a service.
- Each plugin gets a module layer of its own. It can use the SPI and the modules the application loads itself, among
  them `java.xml`, but no other plugin and no further module of the JDK.
- The identifier of a language consists of lower case letters, digits and hyphens; its extensions are in lower case.
- Two plugins with a module of the same name or a language of the same identifier are both left out.

## Requirements

JDK 27 as `JAVA_HOME` (Maven runs on it) and as a toolchain in `~/.m2/toolchains.xml` (compiling, tests, running and
packaging use it).

## Build and run

| Command | Result |
|---|---|
| `./mvnw verify` | Compiles every module (warnings are errors), checks the code style with Checkstyle, runs the tests and the end-to-end tests, checks the Javadoc for completeness |
| `./mvnw verify -pl albedo-e2e -am -Dtest=NoUnitTest -Dsurefire.failIfNoSpecifiedTests=false` | Runs only the end-to-end tests |
| `./mvnw -pl albedo-dist -am package -DskipTests exec:exec` | Starts Albedo with the language plugins of `albedo-dist/target/plugins` |
| `./mvnw -Ppackage package` | Runtime image (`albedo-dist/target/image`), application in `albedo-dist/target/dist` and its ZIP: on Windows the folder `Albedo` with `Albedo.exe`, on Linux `Albedo/bin`, on macOS `Albedo.app/Contents/MacOS`, each with the launcher and the folder `plugins` |

## Releases

A release is a commit whose POM carries the version without `-SNAPSHOT`, with a tag `vX.Y.Z` on it (numbers only, as
jpackage requires). The property `app.version` never has the suffix and must already be the release version. To release
`1.0.0` from an up-to-date `main` without local changes (the quotes are for PowerShell):

```
./mvnw versions:set "-DnewVersion=1.0.0" "-DgenerateBackupPoms=false"
./mvnw verify
git commit -am "Release 1.0.0"
git tag v1.0.0
./mvnw versions:set "-DnewVersion=1.0.1-SNAPSHOT" "-DgenerateBackupPoms=false"
./mvnw -N versions:set-property "-Dproperty=app.version" "-DnewVersion=1.0.1" "-DgenerateBackupPoms=false"
git commit -am "Start development of 1.0.1"
git push origin main v1.0.0
```

The tag starts `release.yml`, which stops if the tag, the project version and `app.version` differ. It builds, tests
and publishes a GitHub release with unsigned ZIPs for Windows and Linux (x64). Afterwards, complete the release notes on
GitHub: the generated ones list only pull requests. If the workflow fails because of the code, fix it and release the
next version instead of moving the tag.

## License

[MIT](LICENSE)
