# 4. Errors

All errors have the same format (`application/json`):

```json
{
  "status": 422,
  "error": "validation_error",
  "message": "The request has 2 validation errors",
  "details": [
    { "location": "body", "field": "age", "code": "min", "message": "must be greater than or equal to 18", "value": 15 }
  ]
}
```

`details` only appears in validation errors. `location` is `path`, `query`, `header`, `cookie` or `body`. For `header` and `cookie` the `value` is never included, so a secret is not repeated in the response.

## Error table

| Case | Status | `error` |
| --- | --- | --- |
| Malformed JSON | 400 | `malformed_json` |
| Missing field, wrong type, unknown field or a failed annotation | 422 | `validation_error` |
| Body larger than `maxBodyBytes` | 413 | `payload_too_large` |
| Body that is not JSON in UTF-8 (wrong or missing `Content-Type`, or another `charset`) | 415 | `unsupported_media_type` |
| The route does not exist | 404 | `not_found` |
| Method not allowed on an existing route | 405 | `method_not_allowed`, with an `Allow` header |
| `throw HttpError(...)` in a handler | the given one | `http_error` |
| Unhandled exception | 500 | `internal_error` |

## Responding with an error from a handler

```kotlin
get<UserPath, User>("/users/{id}") { path ->
    users[path.id] ?: throw HttpError(404, "User ${path.id} does not exist")
}
```

`HttpError(status, message)` accepts a status between 400 and 599. The response uses the standard format with `error = "http_error"`.

## Documenting the errors of a route

KastAPI cannot know which `HttpError` a handler throws, so the OpenAPI document does not list it unless you declare it with `errors`: a map from status code to description.

```kotlin
get<UserPath, User>(
    "/users/{id}",
    errors = mapOf(404 to "The user does not exist"),
) { path ->
    users[path.id] ?: throw HttpError(404, "User ${path.id} does not exist")
}
```

The document gets a `404` response in that operation with your description and the standard error body. A client generated from it knows that the call can answer `404`.

- It is documentation only. KastAPI does not check that the handler throws that error, and it does not stop it from throwing another one.
- Each status must be between 400 and 599, and it cannot be one that KastAPI already documents for the route: `400`, `413` and `415` on a route with a body, `422` on a route with input, and `500` on every route. Installing fails with `KastApiConfigurationException`, which names the route, even with `validateOnStartup = false`.
- `errors` is available in `get`, `post`, `put`, `patch` and `delete`. There is no way yet to declare errors for a whole group of routes.

## Unexpected errors

An unhandled exception responds `500` with a generic message: the body does **not** include the exception or the stack trace. The exception is logged on the server, together with the method and the path.

KastAPI does not ship a logging implementation. Without one on the classpath, the log entry is not written anywhere. Add one, for example (the [logging guide](07-logging.md) shows what else KastAPI logs and how to log every request):

```kotlin
runtimeOnly("ch.qos.logback:logback-classic:1.6.8")
```

## Content type

Routes that read a body only accept JSON in UTF-8. Send `Content-Type: application/json` (the `charset` is optional and can only be `utf-8`):

```bash
curl -X POST localhost:8080/users -H 'Content-Type: application/json' -d '{"email": "a@b.co", "age": 20}'
```

`curl -d` on its own sends `application/x-www-form-urlencoded`, and that gets a `415`. The type is checked before the body is read, so a large body with the wrong type is rejected cheaply.

## Body size

```kotlin
kastApi(config = KastApiConfig { maxBodyBytes = 64 * 1024 }) { /* ... */ }
```

The limit counts bytes and applies with or without `Content-Length`. A non-positive value throws `IllegalArgumentException`.

## Your own `StatusPages`

If your application already installed `StatusPages`, KastAPI does not install its own and respects your handlers. Install it **before** `installKastApi`: if you do it afterwards, Ktor throws `DuplicatePluginException`.

## Methods, `Allow` and `HEAD`

A request with a method that the path does not accept gets a `405` with an `Allow` header listing what is accepted:

```
DELETE /users            ->  405, Allow: GET, HEAD, POST
PUT    /users/5          ->  405, Allow: GET, HEAD, DELETE
```

Every `get` route also answers `HEAD`: same validation, status and headers (including `Content-Length`), and no body. It is useful for health checks and for clients that only need to know whether a resource exists. `OPTIONS` is not answered automatically; it gets a `405` with `Allow`. To handle `OPTIONS`, for example for CORS, install the Ktor plugin you need.

The `Allow` header only covers KastAPI routes. A `405` produced by a route declared with plain Ktor does not carry it.

## Messages in other languages

The `message` of an error and the `message` of each detail follow the `Accept-Language` header of the request. English and Spanish come built in:

```bash
curl -X POST localhost:8080/users -H 'Content-Type: application/json' -H 'Accept-Language: es' -d '{"email":"x","age":5}'
```

```json
{
  "status": 422,
  "error": "validation_error",
  "message": "La solicitud tiene 2 errores de validación",
  "details": [
    { "location": "body", "field": "email", "code": "email", "message": "debe ser una dirección de correo electrónico válida", "value": "x" },
    { "location": "body", "field": "age", "code": "min", "message": "debe ser mayor o igual que 18", "value": 5 }
  ]
}
```

- `error`, `code`, `field` and `location` are never translated, because clients rely on them. Use them if your front-end shows its own texts.
- Without the header, or with a language that is not available, the answer is in `defaultLanguage` (English). `es-MX` matches `es`, and the quality values (`es;q=0.9,en;q=0.5`) are respected.
- The error responses say which language they use (`Content-Language`) and that it depends on the request (`Vary: Accept-Language`), so that a cache does not mix languages. They are only added when more than one language is configured.
- Not translated: the message of an `HttpError` (it is yours), the OpenAPI document, the startup problems and the log.

To add a language, or to change some texts, extend `ErrorMessages`. Every text has an English default, so you only override the ones you change:

```kotlin
class Portuguese : ErrorMessages() {
    override val required: String get() = "é obrigatório"
    override fun min(value: Long): String = "deve ser maior ou igual a $value"
}

kastApi(config = KastApiConfig {
    languages = mapOf("en" to ErrorMessages(), "pt" to Portuguese())
}) { /* ... */ }
```

With a single language in the map, the same class changes the texts of the API without any negotiation. A handler can write its own `HttpError` in the language of the request with `language`:

```kotlin
get<UserPath, User>("/users/{id}") { path ->
    users[path.id] ?: throw HttpError(404, if (language == "es") "El usuario no existe" else "The user does not exist")
}
```

## Next step

[OpenAPI and Swagger UI](05-openapi.md).
