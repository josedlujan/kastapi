# 2. Parameters: path, query, body, headers and cookies

The input `data class` defines where each value comes from.

## Rules

1. A property whose name appears as `{name}` in the route comes from the **path**.
2. In `GET` and `DELETE`, the remaining properties come from the **query string**.
3. A property marked with `@Header` or `@Cookie` comes from a request **header** or **cookie**, in any method (see below).
4. In `POST`, `PUT` and `PATCH`, if the input has no path properties, **the whole** input is the JSON body. If it has them, the path properties come from the URL and the rest from the body.

```kotlin
@Serializable
data class UserPath(val id: Long)

@Serializable
data class Search(
    @Min(1) @Max(100) val limit: Int = 20,
    val search: String? = null,
    val tag: List<String> = emptyList(),
)

get<UserPath, User>("/users/{id}") { path -> /* path.id */ }
get<Search, List<User>>("/users") { query -> /* ?limit=5&search=ana&tag=a&tag=b */ }
```

## Supported types in path and query

`String`, `Int`, `Long`, `Double`, `Boolean`, `enum` (by its serialized name) and, in query only, `List<T>` of those types (`?tag=a&tag=b`). A nested object in path or query is a configuration error detected at startup.

## Optional and required

- With a default value or a nullable type, the parameter is optional.
- Without a default value and not nullable, it is required: if it is missing, the response is `422` with `code: "required"`.
- Path parameters must be required: they cannot be nullable or have a default value.

## Path and body together

```kotlin
@Serializable
data class UpdateUser(val id: Long, @Length(min = 2, max = 30) val name: String)

put<UpdateUser, User>("/users/{id}") { input -> /* id from the URL, name from the JSON */ }
```

If the body also contains `id`, **the URL value wins**. In OpenAPI, the `requestBody` of these routes uses a derived component `UpdateUserBody`, without the properties that come from the URL.

## JSON body

- The body must be declared as JSON: `Content-Type: application/json` (or a structured type such as `application/problem+json`), with no `charset` or with `charset=utf-8`. Anything else, including a missing header, gets a `415 unsupported_media_type`. Text is always decoded as UTF-8.
- An empty body is treated as `{}`, whatever its `Content-Type`.
- Unknown fields are a `422` error (`unknown_field`), unless you configure `Json { ignoreUnknownKeys = true }` in `KastApiConfig.json`.
- Malformed JSON responds `400` (`malformed_json`).
- The maximum size is `KastApiConfig.maxBodyBytes` (1 MiB by default). If it is exceeded, the response is `413`.

`HEAD` requests to a `get` route are bound and validated in the same way and get the same status, without a body.

## Headers and cookies

Mark a property with `@Header` or `@Cookie` to read it from the request. It is converted and validated like a query parameter:

```kotlin
@Serializable
data class CreateOrder(
    @Header("X-Request-Id") val requestId: String,
    @Header("If-Match") val etag: String? = null,       // optional
    @Cookie("session") @Length(min = 20) val session: String,
    @Min(1) val quantity: Int,                          // from the body, as before
)

post<CreateOrder, Order>("/orders") { order -> /* order.requestId, order.session, order.quantity */ }
```

- The name is the header or cookie name. A header name is compared without regard to case; a cookie name is case-sensitive. If you leave it out (`@Header val authorization: String`) the property name is used.
- Supported types: `String`, `Int`, `Long`, `Double`, `Boolean` and enums. `List` is not supported. A nullable type or a default value makes it optional.
- In a route with a body, a header or cookie property is not read from the body, and a body key with its name is ignored.
- A missing or invalid value is a `422` with `location` `header` or `cookie` and the header or cookie name in `field`. **The error never includes the received value**, so a secret such as `Authorization` or a session cookie is not repeated in the response.
- These mistakes fail at startup, naming the route and the property: both annotations on one property, a property that is also a path parameter, a type that is not supported, a name that is not valid, two properties that read the same header or cookie, and the annotations on a property of a nested class.
- In the OpenAPI document they are parameters `in: header` and `in: cookie`, except `Accept`, `Content-Type` and `Authorization`: the OpenAPI specification says those must be ignored as parameters, so they are read but not written.

## Access to the Ktor request

The handler is an extension on `KastCall`, which exposes `call` (Ktor's `ApplicationCall`) and `header(name)`, for the headers that you do not declare in the input:

```kotlin
get<NoInput, User>("/me") { User(1, header("X-User") ?: "anonymous") }
```

## Next step

[Validation](03-validation.md).
