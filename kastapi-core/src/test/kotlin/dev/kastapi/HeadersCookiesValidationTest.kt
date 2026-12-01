package dev.kastapi

import dev.kastapi.input.Cookie
import dev.kastapi.input.Header
import io.ktor.client.request.get
import io.ktor.server.testing.testApplication
import kotlinx.serialization.Serializable
import kotlin.test.Test
import kotlin.test.assertTrue

@Serializable
data class HvBoth(
    @Header("X-A") @Cookie("a") val a: String,
)

@Serializable
data class HvPath(
    @Header("X-Id") val id: Long,
)

@Serializable
data class HvList(
    @Header("X-Tags") val tags: List<String>,
)

@Serializable
data class HvInner(
    @Header("X-Inner") val inner: String,
)

@Serializable
data class HvNested(
    val child: HvInner,
)

@Serializable
data class HvNestedInList(
    val children: List<HvInner>,
)

@Serializable
data class HvDuplicate(
    @Header("X-Same") val first: String,
    @Header("x-same") val second: String,
)

@Serializable
data class HvDuplicateCookie(
    @Cookie("c") val first: String,
    @Cookie("c") val second: String,
)

@Serializable
data class HvBadHeader(
    @Header("Bad Header") val value: String,
)

@Serializable
data class HvBadCookie(
    @Cookie("bad;name") val value: String,
)

@Serializable
data class HvObject(
    @Header("X-Obj") val value: HvInner,
)

@Serializable
data class HvSameNameDifferentKind(
    @Header("session") val header: String,
    @Cookie("session") val cookie: String,
)

@Serializable
data class HvFine(
    @Header("X-Fine") val fine: String,
)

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

private fun startupSucceeds(block: KastApi.() -> Unit) {
    testApplication {
        application { installKastApi(block = block) }
        client.get("/")
    }
}

/** Misuse of `@Header` and `@Cookie` fails at startup and names the route and the property (ADR-0006). */
class HeadersCookiesValidationTest {
    private fun assertMentions(
        message: String,
        vararg fragments: String,
    ) {
        for (fragment in fragments) assertTrue(fragment in message, "expected '$fragment' in:\n$message")
    }

    @Test
    fun `both annotations on one property`() {
        val message = startupFailure { get<HvBoth, NoInput>("/a") { NoInput } }
        assertMentions(message, "GET /a", "a", "@Header", "@Cookie")
    }

    @Test
    fun `a path parameter cannot be read from a header`() {
        val message = startupFailure { get<HvPath, NoInput>("/items/{id}") { NoInput } }
        assertMentions(message, "GET /items/{id}", "id", "path")
    }

    @Test
    fun `a list cannot be read from a header`() {
        val message = startupFailure { get<HvList, NoInput>("/l") { NoInput } }
        assertMentions(message, "GET /l", "tags", "header")
    }

    @Test
    fun `an object cannot be read from a header`() {
        val message = startupFailure { get<HvObject, NoInput>("/o") { NoInput } }
        assertMentions(message, "GET /o", "value", "header")
    }

    @Test
    fun `an annotation on a nested class is rejected`() {
        val message = startupFailure { post<HvNested, NoInput>("/n") { NoInput } }
        assertMentions(message, "POST /n", "inner", "nested")
    }

    @Test
    fun `an annotation on a class inside a list is rejected`() {
        val message = startupFailure { post<HvNestedInList, NoInput>("/n") { NoInput } }
        assertMentions(message, "POST /n", "inner", "nested")
    }

    @Test
    fun `two properties with the same header name are rejected whatever the case`() {
        val message = startupFailure { get<HvDuplicate, NoInput>("/d") { NoInput } }
        assertMentions(message, "GET /d", "X-Same", "first", "second")
    }

    @Test
    fun `two properties with the same cookie name are rejected`() {
        val message = startupFailure { get<HvDuplicateCookie, NoInput>("/d") { NoInput } }
        assertMentions(message, "GET /d", "c", "first", "second")
    }

    @Test
    fun `an invalid header name is rejected`() {
        val message = startupFailure { get<HvBadHeader, NoInput>("/b") { NoInput } }
        assertMentions(message, "GET /b", "Bad Header")
    }

    @Test
    fun `an invalid cookie name is rejected`() {
        val message = startupFailure { get<HvBadCookie, NoInput>("/b") { NoInput } }
        assertMentions(message, "GET /b", "bad;name")
    }

    @Test
    fun `a header and a cookie can share a name`() {
        startupSucceeds { get<HvSameNameDifferentKind, NoInput>("/s") { NoInput } }
    }

    @Test
    fun `the problems are fatal, so validateOnStartup off does not hide them`() {
        val message =
            startupFailure(KastApiConfig { validateOnStartup = false }) { get<HvBoth, NoInput>("/a") { NoInput } }
        assertMentions(message, "GET /a", "@Header", "@Cookie")
    }

    @Test
    fun `all the problems of all the routes are reported together`() {
        val message =
            startupFailure {
                get<HvBoth, NoInput>("/a") { NoInput }
                get<HvList, NoInput>("/l") { NoInput }
            }
        assertMentions(message, "GET /a", "GET /l")
    }

    @Test
    fun `a correct declaration starts`() {
        startupSucceeds { get<HvFine, NoInput>("/f") { NoInput } }
    }
}
