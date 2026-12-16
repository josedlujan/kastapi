plugins {
    alias(libs.plugins.kotlin.jvm) apply false
    alias(libs.plugins.kotlin.serialization) apply false
    alias(libs.plugins.ktlint) apply false
    alias(libs.plugins.maven.publish) apply false
    alias(libs.plugins.dokka) apply false
    alias(libs.plugins.binary.compatibility.validator)
}

// The examples are not part of the public API (they are excluded from apiCheck/apiDump).
apiValidation {
    ignoredProjects.add("hello")
    // Public only because of Kotlin limitations across modules: not part of the stable API.
    nonPublicMarkers.add("dev.kastapi.openapi.InternalKastApi")
}

// Configuration common to all modules (`:examples` is only a container folder, not a module).
configure(subprojects.filter { it.path != ":examples" }) {
    group = "dev.kastapi"
    version = "0.4.0"

    apply(plugin = "org.jetbrains.kotlin.jvm")
    apply(plugin = "org.jlleitschuh.gradle.ktlint")

    repositories {
        mavenCentral()
    }

    extensions.configure<org.jetbrains.kotlin.gradle.dsl.KotlinJvmProjectExtension> {
        jvmToolchain(21)
        // Compiled with the current Kotlin, but the output targets Kotlin 2.4 so that projects on Kotlin 2.3 can
        // still read it (ADR-0009). Raise these together with the oldest supported Kotlin.
        coreLibrariesVersion = "2.4.21"
        compilerOptions {
            languageVersion.set(org.jetbrains.kotlin.gradle.dsl.KotlinVersion.KOTLIN_2_4)
            apiVersion.set(org.jetbrains.kotlin.gradle.dsl.KotlinVersion.KOTLIN_2_4)
        }
    }

    extensions.configure<org.jlleitschuh.gradle.ktlint.KtlintExtension> {
        version.set(rootProject.libs.versions.ktlint.engine)
    }

    dependencies {
        "testImplementation"(rootProject.libs.kotlin.test)
    }

    tasks.withType<Test>().configureEach {
        useJUnitPlatform()
    }
}

// `core` and `openapi` share classes marked with @InternalKastApi: both opt in.
configure(subprojects.filter { it.path == ":kastapi-core" || it.path == ":kastapi-openapi" }) {
    extensions.configure<org.jetbrains.kotlin.gradle.dsl.KotlinJvmProjectExtension> {
        compilerOptions {
            optIn.add("dev.kastapi.openapi.InternalKastApi")
        }
    }
}

// Library modules: explicit API and warnings as errors ("no new warnings").
configure(subprojects.filter { it.path.startsWith(":kastapi-") }) {
    extensions.configure<org.jetbrains.kotlin.gradle.dsl.KotlinJvmProjectExtension> {
        explicitApi()
        compilerOptions {
            allWarningsAsErrors.set(true)
        }
    }
}

// Dokka: `kastapi-openapi` is public only because it is a separate module from `kastapi-core`; everything in it is
// @InternalKastApi and not part of the API, so it is left out of the generated documentation.
configure(subprojects.filter { it.path == ":kastapi-openapi" }) {
    apply(plugin = "org.jetbrains.dokka")
    extensions.configure<org.jetbrains.dokka.gradle.DokkaExtension> {
        dokkaSourceSets.configureEach {
            perPackageOption {
                matchingRegex.set("dev\\.kastapi\\.openapi.*")
                suppress.set(true)
            }
        }
    }
}

// Publishing to Maven Central (Central Portal) with the vanniktech plugin, which also builds the sources and
// javadoc JARs that Central requires. `./gradlew publishToMavenLocal` still works for local testing.
// Artifacts are signed only when a signing key is configured (see CONTRIBUTING.md), so normal builds and CI
// do not need any secret.
configure(subprojects.filter { it.path.startsWith(":kastapi-") }) {
    apply(plugin = "com.vanniktech.maven.publish")
    apply(plugin = "org.jetbrains.dokka")
    extensions.configure<com.vanniktech.maven.publish.MavenPublishBaseExtension> {
        // The -javadoc JAR holds the HTML that Dokka generates from the KDoc.
        configure(
            com.vanniktech.maven.publish.KotlinJvm(
                javadocJar = com.vanniktech.maven.publish.JavadocJar.Dokka("dokkaGeneratePublicationHtml"),
                sourcesJar = com.vanniktech.maven.publish.SourcesJar.Sources(),
            ),
        )
        publishToMavenCentral()
        if (project.hasProperty("signingInMemoryKey") || project.hasProperty("signing.keyId")) {
            signAllPublications()
        }
        pom {
            name.set(project.name)
            description.set("KastAPI: HTTP APIs in Kotlin on top of Ktor, where the handler's types define validation and OpenAPI.")
            inceptionYear.set("2026")
            url.set("https://github.com/josedlujan/kastapi")
            licenses {
                license {
                    name.set("The Apache License, Version 2.0")
                    url.set("https://www.apache.org/licenses/LICENSE-2.0.txt")
                    distribution.set("https://www.apache.org/licenses/LICENSE-2.0.txt")
                }
            }
            developers {
                developer {
                    id.set("josedlujan")
                    name.set("José Dimas Luján Castillo")
                    url.set("https://github.com/josedlujan")
                }
            }
            scm {
                url.set("https://github.com/josedlujan/kastapi")
                connection.set("scm:git:git://github.com/josedlujan/kastapi.git")
                developerConnection.set("scm:git:ssh://git@github.com/josedlujan/kastapi.git")
            }
        }
    }
}
