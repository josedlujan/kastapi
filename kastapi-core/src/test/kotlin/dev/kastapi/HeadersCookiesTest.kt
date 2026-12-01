package dev.kastapi

import dev.kastapi.input.Cookie
import dev.kastapi.input.Header
import dev.kastapi.validation.Length
import dev.kastapi.validation.Min
import io.ktor.client.HttpClient
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.request
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import io.ktor.server.testing.testApplication
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

@Serializable
data class HcTrace(
    @Header("X-Request-Id") val requestId: String,
)

@Serializable
data class HcDefaultName(
    @Header val authorization: String,
)

@Serializable
data class HcOptional(
    @Header("If-Match") val etag: String? = null,
    @Header("X-Retries") val retries: Int = 3,
)

@Serializable
data class HcCount(
    @Header("X-Count") @Min(1) val count: Int,
)

@Serializable
enum class HcMode { FAST, SAFE }

@Serializable
data class HcModeHeader(
    @Header("X-Mode") val mode: HcMode,
)

@Serializable
data class HcMixed(
    val id: Long,
    @Header("X-Tenant") val tenant: String,
    val limit: Int = 10,
)

@Serializable
data class HcOrder(
    @Header("X-Request-Id") val requestId: String,
    @Min(1) val quantity: Int,
)

@Serializable
data class HcSession(
    @Cookie("session") @Length(min = 5) val session: String,
)

@Serializable
data class HcOut(
    val text: String,
)

private suspend fun HttpClient.postJson(
    path: String,
    body: String,
    block: io.ktor.client.request.HttpRequestBuilder.() -> Unit = {},
): HttpResponse =
    post(path) {
        contentType(ContentType.Application.Json)
        setBody(body)
        block()
    }

private suspend fun HttpResponse.errorBody(): JsonObject = Json.parseToJsonElement(bodyAsText()).jsonObject

private fun JsonObject.details(): JsonArray = getValue("details").jsonArray

private fun JsonObject.detail(): JsonObject = details().first().jsonObject

/** Headers and cookies are read into typed input properties (ADR-0006). */
class HeadersCookiesTest {
    @Test
    fun `a header is bound to its property`() =
        testApplication {
            application { installKastApi { get<HcTrace, HcOut>("/t") { HcOut(it.requestId) } } }

            val response = client.get("/t") { header("X-Request-Id", "abc-123") }

            assertEquals(HttpStatusCode.OK, response.status)
            assertEquals("""{"text":"abc-123"}""", response.bodyAsText())
        }

    @Test
    fun `the header name is case-insensitive`() =
        testApplication {
            application { installKastApi { get<HcTrace, HcOut>("/t") { HcOut(it.requestId) } } }

            val response = client.get("/t") { header("x-request-id", "lower") }

            assertEquals("""{"text":"lower"}""", response.bodyAsText())
        }

    @Test
    fun `a blank name uses the property name`() =
        testApplication {
            application { installKastApi { get<HcDefaultName, HcOut>("/d") { HcOut(it.authorization) } } }

            val response = client.get("/d") { header(HttpHeaders.Authorization, "Bearer t") }

            assertEquals("""{"text":"Bearer t"}""", response.bodyAsText())
        }

    @Test
    fun `a missing required header is a 422 with the header name and no value`() =
        testApplication {
            application { installKastApi { get<HcTrace, HcOut>("/t") { HcOut(it.requestId) } } }

            val response = client.get("/t")
            val detail = response.errorBody().detail()

            assertEquals(HttpStatusCode.UnprocessableEntity, response.status)
            assertEquals("header", detail.getValue("location").jsonPrimitive.content)
            assertEquals("X-Request-Id", detail.getValue("field").jsonPrimitive.content)
            assertEquals("required", detail.getValue("code").jsonPrimitive.content)
            assertFalse("value" in detail)
        }

    @Test
    fun `an optional header uses its default or null when it is absent`() =
        testApplication {
            application {
                installKastApi { get<HcOptional, HcOut>("/o") { HcOut("${it.etag}|${it.retries}") } }
            }

            assertEquals("""{"text":"null|3"}""", client.get("/o").bodyAsText())
            val full =
                client.get("/o") {
                    header("If-Match", "v1")
                    header("X-Retries", "7")
                }
            assertEquals("""{"text":"v1|7"}""", full.bodyAsText())
        }

    @Test
    fun `a header of the wrong type is a type error that does not echo the value`() =
        testApplication {
            application { installKastApi { get<HcCount, HcOut>("/c") { HcOut("${it.count}") } } }

            val response = client.get("/c") { header("X-Count", "secret-token-xyz") }
            val detail = response.errorBody().detail()

            assertEquals(HttpStatusCode.UnprocessableEntity, response.status)
            assertEquals("header", detail.getValue("location").jsonPrimitive.content)
            assertEquals("X-Count", detail.getValue("field").jsonPrimitive.content)
            assertEquals("type", detail.getValue("code").jsonPrimitive.content)
            assertFalse("secret-token-xyz" in response.bodyAsText())
            assertFalse("value" in detail)
        }

    @Test
    fun `a validation annotation applies to a header and does not echo the value`() =
        testApplication {
            application { installKastApi { get<HcCount, HcOut>("/c") { HcOut("${it.count}") } } }

            assertEquals(HttpStatusCode.OK, client.get("/c") { header("X-Count", "1") }.status)
            val response = client.get("/c") { header("X-Count", "0") }
            val detail = response.errorBody().detail()

            assertEquals(HttpStatusCode.UnprocessableEntity, response.status)
            assertEquals("min", detail.getValue("code").jsonPrimitive.content)
            assertEquals("header", detail.getValue("location").jsonPrimitive.content)
            assertFalse("value" in detail)
        }

    @Test
    fun `an enum header accepts its names and rejects the rest`() =
        testApplication {
            application { installKastApi { get<HcModeHeader, HcOut>("/m") { HcOut(it.mode.name) } } }

            assertEquals("""{"text":"SAFE"}""", client.get("/m") { header("X-Mode", "SAFE") }.bodyAsText())
            val bad = client.get("/m") { header("X-Mode", "turbo") }
            assertEquals(HttpStatusCode.UnprocessableEntity, bad.status)
            assertFalse("turbo" in bad.bodyAsText())
        }

    @Test
    fun `path, query and header values are read together`() =
        testApplication {
            application {
                installKastApi { get<HcMixed, HcOut>("/items/{id}") { HcOut("${it.id}|${it.tenant}|${it.limit}") } }
            }

            val response = client.get("/items/42?limit=5") { header("X-Tenant", "acme") }

            assertEquals("""{"text":"42|acme|5"}""", response.bodyAsText())
        }

    @Test
    fun `a route with a body reads the header and the body without mixing them`() =
        testApplication {
            application {
                installKastApi {
                    post<HcOrder, HcOut>(
                        "/orders",
                    ) { HcOut("${it.requestId}|${it.quantity}") }
                }
            }

            val response = client.postJson("/orders", """{"quantity":3}""") { header("X-Request-Id", "r-1") }

            assertEquals(HttpStatusCode.Created, response.status)
            assertEquals("""{"text":"r-1|3"}""", response.bodyAsText())
        }

    @Test
    fun `a body key with the name of a header property is ignored and the header wins`() =
        testApplication {
            application {
                installKastApi {
                    post<HcOrder, HcOut>(
                        "/orders",
                    ) { HcOut("${it.requestId}|${it.quantity}") }
                }
            }

            val response =
                client.postJson("/orders", """{"requestId":"from-body","quantity":3}""") {
                    header("X-Request-Id", "from-header")
                }

            assertEquals("""{"text":"from-header|3"}""", response.bodyAsText())
        }

    @Test
    fun `a missing header and a body error are reported together`() =
        testApplication {
            application { installKastApi { post<HcOrder, HcOut>("/orders") { HcOut("x") } } }

            val response = client.postJson("/orders", """{"quantity":0}""")
            val locations =
                response.errorBody().details().map {
                    it.jsonObject
                        .getValue(
                            "location",
                        ).jsonPrimitive.content
                }

            assertEquals(HttpStatusCode.UnprocessableEntity, response.status)
            assertEquals(setOf("header", "body"), locations.toSet())
        }

    @Test
    fun `a cookie is bound to its property`() =
        testApplication {
            application { installKastApi { get<HcSession, HcOut>("/s") { HcOut(it.session) } } }

            val response = client.get("/s") { header(HttpHeaders.Cookie, "theme=dark; session=abcdef") }

            assertEquals("""{"text":"abcdef"}""", response.bodyAsText())
        }

    @Test
    fun `a missing cookie is a 422 with location cookie`() =
        testApplication {
            application { installKastApi { get<HcSession, HcOut>("/s") { HcOut(it.session) } } }

            val response = client.get("/s") { header(HttpHeaders.Cookie, "theme=dark") }
            val detail = response.errorBody().detail()

            assertEquals(HttpStatusCode.UnprocessableEntity, response.status)
            assertEquals("cookie", detail.getValue("location").jsonPrimitive.content)
            assertEquals("session", detail.getValue("field").jsonPrimitive.content)
            assertEquals("required", detail.getValue("code").jsonPrimitive.content)
        }

    @Test
    fun `a cookie that fails an annotation does not echo its value`() =
        testApplication {
            application { installKastApi { get<HcSession, HcOut>("/s") { HcOut(it.session) } } }

            val response = client.get("/s") { header(HttpHeaders.Cookie, "session=abc") }
            val detail = response.errorBody().detail()

            assertEquals(HttpStatusCode.UnprocessableEntity, response.status)
            assertEquals("length", detail.getValue("code").jsonPrimitive.content)
            assertEquals("cookie", detail.getValue("location").jsonPrimitive.content)
            assertNull(detail["value"])
        }

    @Test
    fun `a get route with a header also answers HEAD with the same binding`() =
        testApplication {
            application { installKastApi { get<HcTrace, HcOut>("/t") { HcOut(it.requestId) } } }

            val ok =
                client.request("/t") {
                    method = HttpMethod.Head
                    header("X-Request-Id", "h")
                }
            val missing = client.request("/t") { method = HttpMethod.Head }

            assertEquals(HttpStatusCode.OK, ok.status)
            assertEquals(HttpStatusCode.UnprocessableEntity, missing.status)
        }

    @Test
    fun `a route that does not declare headers is not affected by them`() =
        testApplication {
            application { installKastApi { get<NoInput, HcOut>("/n") { HcOut("ok") } } }

            val response = client.get("/n") { header("X-Request-Id", "ignored") }

            assertEquals(HttpStatusCode.OK, response.status)
            assertTrue(response.bodyAsText().contains("ok"))
        }
}
