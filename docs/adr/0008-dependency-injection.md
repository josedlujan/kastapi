# ADR-0008: Route dependencies resolved with Ktor's dependency injection

- Status: Proposed
- Date: 2026-12-07

## Context

The roadmap lists "injectable dependencies (`depends`)" for 0.4, modeled on FastAPI's `Depends`. It was written when Ktor had no dependency injection. Since Ktor 3.2 it has: the `ktor-server-di` plugin ([documentation](https://ktor.io/docs/server-dependency-injection.html)), published in the same 3.6.2 release that KastAPI uses. Before choosing, I read its [source](https://repo1.maven.org/maven2/io/ktor/ktor-server-di-jvm/3.6.2/) to check what the documentation does not say:

- **Registration and resolution by type.** `dependencies { provide<UserRepository> { PostgresUsers() } }` registers it; `dependencies.resolve<UserRepository>()` or `val repo: UserRepository by dependencies` resolves it. It supports named dependencies, optional ones, asynchronous creation and a test mode that ignores conflicting declarations, so a test can override a dependency.
- **Application scope only.** A provider is created lazily **once** and cached. There is no request scope.
- **Startup validation.** A dependency that someone declared as required with `require(key)` is checked when the modules finish loading. If a provider is missing, the application fails to start and the log names the key and where it was declared.
- **Shutdown.** On stop, it closes the `AutoCloseable` instances in reverse order.
- **Cost.** It adds no transitive dependency to what KastAPI already has (`slf4j`, coroutines, `ktor-server-core`, stdlib). It uses `kotlin-reflect` to read the parameters of a constructor, a function or a class named in its configuration file; `kotlin-reflect` is not a declared dependency of the plugin.
- **Access.** `Application.dependencies` installs the plugin the first time it is used. `DependencyKey` is built from a `TypeInfo`, which the compiler captures, so a key can be created and resolved without reflection.

Without any change, a KastAPI handler can already use dependencies in two ways: capture them in a closure (`val users = UserRepository(); kastApi { get<...> { users.find() } }`) or read `call.application.dependencies`. Neither says in the signature what a route needs, and neither fails at startup when something is missing. KastAPI's promise is that the types of the handler define the contract and that mistakes show up at startup, not in production.

Constraints:

- ADR-0001: build on Ktor, do not reinvent it. A second container next to Ktor's would be two ways to do the same thing.
- ADR-0002: no reflection in the request path.
- Routes written for 0.1 to 0.3 must keep compiling and linking.
- A new dependency of `kastapi-core` needs an explicit decision.

## Options

1. **Document only.** Show the closure and `call.application.dependencies` in a guide. No API, no risk. The signature says nothing and nothing is checked at startup.
2. **Typed route dependencies over Ktor's DI.** A route declares what it needs as extra type parameters, the handler receives it, and KastAPI registers each one as required so that Ktor's startup validation covers it.
3. **A container of our own**, as FastAPI has. It could have a request scope. It duplicates the plugin that Ktor ships, and it is the biggest API to maintain.
4. **Option 2 plus a request scope of our own** (`yield`-style dependencies that are created per request and closed after it).

## Decision

Option 2. KastAPI does not ship a container: it resolves with Ktor's.

```kotlin
fun Application.module() {
    dependencies { provide<UserRepository> { PostgresUsers() } }   // Ktor's own DI

    installKastApi {
        get<UserPath, User, UserRepository>("/users/{id}") { path, users ->
            users.find(path.id) ?: throw HttpError(404, "The user does not exist")
        }
    }
}
```

Rules:

- **Declaration.** `get`, `post`, `put`, `patch` and `delete` get overloads with one, two or three dependency type parameters after the output (`get<I, O, D1>`, `get<I, O, D1, D2>`, `get<I, O, D1, D2, D3>`). The handler receives them after the input: `suspend KastCall.(I, D1, D2) -> O`. More than three is a signal to group them in one class, and the guide says so. A route with `NoInput` takes `{ _, repo -> ... }`.
- **Resolution.** By type, without a name. The compiler captures the `TypeInfo` of each dependency (inline, reified), and the non-inline code of `kastapi-core` resolves it with a map lookup on the registry. KastAPI does no reflection of its own. Because Ktor creates a provider once, resolving is waiting on a value that is already complete.
- **Startup.** Declaring a route registers each dependency with `require(key)`. If a provider is missing, Ktor's own validation stops the application with the key and the place where the route declared it. KastAPI does not repeat that check.
- **Request scope.** Not in this version. The pattern that Ktor documents covers the common case: register a factory (`provide<() -> Session> { { Session(...) } }`), declare it as the dependency and call it in the handler with `use { }`. Whether KastAPI should own request-scoped dependencies is decided with real use, not now.
- **Registering.** Applications that use `installKastApi` register in their own module with `dependencies { }`. The `kastApi(...) { }` entry point creates the server itself and gives no `Application`, so `KastApi` gets a `dependencies { }` block that registers in the same registry. Both are Ktor's `provide`.
- **Testing.** `kastTest` gets an optional `setup` that runs on the `Application` before the routes are installed, so a test overrides a dependency with Ktor's own `dependencies { provide<UserRepository> { FakeUsers() } }`. The existing signature stays as an overload.
- **Not supported, and rejected at startup with the route named:** a nullable dependency type. Named dependencies are not part of the route signature; use `call.application.dependencies` for them.
- **OpenAPI** is unchanged: what a route needs from the server is not part of the contract with the client.

Compatibility:

- The new overloads do not clash with `get<I, O>(...)`: they have another number of explicit type arguments. `KastApi.register` keeps its signature and gets an overload that carries the dependency keys, as it did for `errors`.
- `kastapi-core` gets `io.ktor:ktor-server-di` as an `implementation` dependency, which is the only new one. `ktor-server-di` is not exposed in any KastAPI signature except the receiver of `KastApi.dependencies { }`, which is Ktor's `DependencyRegistry`.
- The dependency verification file gets the hashes of that artifact.

## Consequences

- A route says what it needs in its signature, and a missing provider stops the application at startup, which is what the rest of KastAPI does.
- A KastAPI application uses the same container as any other Ktor application, so there is nothing to migrate to or from, and Ktor's documentation applies.
- The roadmap item "Koin integration as an alternative to the built-in DI" loses its premise, because there is no built-in DI. It stays as an idea: a different container would need a small adapter behind the same signatures.
- Dependencies are application singletons. A dependency that must be per request has to be injected as a factory, and the closing is the handler's. This is the biggest difference from FastAPI, and the ADR leaves it open on purpose.
- Fifteen inline functions are added (five methods, three arities). Each is one line that delegates to `register`.
- `kotlin-reflect` should not be needed for lambdas (`provide<T> { }`) and is needed for constructor references (`provide(::Foo)`), because that is how Ktor reads their parameters. The first part is to be checked (see the open questions); the guide will say what the check shows.

## Open questions

- Is a new dependency of `kastapi-core`, `io.ktor:ktor-server-di`, acceptable? Proposed answer: yes. It is from the Ktor family, it adds no transitive dependency and it is how Ktor itself offers dependency injection.
- Are three dependencies per route enough? Proposed answer: yes.
- Should `KastApi.dependencies { }` exist? Proposed answer: yes, because `kastApi(...)` gives no other way to register.
- Should `kastTest` get `setup`? Proposed answer: yes.
- Should a nullable dependency be an error? Proposed answer: yes.
- To check at implementation, before relying on it: that `provide<T> { }` works without `kotlin-reflect` on the classpath, and that `require` registered from a route is reported by the plugin's startup validation.
