package dev.kastapi

import io.ktor.http.HttpMethod
import io.ktor.util.reflect.typeInfo
import kotlinx.serialization.serializer

// Route functions that declare the dependencies they need (ADR-0008). Each one is a one-line call to
// `KastApi.registerWithDependencies`. A route needing more than three dependencies should group them in a class.

/**
 * Declares a `GET` route that needs dependencies from Ktor's dependency injection.
 *
 * The type parameters after the output are the dependencies, and the handler receives them after the input:
 *
 * ```kotlin
 * get<UserPath, User, UserRepository>("/users/{id}") { path, users ->
 *     users.find(path.id) ?: throw HttpError(404, "The user does not exist")
 * }
 * ```
 *
 * Each dependency is registered as required when the route is declared, so that a missing provider stops the
 * application at startup. They are application singletons: Ktor creates a provider once. For something that must
 * be created per request, register a factory (`() -> Session`) and declare that as the dependency.
 *
 * There are overloads with one, two and three dependencies; the rest of the parameters are the ones of the route
 * functions without dependencies, see [get].
 *
 * @param I input model; use [NoInput] if the route receives no data (the handler then ignores its first parameter).
 * @param O output model; `Unit` responds without a body.
 * @param D1 the first dependency, registered with `dependencies { provide<D1> { ... } }`.
 * @param handler suspending function that serves the request, with the input and the dependencies.
 */
public inline fun <reified I : Any, reified O, reified D1 : Any> KastApi.get(
    path: String,
    summary: String? = null,
    description: String? = null,
    tags: List<String> = emptyList(),
    status: Int = 200,
    errors: Map<Int, String> = emptyMap(),
    noinline handler: suspend KastCall.(I, D1) -> O,
) {
    registerWithDependencies(
        HttpMethod.Get,
        path,
        summary,
        description,
        tags,
        status,
        errors,
        serializer<I>(),
        serializer<O>(),
        listOf(typeInfo<D1>()),
    ) { input, values -> handler(input, values[0] as D1) }
}

/** Declares a `GET` route with 2 dependencies; see the one with a single dependency. */
public inline fun <reified I : Any, reified O, reified D1 : Any, reified D2 : Any> KastApi.get(
    path: String,
    summary: String? = null,
    description: String? = null,
    tags: List<String> = emptyList(),
    status: Int = 200,
    errors: Map<Int, String> = emptyMap(),
    noinline handler: suspend KastCall.(I, D1, D2) -> O,
) {
    registerWithDependencies(
        HttpMethod.Get,
        path,
        summary,
        description,
        tags,
        status,
        errors,
        serializer<I>(),
        serializer<O>(),
        listOf(typeInfo<D1>(), typeInfo<D2>()),
    ) { input, values -> handler(input, values[0] as D1, values[1] as D2) }
}

/** Declares a `GET` route with 3 dependencies; see the one with a single dependency. */
public inline fun <reified I : Any, reified O, reified D1 : Any, reified D2 : Any, reified D3 : Any> KastApi.get(
    path: String,
    summary: String? = null,
    description: String? = null,
    tags: List<String> = emptyList(),
    status: Int = 200,
    errors: Map<Int, String> = emptyMap(),
    noinline handler: suspend KastCall.(I, D1, D2, D3) -> O,
) {
    registerWithDependencies(
        HttpMethod.Get,
        path,
        summary,
        description,
        tags,
        status,
        errors,
        serializer<I>(),
        serializer<O>(),
        listOf(typeInfo<D1>(), typeInfo<D2>(), typeInfo<D3>()),
    ) { input, values -> handler(input, values[0] as D1, values[1] as D2, values[2] as D3) }
}

/** Declares a `POST` route with one dependency. See [post] with dependencies. */
public inline fun <reified I : Any, reified O, reified D1 : Any> KastApi.post(
    path: String,
    summary: String? = null,
    description: String? = null,
    tags: List<String> = emptyList(),
    status: Int = 201,
    errors: Map<Int, String> = emptyMap(),
    noinline handler: suspend KastCall.(I, D1) -> O,
) {
    registerWithDependencies(
        HttpMethod.Post,
        path,
        summary,
        description,
        tags,
        status,
        errors,
        serializer<I>(),
        serializer<O>(),
        listOf(typeInfo<D1>()),
    ) { input, values -> handler(input, values[0] as D1) }
}

/** Declares a `POST` route with 2 dependencies. See [post] with dependencies. */
public inline fun <reified I : Any, reified O, reified D1 : Any, reified D2 : Any> KastApi.post(
    path: String,
    summary: String? = null,
    description: String? = null,
    tags: List<String> = emptyList(),
    status: Int = 201,
    errors: Map<Int, String> = emptyMap(),
    noinline handler: suspend KastCall.(I, D1, D2) -> O,
) {
    registerWithDependencies(
        HttpMethod.Post,
        path,
        summary,
        description,
        tags,
        status,
        errors,
        serializer<I>(),
        serializer<O>(),
        listOf(typeInfo<D1>(), typeInfo<D2>()),
    ) { input, values -> handler(input, values[0] as D1, values[1] as D2) }
}

/** Declares a `POST` route with 3 dependencies. See [post] with dependencies. */
public inline fun <reified I : Any, reified O, reified D1 : Any, reified D2 : Any, reified D3 : Any> KastApi.post(
    path: String,
    summary: String? = null,
    description: String? = null,
    tags: List<String> = emptyList(),
    status: Int = 201,
    errors: Map<Int, String> = emptyMap(),
    noinline handler: suspend KastCall.(I, D1, D2, D3) -> O,
) {
    registerWithDependencies(
        HttpMethod.Post,
        path,
        summary,
        description,
        tags,
        status,
        errors,
        serializer<I>(),
        serializer<O>(),
        listOf(typeInfo<D1>(), typeInfo<D2>(), typeInfo<D3>()),
    ) { input, values -> handler(input, values[0] as D1, values[1] as D2, values[2] as D3) }
}

/** Declares a `PUT` route with one dependency. See [put] with dependencies. */
public inline fun <reified I : Any, reified O, reified D1 : Any> KastApi.put(
    path: String,
    summary: String? = null,
    description: String? = null,
    tags: List<String> = emptyList(),
    status: Int = 200,
    errors: Map<Int, String> = emptyMap(),
    noinline handler: suspend KastCall.(I, D1) -> O,
) {
    registerWithDependencies(
        HttpMethod.Put,
        path,
        summary,
        description,
        tags,
        status,
        errors,
        serializer<I>(),
        serializer<O>(),
        listOf(typeInfo<D1>()),
    ) { input, values -> handler(input, values[0] as D1) }
}

/** Declares a `PUT` route with 2 dependencies. See [put] with dependencies. */
public inline fun <reified I : Any, reified O, reified D1 : Any, reified D2 : Any> KastApi.put(
    path: String,
    summary: String? = null,
    description: String? = null,
    tags: List<String> = emptyList(),
    status: Int = 200,
    errors: Map<Int, String> = emptyMap(),
    noinline handler: suspend KastCall.(I, D1, D2) -> O,
) {
    registerWithDependencies(
        HttpMethod.Put,
        path,
        summary,
        description,
        tags,
        status,
        errors,
        serializer<I>(),
        serializer<O>(),
        listOf(typeInfo<D1>(), typeInfo<D2>()),
    ) { input, values -> handler(input, values[0] as D1, values[1] as D2) }
}

/** Declares a `PUT` route with 3 dependencies. See [put] with dependencies. */
public inline fun <reified I : Any, reified O, reified D1 : Any, reified D2 : Any, reified D3 : Any> KastApi.put(
    path: String,
    summary: String? = null,
    description: String? = null,
    tags: List<String> = emptyList(),
    status: Int = 200,
    errors: Map<Int, String> = emptyMap(),
    noinline handler: suspend KastCall.(I, D1, D2, D3) -> O,
) {
    registerWithDependencies(
        HttpMethod.Put,
        path,
        summary,
        description,
        tags,
        status,
        errors,
        serializer<I>(),
        serializer<O>(),
        listOf(typeInfo<D1>(), typeInfo<D2>(), typeInfo<D3>()),
    ) { input, values -> handler(input, values[0] as D1, values[1] as D2, values[2] as D3) }
}

/** Declares a `PATCH` route with one dependency. See [patch] with dependencies. */
public inline fun <reified I : Any, reified O, reified D1 : Any> KastApi.patch(
    path: String,
    summary: String? = null,
    description: String? = null,
    tags: List<String> = emptyList(),
    status: Int = 200,
    errors: Map<Int, String> = emptyMap(),
    noinline handler: suspend KastCall.(I, D1) -> O,
) {
    registerWithDependencies(
        HttpMethod.Patch,
        path,
        summary,
        description,
        tags,
        status,
        errors,
        serializer<I>(),
        serializer<O>(),
        listOf(typeInfo<D1>()),
    ) { input, values -> handler(input, values[0] as D1) }
}

/** Declares a `PATCH` route with 2 dependencies. See [patch] with dependencies. */
public inline fun <reified I : Any, reified O, reified D1 : Any, reified D2 : Any> KastApi.patch(
    path: String,
    summary: String? = null,
    description: String? = null,
    tags: List<String> = emptyList(),
    status: Int = 200,
    errors: Map<Int, String> = emptyMap(),
    noinline handler: suspend KastCall.(I, D1, D2) -> O,
) {
    registerWithDependencies(
        HttpMethod.Patch,
        path,
        summary,
        description,
        tags,
        status,
        errors,
        serializer<I>(),
        serializer<O>(),
        listOf(typeInfo<D1>(), typeInfo<D2>()),
    ) { input, values -> handler(input, values[0] as D1, values[1] as D2) }
}

/** Declares a `PATCH` route with 3 dependencies. See [patch] with dependencies. */
public inline fun <reified I : Any, reified O, reified D1 : Any, reified D2 : Any, reified D3 : Any> KastApi.patch(
    path: String,
    summary: String? = null,
    description: String? = null,
    tags: List<String> = emptyList(),
    status: Int = 200,
    errors: Map<Int, String> = emptyMap(),
    noinline handler: suspend KastCall.(I, D1, D2, D3) -> O,
) {
    registerWithDependencies(
        HttpMethod.Patch,
        path,
        summary,
        description,
        tags,
        status,
        errors,
        serializer<I>(),
        serializer<O>(),
        listOf(typeInfo<D1>(), typeInfo<D2>(), typeInfo<D3>()),
    ) { input, values -> handler(input, values[0] as D1, values[1] as D2, values[2] as D3) }
}

/** Declares a `DELETE` route with one dependency. See [delete] with dependencies. */
public inline fun <reified I : Any, reified O, reified D1 : Any> KastApi.delete(
    path: String,
    summary: String? = null,
    description: String? = null,
    tags: List<String> = emptyList(),
    status: Int = 200,
    errors: Map<Int, String> = emptyMap(),
    noinline handler: suspend KastCall.(I, D1) -> O,
) {
    registerWithDependencies(
        HttpMethod.Delete,
        path,
        summary,
        description,
        tags,
        status,
        errors,
        serializer<I>(),
        serializer<O>(),
        listOf(typeInfo<D1>()),
    ) { input, values -> handler(input, values[0] as D1) }
}

/** Declares a `DELETE` route with 2 dependencies. See [delete] with dependencies. */
public inline fun <reified I : Any, reified O, reified D1 : Any, reified D2 : Any> KastApi.delete(
    path: String,
    summary: String? = null,
    description: String? = null,
    tags: List<String> = emptyList(),
    status: Int = 200,
    errors: Map<Int, String> = emptyMap(),
    noinline handler: suspend KastCall.(I, D1, D2) -> O,
) {
    registerWithDependencies(
        HttpMethod.Delete,
        path,
        summary,
        description,
        tags,
        status,
        errors,
        serializer<I>(),
        serializer<O>(),
        listOf(typeInfo<D1>(), typeInfo<D2>()),
    ) { input, values -> handler(input, values[0] as D1, values[1] as D2) }
}

/** Declares a `DELETE` route with 3 dependencies. See [delete] with dependencies. */
public inline fun <reified I : Any, reified O, reified D1 : Any, reified D2 : Any, reified D3 : Any> KastApi.delete(
    path: String,
    summary: String? = null,
    description: String? = null,
    tags: List<String> = emptyList(),
    status: Int = 200,
    errors: Map<Int, String> = emptyMap(),
    noinline handler: suspend KastCall.(I, D1, D2, D3) -> O,
) {
    registerWithDependencies(
        HttpMethod.Delete,
        path,
        summary,
        description,
        tags,
        status,
        errors,
        serializer<I>(),
        serializer<O>(),
        listOf(typeInfo<D1>(), typeInfo<D2>(), typeInfo<D3>()),
    ) { input, values -> handler(input, values[0] as D1, values[1] as D2, values[2] as D3) }
}
