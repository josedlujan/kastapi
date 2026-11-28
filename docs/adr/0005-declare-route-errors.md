# ADR-0005: Declare the errors of a route with a status-to-description map

- Status: Proposed
- Date: 2026-11-28

## Context

A handler can respond with an error on purpose by throwing `HttpError(404, "...")`. Since 0.2 the OpenAPI document lists the errors that KastAPI itself sends (`400`, `413`, `415`, `422`, `500`), but not these ones: KastAPI cannot know which `HttpError` a handler throws. A client generated from the document does not learn that `GET /users/{id}` can answer `404`. It is the first limitation in `docs/STATUS.md` that comes from a missing feature and not from a trade-off.

Constraints:

- The route DSL functions (`get`, `post`...) are `public inline` with `reified` types. They are inlined into the user's code, which then calls `KastApi.register`. That function is published for this reason (`@PublishedApi`) and is part of the binary API: code compiled against 0.2 calls the current signature. `apiCheck` does not cover the inline functions themselves.
- The change must be source compatible: a route written for 0.2 compiles unchanged.
- No code analysis of the handler (no KSP before 0.4, and it would not see a `throw` inside a called function anyway).

## Options

1. **A list of status codes**: `errors = listOf(404, 409)`. The shortest to write. The description in the document can only be the standard phrase (`Not Found`), which says nothing about *why* it happens.
2. **A map of status code to description**: `errors = mapOf(404 to "The user does not exist")`. About as short as the list, and the description is the useful part of the documentation. The response body is always the standard error format.
3. **A builder block**: `errors { response(404, "...") }`. It leaves room for typed error bodies and per-error examples, but it is a new concept for something that today needs only a code and a sentence.
4. **Derive it from the handler**: not possible without analyzing the code.

## Decision

Option 2. The route functions get a new parameter, `errors: Map<Int, String> = emptyMap()`, placed before `handler`.

```kotlin
get<UserPath, User>(
    "/users/{id}",
    errors = mapOf(404 to "The user does not exist"),
) { path ->
    users[path.id] ?: throw HttpError(404, "User ${path.id} does not exist")
}
```

- Every key must be between 400 and 599, like `HttpError`. Anything else is a configuration problem at startup.
- A key that KastAPI already documents for that route (for example `422` on a route with input) is also a configuration problem at startup, with a message that names the route. Letting a route replace the standard `422` would hide the validation error that clients rely on.
- In the OpenAPI document each declared error is a response with the given description and the standard error body (`application/json`, the same schema as the errors KastAPI sends). They are written in the operation and not in `components/responses`, because the description is different on each route.
- The declaration is documentation only. KastAPI does not check that the handler throws that `HttpError`, and it does not stop a handler from throwing another one.

Binary and source compatibility:

- `register` keeps its current signature and gets an overload with `errors`. The old one calls the new one with an empty map. Code compiled against 0.1 and 0.2 keeps linking, and the `compat/binary-0.1` project covers it.
- Adding a parameter with a default before the trailing lambda does not break existing calls.
- `ApiRoute` in `kastapi-openapi` gets the errors. It is `@InternalKastApi`, so it can change.

## Consequences

- Closes the limitation in `docs/STATUS.md` about `HttpError` in OpenAPI.
- Each route repeats its errors; a shared list for all the routes of a group is not possible yet. Auth will make this more visible (`401` and `403` on every protected route), so it is the first thing to revisit then, probably as an `errors` parameter on `group` that adds to the route's own.
- The description is free text and is not checked against what the handler really does. The same is true of `summary` and `description` today.
- Typed error bodies (for example a `409` with the conflicting resource) are not possible. If they are needed, option 3 can be added later without removing the map.
- One more parameter in six functions (`get`, `post`, `put`, `patch`, `delete` and `register`), documented in the reference and in the OpenAPI and errors guides.

## Open questions

- Should `group(...)` accept `errors` in this version? Proposed answer: no, wait for a real case.
- Should the map accept `HttpStatusCode` as the key? Proposed answer: no; `Int` is what `HttpError` takes.
