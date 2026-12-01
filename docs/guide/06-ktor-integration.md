# 6. Integrating with Ktor and testing

## Using KastAPI inside a Ktor application

`kastApi(...)` starts its own server. If you already have a Ktor application, use `installKastApi`:

```kotlin
fun Application.module() {
    install(StatusPages) { /* your handlers */ }

    routing {
        get("/ping") { call.respondText("pong") }
    }

    val config =
        KastApiConfig {
            docsPath = "/api/docs"
            openApiPath = "/api/openapi.json"
        }
    installKastApi(config) {
        get<NoInput, Health>("/health") { Health("ok") }
    }
}
```

`kastApi(...)` is just a Netty server that calls `installKastApi`, so they behave the same. You can mix Ktor and KastAPI routes, and install other plugins (CORS, authentication, etc.) directly with Ktor.

Rules:

- If you already installed `StatusPages`, KastAPI does not install its own (see [Errors](04-errors.md)). Do it before `installKastApi`.
- Inside the handler, `call` is Ktor's `ApplicationCall`.

## Testing with `kastTest`

Add the test module:

```kotlin
testImplementation("dev.kastapi:kastapi-test:0.2.1")
testImplementation(kotlin("test"))
```

`kastTest` starts your API in memory (no ports are opened) and gives you an HTTP client already configured for JSON:

```kotlin
import dev.kastapi.test.kastTest
import io.ktor.client.request.get
import io.ktor.http.HttpStatusCode
import kotlin.test.Test
import kotlin.test.assertEquals

class HealthTest {
    @Test
    fun `health responds ok`() =
        kastTest({
            get<NoInput, Health>("/health") { Health("ok") }
        }) {
            val response = client.get("/health")
            assertEquals(HttpStatusCode.OK, response.status)
            assertEquals(Health("ok"), response.bodyAs<Health>())
        }
}
```

- The first block declares the routes, just like in `kastApi { }`.
- The second one is the test. Its receiver exposes `client` and `bodyAs<T>()`.
- To test with another configuration, install your real application with `testApplication { application { module() } }`.

## What 0.x does not include

Dependency injection, authentication, response headers and `Set-Cookie`, forms and files, WebSockets, client generation and API versioning. They are in the [roadmap](../ROADMAP.md).

## Next step

[Logging and request tracing](07-logging.md): what KastAPI logs, and how to log every request and follow it with an id.
