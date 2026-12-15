# ADR-0009: Compile with the newest Kotlin, target an older language version

- Status: Accepted
- Date: 2026-12-11

## Context

KastAPI promises that a project on Kotlin 2.3 or newer can use it. The `compat/kotlin-2.3` CI job checks this: it compiles and tests a small application with Kotlin 2.3.0 against the modules built from the checkout.

Kotlin 2.5.0 was released, and Dependabot proposed it (#46). With the plain version bump, the library builds and its tests pass, but `compat/kotlin-2.3` fails for two reasons:

- The class files carry Kotlin metadata 2.5.0, and the Kotlin 2.3 compiler reads metadata up to 2.4.0. It reports the KastAPI classes as incompatible and cannot resolve `kastApi`, `post` or the validation annotations.
- The published POM and Gradle module metadata depend on `kotlin-stdlib` 2.5.0, which Kotlin 2.3 cannot read either.

Staying on Kotlin 2.4 is not a lasting answer. Ktor and kotlinx.serialization will move to 2.5, and Dependabot could not update them, KastAPI would fall behind on fixes, security ones included. For now `dependabot.yml` ignores Kotlin 2.5 and later.

## Options

1. **Compile with Kotlin 2.5, keep the language and API version at 2.4 and depend on `kotlin-stdlib` 2.4.21.** The compiler is current, and the output is what a Kotlin 2.4 compiler would accept.
2. **Raise the oldest supported Kotlin to 2.4.** Only the version bump; projects on Kotlin 2.3 can no longer use new KastAPI releases.
3. **Stay on Kotlin 2.4** until there is a reason to move. No change, and the problem comes back with the first dependency that needs 2.5.

## Decision

Option 1. The root `build.gradle.kts` sets, for every module:

```kotlin
coreLibrariesVersion = "2.4.21"
compilerOptions {
    languageVersion.set(KotlinVersion.KOTLIN_2_4)
    apiVersion.set(KotlinVersion.KOTLIN_2_4)
}
```

It was tested before deciding, with Kotlin 2.5.0 and these settings, on a local build:

- `clean build apiCheck publishToMavenLocal` passes with the 373 tests, with warnings as errors and no new warning.
- The classes carry metadata `mv=[2,4,0]`, and the POM of the four modules depends on `kotlin-stdlib` 2.4.21.
- `compat/kotlin-2.3` and `compat/binary-0.1` pass against those modules, and the example serves `/docs` and `/openapi.json`.

2.4 is the version that KastAPI's own dependencies already need: kotlinx.serialization 1.13.0 depends on `kotlin-stdlib` 2.4.10 (Ktor 3.6.2 on 2.3.21). Going lower would not help a consumer, because that stdlib arrives anyway. A Kotlin 2.3 compiler can read 2.4 metadata, which is why Kotlin 2.3 is the oldest supported consumer (see the status page).

## Consequences

- Kotlin, its Gradle plugin and its serialization plugin can follow the latest release, and Dependabot can propose them again.
- A project on Kotlin 2.3 can keep using new KastAPI releases.
- The library code cannot use language features or standard library functions newer than Kotlin 2.4. None is needed today.
- Every Kotlin update needs `compat/kotlin-2.3` to pass. CI runs it on every pull request, Dependabot's included.
- The oldest supported Kotlin is now a setting in the build, not a side effect of the compiler version.

To be reviewed when one of these happens:

- Kotlin deprecates language version 2.4. The compiler warns first, and with `allWarningsAsErrors` the build fails, so it cannot go unnoticed.
- A dependency of KastAPI requires a newer `kotlin-stdlib`. The setting is then raised to match, and so is the documented oldest Kotlin, with a CHANGELOG entry.
- KastAPI needs a language feature from a newer version.
