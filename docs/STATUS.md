# Project status

Last updated: version 0.4.0.

## Why 0.x and not 1.0

The number follows [Semantic Versioning](https://semver.org/): a `0.x` version means initial development, and the public API may change between minor versions. `1.0.0` will be the commitment to keep the API stable, and the conditions are not met yet:

- There is no external usage feedback yet.
- There are known limitations (see below).
- Features planned in the [roadmap](ROADMAP.md) are missing: authentication, generation with KSP and a multiplatform client.

## What is included

Described in the [reference](reference.md). 0.1 brought a typed DSL on top of Ktor, reading path, query and body from a `data class`, validation with annotations, errors in a single format, route checks at startup, OpenAPI 3.1, Swagger UI and the `kastapi-test` module. 0.2 hardened it: `415` for bodies that are not JSON, `Allow` on `405` and automatic `HEAD`, the errors KastAPI sends documented in OpenAPI, a builder for `KastApiConfig`, and length and time limits for `@Pattern`. 0.3 added typed headers and cookies, the errors that a route declares, and error messages in the language of the request. 0.4 added dependencies declared in the route, resolved with Ktor's dependency injection and checked at startup. The detail of each change is in the [CHANGELOG](../CHANGELOG.md).

## Known limitations

Ordered from most to least important.

| Limitation | Effect | What would be needed |
| --- | --- | --- |
| Swagger UI is tied to version 5.34.1 from the CDN | It was verified in Chrome (the interface loads and shows the example's operations), but if `swagger-ui-dist` is updated the SRI hashes must be recomputed | An automated browser test is not planned |
| `@Pattern` time limit is checked while the regex reads the text | A match is stopped after `patternTimeoutMillis`, but one stuck between two reads is not interrupted. Backtracking patterns still cost up to that time per value | A startup warning for suspicious patterns |
| The `/docs` interface depends on a CDN | Without an internet connection it is not shown; `/openapi.json` is still served | Serve the resources from the application itself (changes the dependency policy) |
| `kastapi-core` does not include logging (SLF4J) | Without an implementation on the classpath, the `500` error entry and the `@Pattern` time-limit warning are not written | It is documented in the [logging guide](guide/07-logging.md); the example uses logback |
| Dependencies are application singletons | A dependency that must be new on each request (a database session) has to be declared as a factory, `() -> Session`, and the handler creates and closes it | A request scope of KastAPI's own, if real use asks for it (ADR-0008) |
| Errors cannot be declared for a whole group of routes | `errors` is per route, so a `401` that every protected route can send has to be repeated | An `errors` parameter on `group` (ADR-0005), when authentication needs it |
| `apiCheck` does not cover the DSL's `inline reified` functions | A change in `get`, `post`... is not detected by the tool | Compiling the example and the tests covers it in part |
| An own `StatusPages` must be installed before `installKastApi` | Installing it afterwards throws `DuplicatePluginException` | It is documented |
| `sealed`, polymorphic and contextual types are documented as `{}` | Open schema in OpenAPI | Support for `oneOf` and discriminators |
| Default values, `Set` and `Map` keys do not have full support in the schema | Minor details of the document | Extend the schema generator |
| Only the error messages are localized | The OpenAPI document, the startup problems and the log are in English, and so is the message of an `HttpError` unless the handler chooses it with `KastCall.language` | Not planned: they are for developers, or written by the application |
| JSON nesting is limited by kotlinx.serialization (400 levels in 1.12), not by KastAPI | Deeper bodies get `400 malformed_json`, never a server error (covered by tests). The limit depends on the kotlinx.serialization version the application uses | A configurable limit of its own, and a more specific error |
| Requires Kotlin 2.3 or newer | A project on Kotlin 2.2 cannot compile against 0.x: the kotlinx.serialization and Kotlin standard library versions it uses are built with Kotlin 2.4 (checked with kotlinx.serialization 1.12; a CI job keeps checking Kotlin 2.3). KastAPI itself is compiled with a newer Kotlin but targets 2.4, so the compiler version does not raise this minimum (ADR-0009) | Support older Kotlin by depending on older kotlinx.serialization and Ktor, with a test matrix (only if there is demand) |
| Classes shared between modules are public with `@InternalKastApi` | They are public in the bytecode, although they are not part of the stable API (`apiCheck` excludes them) | Review before 1.0 |
| The project was first written in Spanish and then translated to English | Some text may still be untranslated or read awkwardly | Translation reports and fixes are welcome (there is an issue template for it) |

## What is missing

### Released

- 0.1.0: the MVP, published on Maven Central.
- 0.2.0: hardening, see above.
- 0.2.1: the API documentation in the `-javadoc` JARs and checksum verification of the dependencies. No API change.
- 0.3.0: typed headers and cookies, the errors declared per route, localized error messages, and the `KastApiConfig` constructor with named arguments as a compile error.
- 0.4.0: dependencies declared in the route (ADR-0008), and the `KastApiConfig` constructor with named arguments removed from source.

### For 0.5

Condition in the [roadmap](ROADMAP.md): a design approved as an ADR. Planned content: a KSP processor that generates the validation and binding plans at compile time.

### For 1.0

Authentication integrated with OpenAPI, freezing the API, a documentation site. The `-javadoc` JARs hold the Dokka HTML generated from the KDoc since 0.2.1. Condition: adoption feedback. Before freezing the API, the visibility of `InternalKastApi` and the open decisions in the table above should be resolved.

## How decisions are made

- Changes to the public API are discussed in an issue and reflected in the [reference](reference.md).
- Design decisions with alternatives are recorded as ADRs in [`docs/adr`](adr).
- To suggest a change, open an issue with the proposal template (see [CONTRIBUTING](../CONTRIBUTING.md)).
