# ADR-0007: Localized error messages chosen with `Accept-Language`

- Status: Accepted
- Date: 2026-11-29

## Context

Every error that KastAPI sends has a stable `error` and, in the details, a stable `code` (`required`, `min`, `pattern`...), and a `message` in English. Since 0.1 all the texts are in one place (`errors/Messages.kt`) so that this could be done later. The roadmap lists it for 0.3.

Which texts reach a client, and which do not:

- **Client-facing, to translate**: the `message` of the error (`The request has 2 validation errors`, `Route GET /x does not exist`, `Internal server error`, the `400`, `413` and `415` texts) and the `message` of each detail (`is required`, `must be greater than or equal to 18`, `must have at least 3 characters`...). About 25 texts, two of them with plural forms.
- **Developer-facing, not translated**: the startup problems (`KastApiConfigurationException`), the log lines, the OpenAPI document and the KDoc. They are read by whoever builds the API, in the language of the code.
- **Written by the application, not ours**: the message of an `HttpError`.

An honest point before choosing: `code` and `field` already let a client show its own text, and that is how most front-ends do it. Server-side localization helps when a person reads the response directly (a small internal tool, a generated client, a support team looking at a log) or when the team does not want to keep the translations in every client. The design therefore has to cost little when it is not used.

Constraints:

- The default behavior must not change: no `Accept-Language`, or a language that is not available, gives the same English as today. Existing tests and clients must not notice.
- The language depends on the request, but the rules are compiled once at startup (ADR-0002). The text must be built when the error happens.
- `Accept-Language` is controlled by the client. Parsing it must be linear and bounded.
- A public class that a user implements is a commitment: adding a message later must not break an existing implementation.

## Options

1. **An open class with one member per message** and an instance per language: `class SpanishErrorMessages : ErrorMessages()`. Typed, plural rules are ordinary code, and a user overrides only what they want to change.
2. **A map from message key to template** (`"min" to "debe ser mayor o igual que {value}"`). Easy to load from a file, but the keys become public API that nothing checks, and plurals need a template language.
3. **`ResourceBundle`** with properties files. Standard, but the plural problem is the same, the encoding and the lookup rules are a source of surprises, and it does not fit the typed style of the rest of the library.
4. **No server-side support**, and document that clients translate by `code`. The cheapest, but it leaves out the cases above and the roadmap item.

## Decision

Option 1, with these rules.

**The messages.** `kastapi-core` gets a public `open class ErrorMessages`. Every message is an `open` member with the current English text as its default, so a subclass overrides only the ones it translates, and a message added in the future does not break it. Messages with parameters are functions:

```kotlin
public open class ErrorMessages {
    public open val required: String get() = "is required"
    public open fun min(value: Long): String = "must be greater than or equal to $value"
    public open fun validationSummary(count: Int): String = ...   // plural forms live here
    // about 25 members, each documented
}
```

**The languages.** `KastApiConfig` gets two properties:

```kotlin
KastApiConfig {
    languages = mapOf("en" to ErrorMessages(), "es" to SpanishErrorMessages(), "fr" to MyFrench())
    defaultLanguage = "en"
}
```

- The default value of `languages` has English and Spanish. Spanish is built in because the maintainer can review it, and because a feature without a second language cannot be shown or tested. Other languages are added by the application.
- `defaultLanguage` must be a key of `languages`; otherwise building the configuration fails. A single language in the map is the way to customize the texts without negotiation.
- Keys are language tags in lower case (`en`, `es`, `pt-br`).

**The choice.** For each error, KastAPI reads `Accept-Language` and takes the language ranges in order of `q`. A range matches the exact tag of the map or, failing that, its primary language (`es-MX` matches `es`). `*` and a missing or unusable header give `defaultLanguage`. The header is read up to a fixed length and a fixed number of ranges, with a linear parser, because the client controls it.

**The response.** Error responses carry `Content-Language` with the chosen language and `Vary: Accept-Language`, so that a cache does not serve one language to another client. They are only added when `languages` has more than one entry.

**What changes and what does not.**

- `message` of the error and of the details is localized. `error`, `code`, `field` and `location` never are.
- The `HttpError` message is sent as written. `KastCall` gets a read-only `language` (the chosen tag) so that a handler can pick its own text.
- Startup, log and OpenAPI texts stay in English and stay in the internal `Messages`.

**Internally.** The binder, the body validator and the rules receive the `ErrorMessages` of the request, resolved once where the request enters. The rules still hold no text: `Rule.check` gets the messages as a parameter and returns the built message.

Compatibility:

- The new members are additions to the public API. `apiDump` will show them.
- Without `Accept-Language` the **body** of every response is the same as before, and the test suite that asserts the English texts passes unchanged. The **headers** are not: because the default configuration has two languages, error responses now carry `Content-Language: en` and `Vary: Accept-Language`. An application that does not want them configures a single language. This was found while implementing; the first draft of this ADR said the responses would be identical.
- `KastApiConfig` gains two properties; its builder, `equals`, `hashCode` and `toString` are extended, as they were for the `@Pattern` limits. The deprecated constructor keeps its signature.

## Consequences

- An API can answer in the language of the caller, and a team can replace any text by overriding a member.
- About 25 members become public API before 1.0. Their names and parameters are a commitment, and a new parameter on a message would be a breaking change for subclasses. The messages that need a parameter today are the ones that already have it.
- A translation is not checked by the compiler for quality, only for shape. The Spanish catalog needs a human review, and every test of it asserts the exact text.
- The guard test that keeps accented text out of the code, outside `Messages.kt`, has to allow the language catalogs and keep forbidding Spanish everywhere else.
- Plural forms are code, so each language owns its rules; there is no shared plural engine.
- Not included: translating the OpenAPI document, the startup problems or the log; reading the language from a cookie or a path prefix; and a catalog loaded from files. If the last is wanted, a small adapter over `ErrorMessages` can be added without changing it.

## Resolved questions

- Spanish is built in, reviewed by the maintainer.
- `Content-Language` and `Vary: Accept-Language` are added, only when more than one language is configured.
- `KastCall.language` exists, read-only.
