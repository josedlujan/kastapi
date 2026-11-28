package dev.kastapi

import io.ktor.client.request.get
import io.ktor.server.testing.testApplication
import kotlinx.serialization.Serializable
import kotlin.test.Test
import kotlin.test.assertTrue

@Serializable
data class RvPath(
    val id: Int,
)

@Serializable
data class RvBody(
    val name: String,
)

@Serializable
data class RvOut(
    val ok: Boolean = true,
)

/** Starts an application with [block] and returns the exception that `installKastApi` throws. */
private fun startupFailure(
    config: KastApiConfig = KastApiConfig(),
    block: KastApi.() -> Unit,
): String {
    var failure: KastApiConfigurationException? = null
    testApplication {
        application {
            failure =
                try {
                    installKastApi(config, block)
                    null
                } catch (e: KastApiConfigurationException) {
                    e
                }
        }
        client.get("/")
    }
    return checkNotNull(failure) { "installKastApi did not fail" }.message.orEmpty()
}

private fun startupSucceeds(
    config: KastApiConfig = KastApiConfig(),
    block: KastApi.() -> Unit,
) {
    testApplication {
        application { installKastApi(config, block) }
        client.get("/")
    }
}

/** Declared errors are checked at startup (ADR-0005). */
class RouteErrorsValidationTest {
    private fun assertMentions(
        message: String,
        vararg fragments: String,
    ) {
        for (fragment in fragments) assertTrue(fragment in message, "expected '$fragment' in:\n$message")
    }

    @Test
    fun `a status below 400 is a configuration error that names the route`() {
        val message = startupFailure { get<RvPath, RvOut>("/users/{id}", errors = mapOf(399 to "no")) { RvOut() } }
        assertMentions(message, "GET /users/{id}", "399", "400", "599")
    }

    @Test
    fun `a status above 599 is a configuration error`() {
        val message = startupFailure { get<RvPath, RvOut>("/users/{id}", errors = mapOf(600 to "no")) { RvOut() } }
        assertMentions(message, "GET /users/{id}", "600")
    }

    @Test
    fun `the limits 400 and 599 are accepted`() {
        startupSucceeds {
            get<NoInput, RvOut>("/low", errors = mapOf(400 to "low")) { RvOut() }
            get<NoInput, RvOut>("/high", errors = mapOf(599 to "high")) { RvOut() }
        }
    }

    @Test
    fun `422 is rejected on a route with input because KastAPI documents it`() {
        val message = startupFailure { get<RvPath, RvOut>("/users/{id}", errors = mapOf(422 to "mine")) { RvOut() } }
        assertMentions(message, "GET /users/{id}", "422", "already documents")
    }

    @Test
    fun `400, 413 and 415 are rejected on a route with a body`() {
        for (status in listOf(400, 413, 415)) {
            val message = startupFailure { post<RvBody, RvOut>("/items", errors = mapOf(status to "mine")) { RvOut() } }
            assertMentions(message, "POST /items", status.toString(), "already documents")
        }
    }

    @Test
    fun `500 is rejected on every route`() {
        val message = startupFailure { get<NoInput, RvOut>("/plain", errors = mapOf(500 to "mine")) { RvOut() } }
        assertMentions(message, "GET /plain", "500", "already documents")
    }

    @Test
    fun `422 is accepted on a route without input`() {
        startupSucceeds { get<NoInput, RvOut>("/plain", errors = mapOf(422 to "mine")) { RvOut() } }
    }

    @Test
    fun `400, 413 and 415 are accepted on a route without a body`() {
        startupSucceeds {
            get<RvPath, RvOut>("/users/{id}", errors = mapOf(400 to "a", 413 to "b", 415 to "c")) { RvOut() }
        }
    }

    @Test
    fun `all the problems of all the routes are reported together`() {
        val message =
            startupFailure {
                get<RvPath, RvOut>("/a/{id}", errors = mapOf(200 to "x")) { RvOut() }
                get<RvPath, RvOut>("/b/{id}", errors = mapOf(422 to "y")) { RvOut() }
            }
        assertMentions(message, "GET /a/{id}", "200", "GET /b/{id}", "422")
    }

    @Test
    fun `the errors are checked even when validateOnStartup is off`() {
        val message =
            startupFailure(KastApiConfig { validateOnStartup = false }) {
                get<RvPath, RvOut>("/users/{id}", errors = mapOf(422 to "mine")) { RvOut() }
            }
        assertMentions(message, "GET /users/{id}", "422")
    }
}
