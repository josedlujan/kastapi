package dev.kastapi.docs

import dev.kastapi.KastApi
import dev.kastapi.NoInput
import dev.kastapi.get
import dev.kastapi.input.Cookie
import dev.kastapi.input.Header
import dev.kastapi.installKastApi
import dev.kastapi.post
import dev.kastapi.validation.Length
import dev.kastapi.validation.Min
import io.ktor.client.HttpClient
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.server.testing.testApplication
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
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
data class HoTrace(
    @Header("X-Request-Id") val requestId: String,
    @Header("X-Retries") @Min(0) val retries: Int = 1,
    @Header("If-Match") val etag: String? = null,
    @Cookie("session") @Length(min = 8) val session: String,
    val q: String = "",
)

@Serializable
data class HoReserved(
    @Header("Authorization") val auth: String,
    @Header("accept") val accept: String,
    @Header("Content-Type") val contentType: String,
    @Header("X-Other") val other: String,
)

@Serializable
data class HoOnlyReserved(
    @Header("Authorization") val auth: String,
)

@Serializable
data class HoOrder(
    @Header("X-Request-Id") val requestId: String,
    val quantity: Int,
    val note: String? = null,
)

@Serializable
data class HoOut(
    val ok: Boolean = true,
)

/** Headers and cookies are documented as `in: header` and `in: cookie` parameters (ADR-0006). */
class HeadersCookiesOpenApiTest {
    private fun run(
        routes: KastApi.() -> Unit,
        test: suspend HttpClient.(JsonObject) -> Unit,
    ) = testApplication {
        application { installKastApi(block = routes) }
        val document = Json.parseToJsonElement(client.get("/openapi.json").bodyAsText()).jsonObject
        assertValidOpenApi(document)
        client.test(document)
    }

    private fun JsonObject.parameters(
        path: String,
        method: String,
    ) = obj("paths")
        .obj(path)
        .obj(method)["parameters"]
        ?.jsonArray
        ?.map { it.jsonObject }
        .orEmpty()

    private fun List<JsonObject>.named(name: String): JsonObject = first { it.text("name") == name }

    @Test
    fun `headers and cookies are parameters in header and cookie`() =
        run(routes = { get<HoTrace, HoOut>("/t") { HoOut() } }) { document ->
            val parameters = document.parameters("/t", "get")
            assertEquals("header", parameters.named("X-Request-Id").text("in"))
            assertEquals("header", parameters.named("X-Retries").text("in"))
            assertEquals("header", parameters.named("If-Match").text("in"))
            assertEquals("cookie", parameters.named("session").text("in"))
            assertEquals("query", parameters.named("q").text("in"))
        }

    @Test
    fun `required follows the same rule as the query`() =
        run(routes = { get<HoTrace, HoOut>("/t") { HoOut() } }) { document ->
            val parameters = document.parameters("/t", "get")
            assertTrue(
                parameters
                    .named("X-Request-Id")
                    .getValue("required")
                    .jsonPrimitive.content
                    .toBoolean(),
            )
            assertTrue(
                parameters
                    .named("session")
                    .getValue("required")
                    .jsonPrimitive.content
                    .toBoolean(),
            )
            assertFalse(
                parameters
                    .named("X-Retries")
                    .getValue("required")
                    .jsonPrimitive.content
                    .toBoolean(),
            )
            assertFalse(
                parameters
                    .named("If-Match")
                    .getValue("required")
                    .jsonPrimitive.content
                    .toBoolean(),
            )
        }

    @Test
    fun `the schema and the validation annotations are reflected`() =
        run(routes = { get<HoTrace, HoOut>("/t") { HoOut() } }) { document ->
            val parameters = document.parameters("/t", "get")
            val retries = parameters.named("X-Retries").obj("schema")
            assertEquals("integer", retries.text("type"))
            assertEquals("0", retries.text("minimum"))
            val session = parameters.named("session").obj("schema")
            assertEquals("string", session.text("type"))
            assertEquals("8", session.text("minLength"))
        }

    @Test
    fun `Authorization, Accept and Content-Type are not written but still read`() =
        testApplication {
            application { installKastApi { get<HoReserved, HoOut>("/r") { HoOut() } } }
            val document = Json.parseToJsonElement(client.get("/openapi.json").bodyAsText()).jsonObject
            assertValidOpenApi(document)

            val names = document.parameters("/r", "get").map { it.text("name") }
            assertEquals(listOf("X-Other"), names)

            val response =
                client.get("/r") {
                    header(HttpHeaders.Authorization, "Bearer t")
                    header(HttpHeaders.Accept, "application/json")
                    header(HttpHeaders.ContentType, "text/plain")
                    header("X-Other", "o")
                }
            assertEquals(HttpStatusCode.OK, response.status)
            assertEquals(HttpStatusCode.UnprocessableEntity, client.get("/r").status)
        }

    @Test
    fun `a route whose only header is a reserved one has no parameters`() =
        run(routes = { get<HoOnlyReserved, HoOut>("/r") { HoOut() } }) { document ->
            assertNull(document.obj("paths").obj("/r").obj("get")["parameters"])
        }

    @Test
    fun `the header properties are not part of the body schema`() =
        run(routes = { post<HoOrder, HoOut>("/orders") { HoOut() } }) { document ->
            val operation = document.obj("paths").obj("/orders").obj("post")
            assertEquals(listOf("X-Request-Id"), document.parameters("/orders", "post").map { it.text("name") })
            val schemaRef =
                operation
                    .obj("requestBody")
                    .obj("content")
                    .obj("application/json")
                    .obj("schema")
                    .text("\$ref")
                    .substringAfterLast('/')
            val body = document.obj("components").obj("schemas").obj(schemaRef)
            assertEquals(setOf("quantity", "note"), body.obj("properties").keys)
            assertEquals(listOf("quantity"), body.getValue("required").jsonArray.map { it.jsonPrimitive.content })
        }

    @Test
    fun `a route with a required header and a body documents 422`() =
        run(routes = { post<HoOrder, HoOut>("/orders") { HoOut() } }) { document ->
            val responses =
                document
                    .obj("paths")
                    .obj("/orders")
                    .obj("post")
                    .obj("responses")
            assertTrue("422" in responses)
        }

    @Test
    fun `a route without headers is documented as before`() =
        run(routes = { get<NoInput, HoOut>("/plain") { HoOut() } }) { document ->
            assertNull(document.obj("paths").obj("/plain").obj("get")["parameters"])
        }
}
