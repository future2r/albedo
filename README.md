# Albedo

A small IDE for text files, built with Java 27 and JavaFX 27 – written to learn how an IDE works inside: documents and
encodings, a workspace tree, incremental syntax highlighting, formatting, and language support that comes from
separate modules.

![Albedo: the tree of an opened folder on the left, a JSON file with coloured syntax and a marked problem in the editor, its encoding and language in the status bar](docs/screenshot.png)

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
