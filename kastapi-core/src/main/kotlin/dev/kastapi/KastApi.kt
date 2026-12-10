package dev.kastapi

import dev.kastapi.docs.mountDocumentation
import dev.kastapi.docs.reservedPaths
import dev.kastapi.errors.installErrorPages
import dev.kastapi.routing.mountRoutes
import dev.kastapi.startup.DependencyCheck
import dev.kastapi.startup.RouteDraft
import dev.kastapi.startup.planRoutes
import dev.kastapi.validation.PatternLimits
import io.ktor.http.HttpMethod
import io.ktor.server.application.Application
import io.ktor.server.engine.embeddedServer
import io.ktor.server.netty.Netty
import io.ktor.server.plugins.di.DependencyKey
import io.ktor.server.plugins.di.DependencyRegistry
import io.ktor.server.plugins.di.dependencies
import io.ktor.util.reflect.TypeInfo
import kotlinx.serialization.KSerializer
import kotlinx.serialization.serializer

/**
 * Starts a Ktor (Netty) server with the routes declared in [block] and blocks until it stops.
 *
 * Internally it calls [installKastApi].
 *
 * @param port listening port.
 * @param host network interface.
 * @param config KastAPI configuration.
 * @param block route declarations.
 */
public fun kastApi(
    port: Int = 8080,
    host: String = "0.0.0.0",
    config: KastApiConfig = KastApiConfig(),
    block: KastApi.() -> Unit,
) {
    embeddedServer(Netty, port = port, host = host) {
        installKastApi(config, block)
    }.start(wait = true)
}

/**
 * Installs KastAPI into an existing Ktor application.
 *
 * @param config KastAPI configuration.
 * @param block route declarations.
 */
public fun Application.installKastApi(
    config: KastApiConfig = KastApiConfig(),
    block: KastApi.() -> Unit,
) {
    val drafts = mutableListOf<RouteDraft>()
    val metadata = ApiMetadata()
    KastApi(this, drafts, metadata, prefix = "", inheritedTags = emptyList()).block()
    val routes =
        planRoutes(
            drafts,
            config.validateOnStartup,
            reservedPaths(config),
            PatternLimits(config.maxPatternInputLength, config.patternTimeoutMillis),
        )
    installErrorPages(config.json, routes, config.catalog)
    mountRoutes(routes, config)
    mountDocumentation(routes, metadata, config)
}

/**
 * Receiver of the route declaration block. See [get], [post], [put], [patch] and [delete].
 */
public class KastApi internal constructor(
    private val application: Application,
    private val routes: MutableList<RouteDraft>,
    private val metadata: ApiMetadata,
    private val prefix: String,
    private val inheritedTags: List<String>,
) {
    /**
     * Defines the `info` block of the OpenAPI documentation. If called several times, the last call wins.
     *
     * @param title API title.
     * @param version API version.
     * @param description optional description.
     */
    public fun info(
        title: String = ApiMetadata.DEFAULT_TITLE,
        version: String = ApiMetadata.DEFAULT_VERSION,
        description: String? = null,
    ) {
        metadata.title = title
        metadata.version = version
        metadata.description = description
    }

    /**
     * Groups routes under a common prefix.
     *
     * @param prefix prefix prepended to the path of each declaration in the group.
     * @param tags tags inherited by the group's routes.
     * @param block route declarations of the group.
     */
    public fun group(
        prefix: String,
        tags: List<String> = emptyList(),
        block: KastApi.() -> Unit,
    ) {
        KastApi(application, routes, metadata, this.prefix.trimEnd('/') + prefix, inheritedTags + tags).block()
    }

    /**
     * Registers dependencies in the application's container, which is Ktor's dependency injection. It is the same as
     * `dependencies { }` in the application module, for applications that start with [kastApi] and have no module.
     *
     * ```kotlin
     * kastApi {
     *     dependencies { provide<UserRepository> { PostgresUsers() } }
     *     get<UserPath, User, UserRepository>("/users/{id}") { path, users -> users.find(path.id) }
     * }
     * ```
     *
     * The order between this block and the routes that use the dependency does not matter.
     */
    public fun dependencies(action: DependencyRegistry.() -> Unit) {
        application.dependencies.action()
    }

    /**
     * Registers a route without declared errors.
     *
     * Kept only so that code compiled against 0.1 and 0.2, which inlined a call to this signature, still links.
     */
    @PublishedApi
    @Suppress("LongParameterList")
    internal fun <I : Any, O> register(
        method: HttpMethod,
        path: String,
        summary: String?,
        description: String?,
        tags: List<String>,
        status: Int,
        inputSerializer: KSerializer<I>,
        outputSerializer: KSerializer<O>,
        handler: suspend KastCall.(I) -> O,
    ): Unit =
        register(
            method,
            path,
            summary,
            description,
            tags,
            status,
            emptyMap(),
            inputSerializer,
            outputSerializer,
            handler,
        )

    /** Registers a route. Only the DSL's `inline` functions use it. */
    @PublishedApi
    @Suppress("LongParameterList", "UNCHECKED_CAST")
    internal fun <I : Any, O> register(
        method: HttpMethod,
        path: String,
        summary: String?,
        description: String?,
        tags: List<String>,
        status: Int,
        errors: Map<Int, String>,
        inputSerializer: KSerializer<I>,
        outputSerializer: KSerializer<O>,
        handler: suspend KastCall.(I) -> O,
    ): Unit =
        add(
            method,
            path,
            summary,
            description,
            tags,
            status,
            errors,
            inputSerializer,
            outputSerializer,
        ) { call, input ->
            call.handler(input as I)
        }

    /**
     * Registers a route that needs dependencies. Only the DSL's `inline` functions use it.
     *
     * The routes that need each dependency are kept in a [DependencyCheck], which stops the application at startup if a
     * provider is missing or fails. At each request the dependencies are taken from the container, where a provider has
     * already run once.
     */
    @PublishedApi
    @Suppress("LongParameterList", "UNCHECKED_CAST")
    internal fun <I : Any, O> registerWithDependencies(
        method: HttpMethod,
        path: String,
        summary: String?,
        description: String?,
        tags: List<String>,
        status: Int,
        errors: Map<Int, String>,
        inputSerializer: KSerializer<I>,
        outputSerializer: KSerializer<O>,
        dependencies: List<TypeInfo>,
        handler: suspend KastCall.(I, List<Any?>) -> O,
    ) {
        // The container is installed here, and only here: an application without dependency routes never has it.
        val registry = application.dependencies
        val keys = dependencies.map { DependencyKey(it) }
        DependencyCheck.of(application).needs("${method.value} ${prefix.trimEnd('/') + path}", keys)
        add(
            method,
            path,
            summary,
            description,
            tags,
            status,
            errors,
            inputSerializer,
            outputSerializer,
        ) { call, input ->
            val values = keys.map { registry.getDeferred<Any?>(it).await() }
            call.handler(input as I, values)
        }
    }

    @Suppress("LongParameterList", "UNCHECKED_CAST")
    private fun <I : Any, O> add(
        method: HttpMethod,
        path: String,
        summary: String?,
        description: String?,
        tags: List<String>,
        status: Int,
        errors: Map<Int, String>,
        inputSerializer: KSerializer<I>,
        outputSerializer: KSerializer<O>,
        handler: suspend (KastCall, Any?) -> Any?,
    ) {
        val fullPath = prefix.trimEnd('/') + path
        routes +=
            RouteDraft(
                method = method,
                path = fullPath,
                summary = summary,
                description = description,
                tags = inheritedTags + tags,
                status = status,
                errors = errors,
                inputSerializer = inputSerializer,
                outputSerializer = outputSerializer,
                emptyResponse = outputSerializer.descriptor.serialName == serializer<Unit>().descriptor.serialName,
                handler = handler,
                encode = { json, value -> json.encodeToString(outputSerializer, value as O) },
            )
    }
}

/**
 * Declares a `GET` route.
 *
 * @param I input model; use [NoInput] if the route receives no data.
 * @param O output model; `Unit` responds without a body.
 * @param path route, relative to the group if it is inside one.
 * @param summary summary for the documentation.
 * @param description description for the documentation.
 * @param tags tags for the documentation.
 * @param status success response code.
 * @param errors errors that the handler can send with [HttpError], as status code (400 to 599) and description. They are
 * documented in OpenAPI; KastAPI does not check that the handler sends them. A status that KastAPI already documents
 * for the route (for example 422 on a route with input) is a configuration error.
 * @param handler suspending function that serves the request.
 */
public inline fun <reified I : Any, reified O> KastApi.get(
    path: String,
    summary: String? = null,
    description: String? = null,
    tags: List<String> = emptyList(),
    status: Int = 200,
    errors: Map<Int, String> = emptyMap(),
    noinline handler: suspend KastCall.(I) -> O,
) {
    register(
        HttpMethod.Get,
        path,
        summary,
        description,
        tags,
        status,
        errors,
        serializer<I>(),
        serializer<O>(),
        handler,
    )
}

/**
 * Declares a `POST` route. The default [status] is 201.
 *
 * See [get] for the meaning of the parameters.
 */
public inline fun <reified I : Any, reified O> KastApi.post(
    path: String,
    summary: String? = null,
    description: String? = null,
    tags: List<String> = emptyList(),
    status: Int = 201,
    errors: Map<Int, String> = emptyMap(),
    noinline handler: suspend KastCall.(I) -> O,
) {
    register(
        HttpMethod.Post,
        path,
        summary,
        description,
        tags,
        status,
        errors,
        serializer<I>(),
        serializer<O>(),
        handler,
    )
}

/**
 * Declares a `PUT` route.
 *
 * See [get] for the meaning of the parameters.
 */
public inline fun <reified I : Any, reified O> KastApi.put(
    path: String,
    summary: String? = null,
    description: String? = null,
    tags: List<String> = emptyList(),
    status: Int = 200,
    errors: Map<Int, String> = emptyMap(),
    noinline handler: suspend KastCall.(I) -> O,
) {
    register(
        HttpMethod.Put,
        path,
        summary,
        description,
        tags,
        status,
        errors,
        serializer<I>(),
        serializer<O>(),
        handler,
    )
}

/**
 * Declares a `PATCH` route.
 *
 * See [get] for the meaning of the parameters.
 */
public inline fun <reified I : Any, reified O> KastApi.patch(
    path: String,
    summary: String? = null,
    description: String? = null,
    tags: List<String> = emptyList(),
    status: Int = 200,
    errors: Map<Int, String> = emptyMap(),
    noinline handler: suspend KastCall.(I) -> O,
) {
    register(
        HttpMethod.Patch,
        path,
        summary,
        description,
        tags,
        status,
        errors,
        serializer<I>(),
        serializer<O>(),
        handler,
    )
}

/**
 * Declares a `DELETE` route.
 *
 * See [get] for the meaning of the parameters.
 */
public inline fun <reified I : Any, reified O> KastApi.delete(
    path: String,
    summary: String? = null,
    description: String? = null,
    tags: List<String> = emptyList(),
    status: Int = 200,
    errors: Map<Int, String> = emptyMap(),
    noinline handler: suspend KastCall.(I) -> O,
) {
    register(
        HttpMethod.Delete,
        path,
        summary,
        description,
        tags,
        status,
        errors,
        serializer<I>(),
        serializer<O>(),
        handler,
    )
}
