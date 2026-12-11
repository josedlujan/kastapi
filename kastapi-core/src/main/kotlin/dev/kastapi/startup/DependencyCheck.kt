package dev.kastapi.startup

import dev.kastapi.KastApiConfigurationException
import dev.kastapi.errors.Messages
import io.ktor.server.application.Application
import io.ktor.server.application.ApplicationModulesLoaded
import io.ktor.server.plugins.di.DependencyKey
import io.ktor.server.plugins.di.MissingDependencyException
import io.ktor.server.plugins.di.dependencies
import io.ktor.server.plugins.di.getBlocking
import io.ktor.util.AttributeKey

/**
 * Checks, when the application has loaded all its modules, that every dependency that a route declared can be
 * resolved, and stops the application if it cannot (ADR-0008).
 *
 * It waits for the end of the module loading because a provider may be registered after the route that needs it. It
 * reports every problem together, with the route that needs the dependency, like the rest of the startup validation.
 * The check is KastAPI's own and Ktor's container is not asked to require anything: Ktor's report names the missing
 * dependency but not the route, because it shows the code that started the application.
 */
internal class DependencyCheck private constructor(
    private val application: Application,
) {
    /** For each dependency, the routes that declared it, in the order of declaration. */
    private val routesByKey = LinkedHashMap<DependencyKey, MutableList<String>>()

    /** Registers that [route] (`METHOD /path`) needs each of [keys]. */
    fun needs(
        route: String,
        keys: List<DependencyKey>,
    ) {
        keys.forEach { routesByKey.getOrPut(it) { mutableListOf() } += route }
    }

    private fun verify() {
        val registry = application.dependencies
        val problems = mutableListOf<String>()
        for ((key, routes) in routesByKey) {
            try {
                registry.getBlocking<Any?>(key)
            } catch (e: Exception) {
                val reason =
                    if (e is MissingDependencyException) {
                        Messages.NO_PROVIDER
                    } else {
                        e.message
                            ?: e::class.simpleName
                    }
                routes.forEach {
                    problems += "$it: ${Messages.dependencyNotResolved(
                        key.toString(),
                        reason.orEmpty(),
                    )}"
                }
            }
        }
        if (problems.isNotEmpty()) throw KastApiConfigurationException(Messages.configurationProblems(problems))
    }

    internal companion object {
        private val AttributeKeyOfCheck = AttributeKey<DependencyCheck>("KastApiDependencyCheck")

        /** The check of [application]; the first call creates it and arranges for it to run. */
        fun of(application: Application): DependencyCheck =
            application.attributes.computeIfAbsent(AttributeKeyOfCheck) {
                DependencyCheck(application).also { check ->
                    application.monitor.subscribe(ApplicationModulesLoaded) { check.verify() }
                }
            }
    }
}
