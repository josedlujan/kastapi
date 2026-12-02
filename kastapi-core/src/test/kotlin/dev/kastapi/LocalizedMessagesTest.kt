package dev.kastapi

import dev.kastapi.input.Header
import dev.kastapi.validation.Email
import dev.kastapi.validation.Length
import dev.kastapi.validation.Min
import io.ktor.client.HttpClient
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import io.ktor.server.application.install
import io.ktor.server.plugins.statuspages.StatusPages
import io.ktor.server.response.respondText
import io.ktor.server.testing.testApplication
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

@Serializable
data class LmPerson(
    @Min(18) val age: Int,
    @Length(min = 3, max = 10) val name: String,
    @Email val email: String,
)

@Serializable
data class LmShort(
    @Length(min = 1) val nick: String,
    @Length(max = 1) val tags: List<String>,
)

@Serializable
data class LmQuery(
    @Min(1) val limit: Int,
)

@Serializable
data class LmHeader(
    @Header("X-Count") @Min(1) val count: Int,
)

@Serializable
data class LmOut(
    val text: String,
)

private val BOTH = mapOf("en" to ErrorMessages(), "es" to SpanishErrorMessages())

private fun spanishConfig(block: KastApiConfig.Builder.() -> Unit = {}) =
    KastApiConfig {
        languages = BOTH
        block()
    }

private suspend fun HttpClient.postJson(
    path: String,
    body: String,
    language: String? = null,
    contentType: ContentType? = ContentType.Application.Json,
): HttpResponse =
    post(path) {
        if (contentType != null) contentType(contentType)
        if (language != null) header(HttpHeaders.AcceptLanguage, language)
        setBody(body)
    }

private suspend fun HttpClient.getIn(
    path: String,
    language: String?,
): HttpResponse = get(path) { if (language != null) header(HttpHeaders.AcceptLanguage, language) }

private suspend fun HttpResponse.json(): JsonObject = Json.parseToJsonElement(bodyAsText()).jsonObject

private fun JsonObject.text(key: String) = getValue(key).jsonPrimitive.content

private fun JsonObject.messages(): List<String> = getValue("details").jsonArray.map { it.jsonObject.text("message") }

/** The messages that KastAPI sends follow `Accept-Language` (ADR-0007). */
class LocalizedMessagesTest {
    private fun app(
        config: KastApiConfig = spanishConfig(),
        routes: KastApi.() -> Unit = { sampleRoutes() },
        test: suspend HttpClient.() -> Unit,
    ) = testApplication {
        application { installKastApi(config, routes) }
        client.test()
    }

    private fun KastApi.sampleRoutes() {
        post<LmPerson, LmOut>("/people") { LmOut(it.name) }
        post<LmShort, LmOut>("/short") { LmOut(it.nick) }
        get<LmQuery, LmOut>("/query") { LmOut("ok") }
        get<LmHeader, LmOut>("/header") { LmOut("ok") }
        get<NoInput, LmOut>("/boom") { error("boom") }
        get<NoInput, LmOut>("/http") { throw HttpError(404, "written by the application") }
        get<NoInput, LmOut>("/language") { LmOut(language) }
    }

    @Test
    fun `without Accept-Language the messages are the same English as before`() =
        app {
            val body = postJson("/people", """{"age":5,"name":"Al","email":"x"}""").json()
            assertEquals("The request has 3 validation errors", body.text("message"))
            assertEquals(
                listOf(
                    "must be greater than or equal to 18",
                    "must have between 3 and 10 characters",
                    "must be a valid email address",
                ),
                body.messages(),
            )
        }

    @Test
    fun `Spanish is chosen with Accept-Language`() =
        app {
            val body = postJson("/people", """{"age":5,"name":"Al","email":"x"}""", language = "es").json()
            assertEquals("La solicitud tiene 3 errores de validación", body.text("message"))
            assertEquals(
                listOf(
                    "debe ser mayor o igual que 18",
                    "debe tener entre 3 y 10 caracteres",
                    "debe ser una dirección de correo electrónico válida",
                ),
                body.messages(),
            )
        }

    @Test
    fun `the codes, the fields and the error kind are never translated`() =
        app {
            val english = postJson("/people", """{"age":5,"name":"Al","email":"x"}""").json()
            val spanish = postJson("/people", """{"age":5,"name":"Al","email":"x"}""", language = "es").json()
            assertEquals(english.text("error"), spanish.text("error"))
            val shape = { body: JsonObject ->
                body.getValue("details").jsonArray.map {
                    val detail = it.jsonObject
                    listOf("location", "field", "code").map { key -> detail.text(key) }
                }
            }
            assertEquals(shape(english), shape(spanish))
        }

    @Test
    fun `a regional tag, quality values and an unknown language are handled`() =
        app {
            val regional = postJson("/people", """{"age":5,"name":"Alice","email":"a@b.co"}""", language = "es-MX")
            assertEquals("debe ser mayor o igual que 18", regional.json().messages().single())
            val quality =
                postJson("/people", """{"age":5,"name":"Alice","email":"a@b.co"}""", language = "en;q=0.2,es;q=0.9")
            assertEquals("debe ser mayor o igual que 18", quality.json().messages().single())
            val unknown = postJson("/people", """{"age":5,"name":"Alice","email":"a@b.co"}""", language = "fr")
            assertEquals("must be greater than or equal to 18", unknown.json().messages().single())
        }

    @Test
    fun `a required field, a type error and an unknown field are translated`() =
        app {
            val body = postJson("/people", """{"age":"x","extra":1}""", language = "es").json()
            val messages = body.messages()
            assertTrue("debe ser un número entero" in messages, messages.toString())
            assertTrue("es obligatorio" in messages, messages.toString())
            assertTrue("campo desconocido" in messages, messages.toString())
        }

    @Test
    fun `the summary is singular for one error`() =
        app {
            val body = postJson("/people", """{"age":5,"name":"Alice","email":"a@b.co"}""", language = "es").json()
            assertEquals("La solicitud tiene 1 error de validación", body.text("message"))
        }

    @Test
    fun `the unit of a length is singular when the limit is one`() =
        app {
            val body = postJson("/short", """{"nick":"","tags":["a","b"]}""", language = "es").json()
            assertEquals(
                listOf("debe tener al menos 1 carácter", "debe tener como máximo 1 elemento"),
                body.messages(),
            )
        }

    @Test
    fun `query errors are translated`() =
        app {
            val body = getIn("/query?limit=0", "es").json()
            assertEquals("debe ser mayor o igual que 1", body.messages().single())
            val type = getIn("/query?limit=abc", "es").json()
            assertEquals("debe ser un número entero", type.messages().single())
            val missing = getIn("/query", "es").json()
            assertEquals("es obligatorio", missing.messages().single())
        }

    @Test
    fun `header errors are translated`() =
        app {
            val body = getIn("/header", "es").json()
            assertEquals("es obligatorio", body.messages().single())
        }

    @Test
    fun `404 and 405 are translated`() =
        app {
            val notFound = getIn("/nothing", "es")
            assertEquals(HttpStatusCode.NotFound, notFound.status)
            assertEquals("La ruta GET /nothing no existe", notFound.json().text("message"))
            val notAllowed = postJson("/query", "{}", language = "es")
            assertEquals(HttpStatusCode.MethodNotAllowed, notAllowed.status)
            assertEquals("El método POST no está permitido en /query", notAllowed.json().text("message"))
        }

    @Test
    fun `500 is translated and shows nothing else`() =
        app {
            val response = getIn("/boom", "es")
            assertEquals(HttpStatusCode.InternalServerError, response.status)
            assertEquals("Error interno del servidor", response.json().text("message"))
            assertEquals("internal_error", response.json().text("error"))
        }

    @Test
    fun `400, 413 and 415 are translated`() =
        app(config = spanishConfig { maxBodyBytes = 10 }) {
            val malformed = postJson("/short", "{", language = "es")
            assertEquals(HttpStatusCode.BadRequest, malformed.status)
            assertEquals("El cuerpo de la solicitud no es un JSON válido", malformed.json().text("message"))

            val large = postJson("/short", """{"nick":"too long for ten bytes","tags":[]}""", language = "es")
            assertEquals(HttpStatusCode.PayloadTooLarge, large.status)
            assertEquals("El cuerpo de la solicitud supera el máximo de 10 bytes", large.json().text("message"))

            val media = postJson("/short", "x", language = "es", contentType = ContentType.Text.Plain)
            assertEquals(HttpStatusCode.UnsupportedMediaType, media.status)
            assertTrue("Content-Type debe ser application/json" in media.json().text("message"))
        }

    @Test
    fun `an HttpError message is sent as written`() =
        app {
            val response = getIn("/http", "es")
            assertEquals(HttpStatusCode.NotFound, response.status)
            assertEquals("written by the application", response.json().text("message"))
        }

    @Test
    fun `the handler can read the language`() =
        app {
            assertEquals("es", getIn("/language", "es-AR").json().text("text"))
            assertEquals("en", getIn("/language", "fr").json().text("text"))
            assertEquals("en", getIn("/language", null).json().text("text"))
        }

    @Test
    fun `error responses say which language they use and that it varies`() =
        app {
            val spanish = getIn("/nothing", "es")
            assertEquals("es", spanish.headers[HttpHeaders.ContentLanguage])
            assertTrue(
                "Accept-Language" in
                    spanish.headers
                        .getAll(HttpHeaders.Vary)
                        .orEmpty()
                        .joinToString(),
            )

            val english = getIn("/nothing", null)
            assertEquals("en", english.headers[HttpHeaders.ContentLanguage])
            assertTrue(
                "Accept-Language" in
                    english.headers
                        .getAll(HttpHeaders.Vary)
                        .orEmpty()
                        .joinToString(),
            )

            val validation = postJson("/people", "{}", language = "es")
            assertEquals("es", validation.headers[HttpHeaders.ContentLanguage])
        }

    @Test
    fun `every kind of error response announces the language`() =
        app(config = spanishConfig { maxBodyBytes = 10 }) {
            val responses =
                mapOf(
                    "404" to getIn("/nothing", "es"),
                    "405" to postJson("/query", "{}", language = "es"),
                    "500" to getIn("/boom", "es"),
                    "400" to postJson("/short", "{", language = "es"),
                    "413" to postJson("/short", """{"nick":"too long for ten bytes","tags":[]}""", language = "es"),
                    "415" to postJson("/short", "x", language = "es", contentType = ContentType.Text.Plain),
                    "422" to postJson("/short", "{}", language = "es"),
                )
            for ((status, response) in responses) {
                assertEquals(status, response.status.value.toString())
                assertEquals("es", response.headers[HttpHeaders.ContentLanguage], "Content-Language of the $status")
                assertTrue(
                    "Accept-Language" in
                        response.headers
                            .getAll(HttpHeaders.Vary)
                            .orEmpty()
                            .joinToString(),
                    "Vary of the $status",
                )
            }
        }

    @Test
    fun `an HttpError response does not claim a language`() =
        app {
            val response = getIn("/http", "es")
            assertNull(response.headers[HttpHeaders.ContentLanguage])
        }

    @Test
    fun `a successful response has no language headers`() =
        app {
            val response = getIn("/language", "es")
            assertNull(response.headers[HttpHeaders.ContentLanguage])
        }

    @Test
    fun `with one language there are no language headers and the header is ignored`() =
        app(config = KastApiConfig { languages = mapOf("en" to ErrorMessages()) }) {
            val response = getIn("/nothing", "es")
            assertNull(response.headers[HttpHeaders.ContentLanguage])
            assertNull(response.headers[HttpHeaders.Vary])
            assertEquals("Route GET /nothing does not exist", response.json().text("message"))
        }

    @Test
    fun `the default configuration offers English and Spanish`() =
        app(config = KastApiConfig()) {
            val response = postJson("/people", "{}", language = "es")
            assertEquals("es", response.headers[HttpHeaders.ContentLanguage])
        }

    @Test
    fun `a language can override only some messages`() =
        app(
            config =
                KastApiConfig {
                    languages =
                        mapOf(
                            "en" to ErrorMessages(),
                            "fr" to
                                object : ErrorMessages() {
                                    override val required: String get() = "est obligatoire"
                                },
                        )
                },
        ) {
            val body = postJson("/people", """{"age":5,"name":"Alice"}""", language = "fr").json()
            assertEquals(
                setOf("est obligatoire", "must be greater than or equal to 18"),
                body.messages().toSet(),
            )
            assertEquals("fr", postJson("/people", "{}", language = "fr").headers[HttpHeaders.ContentLanguage])
        }

    @Test
    fun `a single language with other texts customizes the messages`() =
        app(
            config =
                KastApiConfig {
                    languages =
                        mapOf(
                            "en" to
                                object : ErrorMessages() {
                                    override val required: String get() = "cannot be missing"
                                },
                        )
                },
        ) {
            val body = postJson("/people", "{}").json()
            assertEquals(setOf("cannot be missing"), body.messages().toSet())
        }

    @Test
    fun `the default language can be Spanish`() =
        app(config = spanishConfig { defaultLanguage = "es" }) {
            assertEquals("La ruta GET /nothing no existe", getIn("/nothing", null).json().text("message"))
            assertEquals("Route GET /nothing does not exist", getIn("/nothing", "en").json().text("message"))
            assertEquals("La ruta GET /nothing no existe", getIn("/nothing", "fr").json().text("message"))
        }

    @Test
    fun `an application that installs its own StatusPages keeps its own 404 and a localized 422`() =
        testApplication {
            application {
                install(StatusPages) {
                    status(
                        HttpStatusCode.NotFound,
                    ) { call, _ -> call.respondText("mine", status = HttpStatusCode.NotFound) }
                }
                installKastApi(spanishConfig()) { post<LmShort, LmOut>("/short") { LmOut("x") } }
            }
            assertEquals("mine", client.getIn("/nothing", "es").bodyAsText())
            val body = client.postJson("/short", "{}", language = "es").json()
            assertEquals("es obligatorio", body.messages().first())
        }
}
