package dev.kastapi.docs

import dev.kastapi.HttpError
import dev.kastapi.KastApi
import dev.kastapi.NoInput
import dev.kastapi.delete
import dev.kastapi.get
import dev.kastapi.installKastApi
import dev.kastapi.patch
import dev.kastapi.post
import dev.kastapi.put
import io.ktor.client.HttpClient
import io.ktor.client.request.get
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpStatusCode
import io.ktor.server.testing.testApplication
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@Serializable
data class ReUserPath(
    val id: Int,
)

@Serializable
data class ReBody(
    val name: String,
)

@Serializable
data class ReOut(
    val ok: Boolean = true,
)

/** The errors a route declares with `errors` are documented in OpenAPI, in the operation (ADR-0005). */
class RouteErrorsTest {
    private fun run(
        routes: KastApi.() -> Unit,
        test: suspend HttpClient.(JsonObject) -> Unit,
    ) = testApplication {
        application { installKastApi(block = routes) }
        val document = Json.parseToJsonElement(client.get("/openapi.json").bodyAsText()).jsonObject
        assertValidOpenApi(document)
        client.test(document)
    }

    private fun JsonObject.operation(
        path: String,
        method: String,
    ) = obj("paths").obj(path).obj(method)

    private fun JsonObject.codes(
        path: String,
        method: String,
    ): String = operation(path, method).obj("responses").keys.joinToString(",")

    @Test
    fun `a declared error is documented with its description and the error schema`() =
        run(
            routes = {
                get<ReUserPath, ReOut>("/users/{id}", errors = mapOf(404 to "The user does not exist")) { ReOut() }
            },
        ) { document ->
            val operation = document.operation("/users/{id}", "get")
            val response = operation.obj("responses").obj("404")
            assertEquals("The user does not exist", response.text("description"))
            val schema = response.obj("content").obj("application/json").obj("schema")
            assertEquals("#/components/schemas/ErrorResponse", schema.text("\$ref"))
        }

    @Test
    fun `declared errors are sorted with the errors KastAPI sends`() =
        run(
            routes = {
                post<ReBody, ReOut>("/items", errors = mapOf(409 to "Already exists", 404 to "Parent not found")) {
                    ReOut()
                }
            },
        ) { document ->
            assertEquals("201,400,404,409,413,415,422,500", document.codes("/items", "post"))
        }

    @Test
    fun `every route function accepts errors`() =
        run(
            routes = {
                get<NoInput, ReOut>("/g", errors = mapOf(404 to "g")) { ReOut() }
                post<ReBody, ReOut>("/p", errors = mapOf(409 to "p")) { ReOut() }
                put<ReBody, ReOut>("/u", errors = mapOf(404 to "u")) { ReOut() }
                patch<ReBody, ReOut>("/a", errors = mapOf(404 to "a")) { ReOut() }
                delete<NoInput, ReOut>("/d", errors = mapOf(404 to "d")) { ReOut() }
            },
        ) { document ->
            assertEquals("g", document.response(document.operation("/g", "get"), "404").text("description"))
            assertEquals("p", document.response(document.operation("/p", "post"), "409").text("description"))
            assertEquals("u", document.response(document.operation("/u", "put"), "404").text("description"))
            assertEquals("a", document.response(document.operation("/a", "patch"), "404").text("description"))
            assertEquals("d", document.response(document.operation("/d", "delete"), "404").text("description"))
        }

    @Test
    fun `each route keeps its own description for the same status`() =
        run(
            routes = {
                get<ReUserPath, ReOut>("/users/{id}", errors = mapOf(404 to "No such user")) { ReOut() }
                get<ReUserPath, ReOut>("/orders/{id}", errors = mapOf(404 to "No such order")) { ReOut() }
            },
        ) { document ->
            val user = document.operation("/users/{id}", "get").obj("responses").obj("404")
            val order = document.operation("/orders/{id}", "get").obj("responses").obj("404")
            assertEquals("No such user", user.text("description"))
            assertEquals("No such order", order.text("description"))
        }

    @Test
    fun `declared errors are not added to the shared responses`() =
        run(
            routes = { get<ReUserPath, ReOut>("/users/{id}", errors = mapOf(404 to "No such user")) { ReOut() } },
        ) { document ->
            assertEquals(
                setOf("ValidationError", "InternalServerError"),
                document.obj("components").obj("responses").keys,
            )
        }

    @Test
    fun `a route without errors is documented as before`() =
        run(routes = { get<ReUserPath, ReOut>("/users/{id}") { ReOut() } }) { document ->
            assertEquals("200,422,500", document.codes("/users/{id}", "get"))
        }

    @Test
    fun `an empty map documents nothing extra`() =
        run(routes = { get<NoInput, ReOut>("/plain", errors = emptyMap()) { ReOut() } }) { document ->
            assertEquals("200,500", document.codes("/plain", "get"))
        }

    @Test
    fun `an error that KastAPI does not document on a route can be declared there`() =
        run(
            routes = {
                // A GET has no body (no 400, 413 or 415) and NoInput has no validation (no 422).
                get<NoInput, ReOut>(
                    "/plain",
                    errors = mapOf(400 to "Bad", 413 to "Large", 415 to "Media", 422 to "Unprocessable"),
                ) { ReOut() }
            },
        ) { document ->
            assertEquals("200,400,413,415,422,500", document.codes("/plain", "get"))
        }

    @Test
    fun `declaring an error does not change what the handler sends`() =
        testApplication {
            application {
                installKastApi {
                    get<ReUserPath, ReOut>("/users/{id}", errors = mapOf(404 to "No such user")) {
                        throw HttpError(409, "conflict")
                    }
                }
            }
            val response = client.get("/users/1")
            assertEquals(HttpStatusCode.Conflict, response.status)
            assertTrue("http_error" in response.bodyAsText())
        }

    @Test
    fun `declared errors are written in a stable order`() {
        val first = mutableListOf<String>()
        repeat(2) {
            run(
                routes = {
                    get<NoInput, ReOut>("/x", errors = mapOf(503 to "a", 404 to "b", 409 to "c")) { ReOut() }
                },
            ) { document -> first += document.codes("/x", "get") }
        }
        assertEquals("200,404,409,500,503", first[0])
        assertEquals(first[0], first[1])
    }
}
