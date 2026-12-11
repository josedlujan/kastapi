# Contributing to KastAPI

Thanks for your interest!

## Before you start

- For big changes or changes to the public API, open an issue first, or write an ADR (`docs/adr/TEMPLATE.md`).
- Look for issues labeled `good first issue` if this is your first contribution.

## Translations

KastAPI was designed and first written in Spanish, and then translated to English. Some documentation, KDoc comments, code comments or test names may still be in Spanish. Translating them, or fixing an awkward sentence, is a welcome contribution: open an issue or send a pull request. Keep these in mind:

- The Spanish front page is `README.es.md`. Everything else should end up in English.
- Do not translate identifiers, error `code` values or anything that changes behavior without opening an issue first.

## Environment

- JDK 21
- `./gradlew build` must pass before you open a PR.

## Style

- Official Kotlin style + ktlint (`./gradlew ktlintFormat`).
- `explicitApi()`: declare visibility explicitly.
- KDoc on everything public.
- Conventional Commits.

## Pull requests

- One thing per PR.
- Include tests.
- Update `CHANGELOG.md` under `Unreleased`.
- If you change the public API, run `./gradlew apiDump` and explain the change.

## Deprecation policy

Before 1.0 we still change the API, but we do it in steps so that upgrading is never a surprise:

- A replacement ships first. The old form is marked `@Deprecated` at `WARNING` level in that same release, with a `ReplaceWith` when possible, and keeps working with the same JVM signature.
- In the next minor release the level goes to `ERROR`.
- The release after that removes it from source. If code compiled against an older version may still call it, it stays in the compiled class as `@Deprecated` at `HIDDEN` level, so that code keeps linking; `compat/binary-0.1` checks this.
- Every deprecation and removal is listed in the `CHANGELOG`.

`compat/binary-0.1` guards the first step: a consumer compiled against 0.1.1 from Maven Central has to keep linking and passing with the jars built from the current checkout. Do not delete or change a signature it uses before the removal schedule says so.

## Dependency verification

`gradle/verification-metadata.xml` holds the SHA-256 of every dependency and plugin that the build downloads. Gradle checks them on every build, so an artifact that changes under the same version fails the build instead of ending up in a release.

When a dependency or plugin version changes, the build fails with `Dependency verification failed` until the new hashes are in the file. Dependabot does not update it, so each of its pull requests needs these steps:

1. Check out the branch.
2. Regenerate the hashes from an empty Gradle home, so that nothing is skipped because it is already cached. An empty home does not have your `~/.gradle/gradle.properties`, so tell Gradle where JDK 21 is:

   ```bash
   GRADLE_USER_HOME="$(mktemp -d)" ./gradlew --write-verification-metadata sha256 \
     clean build apiCheck dokkaGeneratePublicationHtml publishToMavenLocal --rerun-tasks --no-build-cache \
     -Porg.gradle.java.installations.paths=/path/to/jdk-21
   ```

   Keep `clean` first in the list of tasks. Write `GRADLE_USER_HOME=...` in front of the command, as above, and do not `export` it: an exported value stays in the shell, and the next commands (a release upload too) would use an empty home without your credentials.
3. Review the diff. It adds the new versions, and a bumped group can bring many transitive entries.
4. Remove the entries of the versions that no longer exist (for the Ktor group, all the ones of the old version). Keep every other old entry: Gradle still reads the POM of a version that conflict resolution does not pick, and the build classpath of the Gradle plugins can use other versions than the application does. When in doubt, keep it.
5. Check it in strict mode, again from an empty home:

   ```bash
   GRADLE_USER_HOME="$(mktemp -d)" ./gradlew clean build apiCheck dokkaGeneratePublicationHtml publishToMavenLocal \
     --dependency-verification strict -Porg.gradle.java.installations.paths=/path/to/jdk-21
   ```
6. Commit the file to the pull request branch.

Do not delete the file to generate it again from scratch. It would lose the Bouncy Castle entries (`org.bouncycastle`), which Gradle only resolves when a signing key is configured, as on the maintainer's machine when it publishes: the next signed release would fail with `Dependency verification failed`. When the file is up to date, running the command of step 2 changes nothing.

The projects under `compat/` are separate builds and are not covered.

## Useful commands

```bash
./gradlew build                  # compile, tests and checks
./gradlew ktlintFormat           # fix the style
./gradlew apiCheck               # public API compatibility
./gradlew dokkaGeneratePublicationHtml   # API documentation (HTML in each module's build/dokka/html)
./gradlew assemble && ./gradlew -p compat/binary-0.1 test -PkastapiVersion=<version>   # 0.1 binary compatibility
./gradlew publishToMavenLocal    # install the modules to try them in another project
./gradlew :examples:hello:run    # example at http://localhost:8080
```

## Releasing (maintainers)

Artifacts are published to Maven Central through the Central Portal with the
[vanniktech plugin](https://vanniktech.github.io/gradle-maven-publish-plugin/central/). The `dev.kastapi`
namespace is verified with a DNS record on `kastapi.dev`.

Secrets never go in the repository. Put them in `~/.gradle/gradle.properties` (or in `ORG_GRADLE_PROJECT_*`
environment variables):

```properties
mavenCentralUsername=<Central Portal user token name>
mavenCentralPassword=<Central Portal user token password>
signingInMemoryKey=<output of: gpg --export-secret-keys --armor KEY_ID, as one line with \n for line breaks>
signingInMemoryKeyId=<last 8 characters of the key ID>
signingInMemoryKeyPassword=<key passphrase>
```

Artifacts are only signed when a signing key is configured, so normal builds and CI need no secrets.

1. Update `CHANGELOG.md`, set the version in `build.gradle.kts` and merge the PR.
2. Tag the release (`git tag -a vX.Y.Z`) on the merged commit and push the tag. The `Release` workflow then checks
   that the tag matches the version in `build.gradle.kts`, that `CHANGELOG.md` has a `## [X.Y.Z]` section and that
   the commit is on `main`; it runs the CI checks and creates a **draft** GitHub Release with the notes from the
   `CHANGELOG`. It uses no secrets and does not publish to Maven Central.
3. From that tag, run `./gradlew publishToMavenCentral`. This uploads the signed artifacts as a deployment.
4. Review the deployment in the [Central Portal](https://central.sonatype.com/publishing/deployments) and press
   **Publish**. A published version is immutable: it cannot be deleted or changed.
5. Once the artifacts are visible on Maven Central, open the draft GitHub Release that the workflow created, read it
   and publish it.
