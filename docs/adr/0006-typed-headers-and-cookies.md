# ADR-0006: Typed headers and cookies with `@Header` and `@Cookie`

- Status: Proposed
- Date: 2026-11-28

## Context

A route's input is one `@Serializable` class. Its properties come from the path (the ones named `{like this}` in the route), from the query (in `GET` and `DELETE`) and from the JSON body (in `POST`, `PUT` and `PATCH`). Values that arrive in a header or a cookie have no place in that model. A handler can read a header by hand with `KastCall.header(name)`, but then the value has no type, no validation, no error in the standard format and no entry in the OpenAPI document. An API that reads `X-Request-Id`, `If-Match`, a tenant header or a session cookie has to bypass everything KastAPI offers.

Constraints:

- The binding plan is computed once, from the `SerialDescriptor` (ADR-0002). No reflection, so the way to mark a property must be something the descriptor exposes: annotations declared as `@SerialInfo`, as the validation annotations are (ADR-0004).
- Existing routes must keep working: a property without a marker is read exactly as today.
- Headers and cookies carry secrets (`Authorization`, session cookies). Error responses and logs must not repeat them.

## Options

1. **Annotations on the input properties**: `@Header("X-Request-Id") val requestId: String`. The input stays one class, and the same validation annotations apply.
2. **Holder classes**: `val headers: RequestHeaders` as a nested class. Groups the values, but adds a second level of binding, a new rule for what a nested class means in each method, and a more complicated schema.
3. **A third type parameter in the DSL**: `get<Input, Headers, Output>`. Changes the shape of every route function, the `inline` functions and `register`.
4. **A naming convention**: a property called `xRequestId` is the header `X-Request-Id`. It is invisible in the code, easy to get wrong and impossible to use for names such as `ETag`.

## Decision

Option 1. The `kastapi-annotations` module gets two annotations in a new package, `dev.kastapi.input`:

```kotlin
@Target(AnnotationTarget.PROPERTY) public annotation class Header(public val name: String = "")
@Target(AnnotationTarget.PROPERTY) public annotation class Cookie(public val name: String = "")
```

```kotlin
@Serializable
data class CreateOrder(
    @Header("X-Request-Id") val requestId: String,
    @Header("If-Match") val etag: String? = null,
    @Cookie("session") @Length(min = 20) val session: String,
    @Min(1) val quantity: Int,          // body (POST) or query (GET), as before
)
```

Rules:

- **Name.** `name` is the header or cookie name. If it is blank, the property name is used. Header names are case-insensitive, so `val authorization: String` matches `Authorization`. Cookie names are case-sensitive. A name that is not a valid HTTP token is a configuration problem at startup.
- **Methods.** Allowed in every method. In routes with a body, a header or cookie property is not read from the body: it is excluded from body validation and from the body schema, as path properties are today.
- **Types.** The scalar types that the query supports: `String`, `Int`, `Long`, `Double`, `Boolean` and enums, with the same conversion and the same `type` error. A nullable type or a default value makes it optional, as in the query. `List` is not supported for headers or cookies, because a repeated header and a comma-separated value mean different things. It is a configuration problem at startup.
- **Validation.** All validation annotations apply (`@Min`, `@Length`, `@Pattern`...), including the `@Pattern` limits.
- **Errors.** A missing required value, a wrong type or a failed annotation is a `422 validation_error`, like any other input problem, with `location` `header` or `cookie` and `field` the header or cookie name. **The `value` is never included** for these two locations, so a secret is not echoed in a response.
- **Misuse is a startup problem.** `@Header` and `@Cookie` on the same property, either one on a property that is also a path parameter, either one on a property of a nested class, and two properties with the same header name, all fail with `KastApiConfigurationException` that names the route and the property.
- **OpenAPI.** Each one is a parameter with `in: header` or `in: cookie`, `required` as for the query, and the schema and the validation annotations reflected as for query parameters. The OpenAPI specification says that a header parameter named `Accept`, `Content-Type` or `Authorization` must be ignored by tools, so those three are bound at run time but **not written** in the document. Authentication will describe `Authorization` with `securitySchemes`.
- `KastCall.header(name)` stays for headers that a route does not declare.

Compatibility:

- Adding two annotations to `kastapi-annotations` is a compatible change to the public API. `apiDump` will show it.
- `ParamLocation`, `ParamSpec` and `ApiParameter` are internal, so they can gain the new locations. `ApiParameter.location` is already text.
- The route functions and `register` do not change, so code compiled against 0.1 and 0.2 keeps linking.

## Consequences

- Headers and cookies get the same treatment as the rest of the input: one class, one error format, one document.
- A route that needs a header value is checked at startup and by the document, and a client generated from the document learns about it.
- `Authorization` is bound but invisible in the document until authentication is added. A missing `Authorization` gives `422`, not `401`. Auth will change this and has to decide it; this ADR does not.
- Response headers and `Set-Cookie` are not covered. Those need a different design (the handler's return value), and nobody has asked for them.
- Lists in headers and cookies, `@Header` on `NoInput` routes (they have no properties) and reading all the headers as a map are not included.
- One more concept in the input model: a property can come from four places. The reference and the parameters guide have to say so in one table.

## Open questions

- Is `dev.kastapi.input` the right package? The validation annotations are in `dev.kastapi.validation`, but these are not validation. The alternative is `dev.kastapi`, which holds `HttpError` and `NoInput`.
- Should `@Cookie` give a `422`, or a `400`? Proposed answer: `422`, as every other input problem, so a client handles one status for "the request values are wrong".
- Should the names `Cookie` and `Set-Cookie` as `@Header` names be rejected, since there is `@Cookie`? Proposed answer: no, they are legal HTTP headers; it only means the cookie header is read as a whole string.
