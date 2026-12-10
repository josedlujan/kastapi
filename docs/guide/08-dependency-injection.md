# 8. Dependencies

A handler usually needs something besides its input: a repository, a client of another service, a clock. KastAPI does not have a container of its own. It uses the dependency injection that Ktor ships (`ktor-server-di`, already part of KastAPI), and adds one thing: a route says in its signature what it needs, and a missing dependency stops the application at startup.

## Register

Register the dependencies with Ktor's `dependencies { }`, in your module or inside the KastAPI block:

```kotlin
import io.ktor.server.plugins.di.*

fun Application.module() {
    dependencies {
        provide<UserRepository> { PostgresUsers(url = "jdbc:postgresql://localhost/app") }
    }
    installKastApi { /* routes */ }
}
```

With `kastApi { }`, which starts the server for you and gives no `Application`, use the same block inside:

```kotlin
kastApi {
    dependencies { provide<UserRepository> { PostgresUsers(url = "...") } }
    get<UserPath, User, UserRepository>("/users/{id}") { path, users -> users.find(path.id) }
}
```

The order between the registration and the routes does not matter. Ktor's own documentation covers the rest: named dependencies, registering with a constructor or function reference (`provide(::PostgresUsers)`, which needs `import io.ktor.server.plugins.di.provide`), and reading values from the configuration file.

## Declare

Put the dependencies as type parameters after the output, and the handler receives them after the input:

```kotlin
get<UserPath, User, UserRepository>("/users/{id}") { path, users ->
    users.find(path.id) ?: throw HttpError(404, "The user does not exist")
}

post<NewOrder, Order, OrderRepository, PaymentGateway>("/orders") { order, orders, payments ->
    payments.charge(order.total)
    orders.save(order)
}
```

- A route can declare one, two or three dependencies. If it needs more, group them in a class and register that class.
- A route with no input uses `NoInput` and ignores the first parameter: `get<NoInput, Status, Clock>("/now") { _, clock -> ... }`.
- It works in `get`, `post`, `put`, `patch` and `delete`, and inside `group { }`.
- A dependency type cannot be nullable: the compiler rejects it.
- Dependencies are not part of the OpenAPI document: they are what the server needs, not what the client sends.

## What happens at startup

Declaring a route records the dependencies that it needs. When the application has loaded all its modules, KastAPI resolves each of them. If one cannot be resolved, the application does not start, and the error lists every problem with the route that needs it:

```
KastAPI found 3 configuration problems:
 1. GET /users: the dependency 'com.example.UserRepository' cannot be resolved: no provider is registered for it.
 2. POST /orders: the dependency 'com.example.OrderRepository' cannot be resolved: no provider is registered for it.
 3. POST /orders: the dependency 'com.example.PaymentGateway' cannot be resolved: no provider is registered for it.
```

- A provider that fails while it is created (it cannot connect to a database, for example) stops the application too, with the reason, instead of failing on the first request.
- It waits until the modules are loaded, so a provider can be registered after the routes that use it.
- The check does not depend on `validateOnStartup`.

That is the same promise as the rest of KastAPI: a mistake in the wiring shows up when you start the application, not in production.

## One instance, or a new one

Ktor creates each dependency **once** and every request shares it. They should be safe to use from several requests at the same time. When the application stops, Ktor closes the ones that are `AutoCloseable`, in the reverse order.

For something that must be new on each request, such as a database session, register a factory and declare the factory as the dependency. The handler creates the session and closes it:

```kotlin
dependencies {
    provide<() -> Session> { { Session(pool) } }
}

get<UserPath, User, () -> Session>("/users/{id}") { path, newSession ->
    newSession().use { session -> session.find(path.id) }
}
```

KastAPI does not create or close things per request for you in this version.

## Testing

Override a dependency with the same Ktor tools. In `kastTest`, `setup` runs before the routes are installed, and the test engine ignores a dependency that is declared twice, so the first one wins:

```kotlin
kastTest(
    setup = { dependencies { provide<UserRepository> { FakeUsers() } } },
    block = {
        dependencies { provide<UserRepository> { PostgresUsers(url = "...") } }   // ignored in the test
        get<UserPath, User, UserRepository>("/users/{id}") { path, users -> users.find(path.id) }
    },
) {
    val user: User = client.get("/users/1").bodyAs()
}
```

With `testApplication`, register the fake in `application { }` before `installKastApi`.

## Other ways

You do not have to use the route signature. A closure over a value works, and so does reading a dependency by name or by key with `call.application.dependencies`. Those are not checked at startup.

## Next step

[Logging and request tracing](07-logging.md), or the [reference](../reference.md).
