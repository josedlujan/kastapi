package dev.kastapi

import dev.kastapi.test.kastTest
import io.ktor.client.request.delete
import io.ktor.client.request.get
import io.ktor.client.request.patch
import io.ktor.client.request.post
import io.ktor.client.request.put
import io.ktor.client.request.request
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import io.ktor.server.application.pluginOrNull
import io.ktor.server.plugins.di.DI
import io.ktor.server.plugins.di.dependencies
import io.ktor.server.plugins.di.provide
import io.ktor.server.testing.testApplication
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

@Serializable
data class RdPath(
    val id: Long,
)

@Serializable
data class RdBody(
    val name: String,
)

@Serializable
data class RdOut(
    val text: String,
)

interface RdUsers {
    fun name(id: Long): String
}

class RdUsersImpl : RdUsers {
    override fun name(id: Long): String = "user-$id"
}

class RdClock(
    val label: String,
)

class RdUsersWithClock(
    private val clock: RdClock,
) : RdUsers {
    override fun name(id: Long): String = "${clock.label}-$id"
}

class RdMailer(
    val label: String,
)

class RdMissing

class RdSession(
    val id: Int,
) : AutoCloseable {
    var closed = false

    override fun close() {
        closed = true
    }
}

class RdResource : AutoCloseable {
    var closed = false

    override fun close() {
        closed = true
    }
}

/** A route declares the dependencies it needs and Ktor's container provides them (ADR-0008). */
class RouteDependenciesTest {
    @Test
    fun `a route receives the dependency that was registered`() =
        testApplication {
            application {
                dependencies { provide<RdUsers> { RdUsersImpl() } }
                installKastApi {
                    get<RdPath, RdOut, RdUsers>("/users/{id}") { path, users -> RdOut(users.name(path.id)) }
                }
            }
            assertEquals("""{"text":"user-7"}""", client.get("/users/7").bodyAsText())
        }

    @Test
    fun `the dependency is created once and every request gets the same instance`() {
        val created = AtomicInteger()
        val seen = mutableListOf<RdUsers>()
        testApplication {
            application {
                dependencies {
                    provide<RdUsers> {
                        created.incrementAndGet()
                        RdUsersImpl()
                    }
                }
                installKastApi {
                    get<NoInput, RdOut, RdUsers>("/same") { _, users ->
                        seen += users
                        RdOut("ok")
                    }
                }
            }
            repeat(3) { client.get("/same") }
        }
        assertEquals(1, created.get())
        assertEquals(3, seen.size)
        assertTrue(seen.all { it === seen.first() })
    }

    @Test
    fun `two dependencies arrive in the order they were declared`() =
        testApplication {
            application {
                dependencies {
                    provide<RdClock> { RdClock("clock") }
                    provide<RdMailer> { RdMailer("mailer") }
                }
                installKastApi {
                    get<NoInput, RdOut, RdClock, RdMailer>(
                        "/two",
                    ) { _, clock, mailer -> RdOut("${clock.label}+${mailer.label}") }
                    get<NoInput, RdOut, RdMailer, RdClock>("/swapped") { _, mailer, clock ->
                        RdOut("${mailer.label}+${clock.label}")
                    }
                }
            }
            assertEquals("""{"text":"clock+mailer"}""", client.get("/two").bodyAsText())
            assertEquals("""{"text":"mailer+clock"}""", client.get("/swapped").bodyAsText())
        }

    @Test
    fun `three dependencies arrive in the order they were declared`() =
        testApplication {
            application {
                dependencies {
                    provide<RdUsers> { RdUsersImpl() }
                    provide<RdClock> { RdClock("clock") }
                    provide<RdMailer> { RdMailer("mailer") }
                }
                installKastApi {
                    get<RdPath, RdOut, RdUsers, RdClock, RdMailer>("/three/{id}") { path, users, clock, mailer ->
                        RdOut("${users.name(path.id)}+${clock.label}+${mailer.label}")
                    }
                }
            }
            assertEquals("""{"text":"user-1+clock+mailer"}""", client.get("/three/1").bodyAsText())
        }

    @Test
    fun `every method can declare dependencies and keeps its default status`() =
        testApplication {
            application {
                dependencies { provide<RdClock> { RdClock("c") } }
                installKastApi {
                    get<NoInput, RdOut, RdClock>("/m") { _, clock -> RdOut("get-${clock.label}") }
                    post<RdBody, RdOut, RdClock>("/m") { body, clock -> RdOut("post-${body.name}-${clock.label}") }
                    put<RdBody, RdOut, RdClock>("/m") { body, clock -> RdOut("put-${body.name}-${clock.label}") }
                    patch<RdBody, RdOut, RdClock>("/m") { body, clock -> RdOut("patch-${body.name}-${clock.label}") }
                    delete<NoInput, RdOut, RdClock>("/m") { _, clock -> RdOut("delete-${clock.label}") }
                }
            }
            val json = ContentType.Application.Json
            val get = client.get("/m")
            assertEquals(HttpStatusCode.OK, get.status)
            assertEquals("""{"text":"get-c"}""", get.bodyAsText())
            val post =
                client.post("/m") {
                    contentType(json)
                    setBody("""{"name":"a"}""")
                }
            assertEquals(HttpStatusCode.Created, post.status)
            assertEquals("""{"text":"post-a-c"}""", post.bodyAsText())
            val put =
                client.put("/m") {
                    contentType(json)
                    setBody("""{"name":"b"}""")
                }
            assertEquals(HttpStatusCode.OK, put.status)
            assertEquals("""{"text":"put-b-c"}""", put.bodyAsText())
            val patch =
                client.patch("/m") {
                    contentType(json)
                    setBody("""{"name":"d"}""")
                }
            assertEquals(HttpStatusCode.OK, patch.status)
            assertEquals("""{"text":"patch-d-c"}""", patch.bodyAsText())
            val delete = client.delete("/m")
            assertEquals(HttpStatusCode.OK, delete.status)
            assertEquals("""{"text":"delete-c"}""", delete.bodyAsText())
        }

    @Test
    fun `a path value, a body and a dependency are read together`() =
        testApplication {
            application {
                dependencies { provide<RdUsers> { RdUsersImpl() } }
                installKastApi {
                    post<RdBodyWithId, RdOut, RdUsers>("/users/{id}/notes") { input, users ->
                        RdOut("${users.name(input.id)}:${input.note}")
                    }
                }
            }
            val response =
                client.post("/users/9/notes") {
                    contentType(ContentType.Application.Json)
                    setBody("""{"note":"hello"}""")
                }
            assertEquals(HttpStatusCode.Created, response.status)
            assertEquals("""{"text":"user-9:hello"}""", response.bodyAsText())
        }

    @Test
    fun `an input that fails validation never reaches the dependency`() {
        val calls = AtomicInteger()
        testApplication {
            application {
                dependencies { provide<RdUsers> { RdUsersImpl() } }
                installKastApi {
                    post<RdBody, RdOut, RdUsers>("/check") { body, _ ->
                        calls.incrementAndGet()
                        RdOut(body.name)
                    }
                }
            }
            val response =
                client.post("/check") {
                    contentType(ContentType.Application.Json)
                    setBody("{}")
                }
            assertEquals(HttpStatusCode.UnprocessableEntity, response.status)
        }
        assertEquals(0, calls.get())
    }

    @Test
    fun `the handler still has the KastCall receiver`() =
        testApplication {
            application {
                dependencies { provide<RdClock> { RdClock("c") } }
                installKastApi {
                    get<NoInput, RdOut, RdClock>("/receiver") { _, clock -> RdOut("${clock.label}-$language") }
                }
            }
            assertEquals("""{"text":"c-en"}""", client.get("/receiver").bodyAsText())
        }

    @Test
    fun `a dependency can be registered inside the KastApi block`() =
        testApplication {
            application {
                installKastApi {
                    dependencies { provide<RdUsers> { RdUsersImpl() } }
                    get<RdPath, RdOut, RdUsers>("/inside/{id}") { path, users -> RdOut(users.name(path.id)) }
                }
            }
            assertEquals("""{"text":"user-3"}""", client.get("/inside/3").bodyAsText())
        }

    @Test
    fun `the order between the registration and the route does not matter`() =
        testApplication {
            application {
                installKastApi {
                    get<RdPath, RdOut, RdUsers>("/late/{id}") { path, users -> RdOut(users.name(path.id)) }
                    dependencies { provide<RdUsers> { RdUsersImpl() } }
                }
            }
            assertEquals("""{"text":"user-5"}""", client.get("/late/5").bodyAsText())
        }

    @Test
    fun `a route inside a group can declare dependencies`() =
        testApplication {
            application {
                dependencies { provide<RdClock> { RdClock("g") } }
                installKastApi {
                    group("/api") {
                        get<NoInput, RdOut, RdClock>("/clock") { _, clock -> RdOut(clock.label) }
                    }
                }
            }
            assertEquals("""{"text":"g"}""", client.get("/api/clock").bodyAsText())
        }

    @Test
    fun `a get route with a dependency also answers HEAD`() =
        testApplication {
            application {
                dependencies { provide<RdClock> { RdClock("h") } }
                installKastApi { get<NoInput, RdOut, RdClock>("/head") { _, clock -> RdOut(clock.label) } }
            }
            val response = client.request("/head") { method = HttpMethod.Head }
            assertEquals(HttpStatusCode.OK, response.status)
        }

    private fun startupFailure(
        config: KastApiConfig = KastApiConfig(),
        block: KastApi.() -> Unit,
    ): String {
        val failure =
            assertFailsWith<KastApiConfigurationException> {
                testApplication {
                    application { installKastApi(config, block) }
                    startApplication()
                }
            }
        return failure.message.orEmpty()
    }

    private fun assertMentions(
        message: String,
        vararg fragments: String,
    ) {
        for (fragment in fragments) assertTrue(fragment in message, "expected '$fragment' in:\n$message")
    }

    @Test
    fun `a missing provider stops the application at startup and names the route and the dependency`() {
        val message = startupFailure { get<NoInput, RdOut, RdMissing>("/x") { _, _ -> RdOut("never") } }
        assertMentions(message, "GET /x", "RdMissing", "no provider")
    }

    @Test
    fun `every problem of every route is reported together`() {
        val message =
            startupFailure {
                dependencies { provide<RdClock> { RdClock("the only one that exists") } }
                get<NoInput, RdOut, RdClock>("/ok") { _, _ -> RdOut("ok") }
                get<NoInput, RdOut, RdMissing>("/a") { _, _ -> RdOut("a") }
                post<RdBody, RdOut, RdUsers>("/b") { _, _ -> RdOut("b") }
            }
        assertMentions(message, "GET /a", "RdMissing", "POST /b", "RdUsers", "2 configuration problems")
        assertTrue("/ok" !in message, "a route whose dependency exists must not be listed:\n$message")
    }

    @Test
    fun `a dependency that two routes need is reported for each route`() {
        val message =
            startupFailure {
                get<NoInput, RdOut, RdMissing>("/first") { _, _ -> RdOut("a") }
                get<NoInput, RdOut, RdMissing>("/second") { _, _ -> RdOut("b") }
            }
        assertMentions(message, "GET /first", "GET /second")
    }

    @Test
    fun `the route is named with its group prefix`() {
        val message = startupFailure { group("/api") { get<NoInput, RdOut, RdMissing>("/x") { _, _ -> RdOut("a") } } }
        assertMentions(message, "GET /api/x")
    }

    @Test
    fun `a provider that fails while it is created stops the application and says why`() {
        val message =
            startupFailure {
                dependencies { provide<RdClock> { error("no database") } }
                get<NoInput, RdOut, RdClock>("/x") { _, _ -> RdOut("never") }
            }
        assertMentions(message, "GET /x", "RdClock", "no database")
    }

    @Test
    fun `the check does not depend on validateOnStartup`() {
        val message =
            startupFailure(KastApiConfig { validateOnStartup = false }) {
                get<NoInput, RdOut, RdMissing>("/x") { _, _ -> RdOut("never") }
            }
        assertMentions(message, "GET /x", "RdMissing")
    }

    @Test
    fun `a provider registered after the route, in the same module, satisfies the check`() =
        testApplication {
            application {
                installKastApi { get<NoInput, RdOut, RdClock>("/late") { _, clock -> RdOut(clock.label) } }
                dependencies { provide<RdClock> { RdClock("declared last") } }
            }
            assertEquals("""{"text":"declared last"}""", client.get("/late").bodyAsText())
        }

    @Test
    fun `a dependency that is AutoCloseable is closed when the application stops`() {
        val resource = RdResource()
        testApplication {
            application {
                dependencies { provide<RdResource> { resource } }
                installKastApi { get<NoInput, RdOut, RdResource>("/r") { _, r -> RdOut("closed=${r.closed}") } }
            }
            assertEquals("""{"text":"closed=false"}""", client.get("/r").bodyAsText())
        }
        assertTrue(resource.closed)
    }

    @Test
    fun `an application without dependency routes does not install the container`() =
        testApplication {
            application {
                installKastApi { get<NoInput, RdOut>("/plain") { RdOut("plain") } }
                assertNull(pluginOrNull(DI))
            }
            assertEquals("""{"text":"plain"}""", client.get("/plain").bodyAsText())
        }

    @Test
    fun `kastTest setup overrides a dependency, and the old signature still works`() {
        kastTest(
            setup = { dependencies { provide<RdUsers> { FakeUsers() } } },
            block = {
                dependencies { provide<RdUsers> { RdUsersImpl() } }
                get<RdPath, RdOut, RdUsers>("/users/{id}") { path, users -> RdOut(users.name(path.id)) }
            },
        ) {
            assertEquals("""{"text":"fake-1"}""", client.get("/users/1").bodyAsText())
        }
        kastTest({ get<NoInput, RdOut>("/old") { RdOut("old") } }) {
            assertEquals("""{"text":"old"}""", client.get("/old").bodyAsText())
        }
    }

    @Test
    fun `every overload forwards its metadata to the document and hands over its dependencies in order`() =
        testApplication {
            application {
                dependencies {
                    provide<RdClock> { RdClock("c") }
                    provide<RdMailer> { RdMailer("m") }
                    provide<RdUsers> { RdUsersImpl() }
                }
                installKastApi {
                    get<NoInput, RdOut, RdClock>(
                        "/get1",
                        summary = "s-get1",
                        description = "d-get1",
                        tags = listOf("t-get1"),
                        status = 202,
                        errors = mapOf(404 to "e-get1"),
                    ) { _, a -> RdOut(a.label) }
                    get<NoInput, RdOut, RdClock, RdMailer>(
                        "/get2",
                        summary = "s-get2",
                        description = "d-get2",
                        tags = listOf("t-get2"),
                        status = 202,
                        errors = mapOf(404 to "e-get2"),
                    ) { _, a, b -> RdOut("${a.label}|${b.label}") }
                    get<NoInput, RdOut, RdClock, RdMailer, RdUsers>(
                        "/get3",
                        summary = "s-get3",
                        description = "d-get3",
                        tags = listOf("t-get3"),
                        status = 202,
                        errors = mapOf(404 to "e-get3"),
                    ) { _, a, b, u -> RdOut("${a.label}|${b.label}|${u.name(1)}") }
                    post<RdBody, RdOut, RdClock>(
                        "/post1",
                        summary = "s-post1",
                        description = "d-post1",
                        tags = listOf("t-post1"),
                        status = 202,
                        errors = mapOf(404 to "e-post1"),
                    ) { _, a -> RdOut(a.label) }
                    post<RdBody, RdOut, RdClock, RdMailer>(
                        "/post2",
                        summary = "s-post2",
                        description = "d-post2",
                        tags = listOf("t-post2"),
                        status = 202,
                        errors = mapOf(404 to "e-post2"),
                    ) { _, a, b -> RdOut("${a.label}|${b.label}") }
                    post<RdBody, RdOut, RdClock, RdMailer, RdUsers>(
                        "/post3",
                        summary = "s-post3",
                        description = "d-post3",
                        tags = listOf("t-post3"),
                        status = 202,
                        errors = mapOf(404 to "e-post3"),
                    ) { _, a, b, u -> RdOut("${a.label}|${b.label}|${u.name(1)}") }
                    put<RdBody, RdOut, RdClock>(
                        "/put1",
                        summary = "s-put1",
                        description = "d-put1",
                        tags = listOf("t-put1"),
                        status = 202,
                        errors = mapOf(404 to "e-put1"),
                    ) { _, a -> RdOut(a.label) }
                    put<RdBody, RdOut, RdClock, RdMailer>(
                        "/put2",
                        summary = "s-put2",
                        description = "d-put2",
                        tags = listOf("t-put2"),
                        status = 202,
                        errors = mapOf(404 to "e-put2"),
                    ) { _, a, b -> RdOut("${a.label}|${b.label}") }
                    put<RdBody, RdOut, RdClock, RdMailer, RdUsers>(
                        "/put3",
                        summary = "s-put3",
                        description = "d-put3",
                        tags = listOf("t-put3"),
                        status = 202,
                        errors = mapOf(404 to "e-put3"),
                    ) { _, a, b, u -> RdOut("${a.label}|${b.label}|${u.name(1)}") }
                    patch<RdBody, RdOut, RdClock>(
                        "/patch1",
                        summary = "s-patch1",
                        description = "d-patch1",
                        tags = listOf("t-patch1"),
                        status = 202,
                        errors = mapOf(404 to "e-patch1"),
                    ) { _, a -> RdOut(a.label) }
                    patch<RdBody, RdOut, RdClock, RdMailer>(
                        "/patch2",
                        summary = "s-patch2",
                        description = "d-patch2",
                        tags = listOf("t-patch2"),
                        status = 202,
                        errors = mapOf(404 to "e-patch2"),
                    ) { _, a, b -> RdOut("${a.label}|${b.label}") }
                    patch<RdBody, RdOut, RdClock, RdMailer, RdUsers>(
                        "/patch3",
                        summary = "s-patch3",
                        description = "d-patch3",
                        tags = listOf("t-patch3"),
                        status = 202,
                        errors = mapOf(404 to "e-patch3"),
                    ) { _, a, b, u -> RdOut("${a.label}|${b.label}|${u.name(1)}") }
                    delete<NoInput, RdOut, RdClock>(
                        "/delete1",
                        summary = "s-delete1",
                        description = "d-delete1",
                        tags = listOf("t-delete1"),
                        status = 202,
                        errors = mapOf(404 to "e-delete1"),
                    ) { _, a -> RdOut(a.label) }
                    delete<NoInput, RdOut, RdClock, RdMailer>(
                        "/delete2",
                        summary = "s-delete2",
                        description = "d-delete2",
                        tags = listOf("t-delete2"),
                        status = 202,
                        errors = mapOf(404 to "e-delete2"),
                    ) { _, a, b -> RdOut("${a.label}|${b.label}") }
                    delete<NoInput, RdOut, RdClock, RdMailer, RdUsers>(
                        "/delete3",
                        summary = "s-delete3",
                        description = "d-delete3",
                        tags = listOf("t-delete3"),
                        status = 202,
                        errors = mapOf(404 to "e-delete3"),
                    ) { _, a, b, u -> RdOut("${a.label}|${b.label}|${u.name(1)}") }
                }
            }
            val document = Json.parseToJsonElement(client.get("/openapi.json").bodyAsText()).jsonObject
            val paths = document.getValue("paths").jsonObject
            val expected =
                listOf(
                    "get" to 1,
                    "get" to 2,
                    "get" to 3,
                    "post" to 1,
                    "post" to 2,
                    "post" to 3,
                    "put" to 1,
                    "put" to 2,
                    "put" to 3,
                    "patch" to 1,
                    "patch" to 2,
                    "patch" to 3,
                    "delete" to 1,
                    "delete" to 2,
                    "delete" to 3,
                )
            val answers = mapOf(1 to "c", 2 to "c|m", 3 to "c|m|user-1")
            for ((method, count) in expected) {
                val name = "$method$count"
                val operation =
                    paths
                        .getValue("/$name")
                        .jsonObject
                        .getValue(method)
                        .jsonObject
                assertEquals("s-$name", operation.getValue("summary").jsonPrimitive.content, name)
                assertEquals("d-$name", operation.getValue("description").jsonPrimitive.content, name)
                assertEquals(
                    listOf("t-$name"),
                    operation.getValue("tags").jsonArray.map { it.jsonPrimitive.content },
                    name,
                )
                val responses = operation.getValue("responses").jsonObject
                assertTrue("202" in responses, "$name must document the declared status")
                assertEquals(
                    "e-$name",
                    responses
                        .getValue("404")
                        .jsonObject
                        .getValue("description")
                        .jsonPrimitive.content,
                    name,
                )
                val response =
                    client.request("/$name") {
                        this.method = HttpMethod.parse(method.uppercase())
                        if (method in setOf("post", "put", "patch")) {
                            contentType(ContentType.Application.Json)
                            setBody("""{"name":"a"}""")
                        }
                    }
                assertEquals(HttpStatusCode.Accepted, response.status, name)
                assertEquals("""{"text":"${answers.getValue(count)}"}""", response.bodyAsText(), name)
            }
        }

    @Test
    fun `the overloads with two and three dependencies keep the default status of their method`() =
        testApplication {
            application {
                dependencies {
                    provide<RdClock> { RdClock("c") }
                    provide<RdMailer> { RdMailer("m") }
                    provide<RdUsers> { RdUsersImpl() }
                }
                installKastApi {
                    get<NoInput, RdOut, RdClock, RdMailer>("/dget2") { _, _, _ -> RdOut("x") }
                    get<NoInput, RdOut, RdClock, RdMailer, RdUsers>("/dget3") { _, _, _, _ -> RdOut("x") }
                    post<RdBody, RdOut, RdClock, RdMailer>("/dpost2") { _, _, _ -> RdOut("x") }
                    post<RdBody, RdOut, RdClock, RdMailer, RdUsers>("/dpost3") { _, _, _, _ -> RdOut("x") }
                    put<RdBody, RdOut, RdClock, RdMailer>("/dput2") { _, _, _ -> RdOut("x") }
                    put<RdBody, RdOut, RdClock, RdMailer, RdUsers>("/dput3") { _, _, _, _ -> RdOut("x") }
                    patch<RdBody, RdOut, RdClock, RdMailer>("/dpatch2") { _, _, _ -> RdOut("x") }
                    patch<RdBody, RdOut, RdClock, RdMailer, RdUsers>("/dpatch3") { _, _, _, _ -> RdOut("x") }
                    delete<NoInput, RdOut, RdClock, RdMailer>("/ddelete2") { _, _, _ -> RdOut("x") }
                    delete<NoInput, RdOut, RdClock, RdMailer, RdUsers>("/ddelete3") { _, _, _, _ -> RdOut("x") }
                }
            }
            for ((method, count) in listOf(
                "get" to 2,
                "get" to 3,
                "post" to 2,
                "post" to 3,
                "put" to 2,
                "put" to 3,
                "patch" to 2,
                "patch" to 3,
                "delete" to 2,
                "delete" to 3,
            )) {
                val response =
                    client.request("/d$method$count") {
                        this.method = HttpMethod.parse(method.uppercase())
                        if (method in setOf("post", "put", "patch")) {
                            contentType(ContentType.Application.Json)
                            setBody("""{"name":"a"}""")
                        }
                    }
                val expected = if (method == "post") HttpStatusCode.Created else HttpStatusCode.OK
                assertEquals(expected, response.status, "$method with $count dependencies")
            }
        }

    @Test
    fun `the dependencies are not part of the OpenAPI contract`() =
        testApplication {
            application {
                dependencies { provide<RdClock> { RdClock("c") } }
                installKastApi { get<RdPath, RdOut, RdClock>("/users/{id}") { path, _ -> RdOut("${path.id}") } }
            }
            val document = client.get("/openapi.json").bodyAsText()
            val operation =
                Json
                    .parseToJsonElement(document)
                    .jsonObject
                    .getValue("paths")
                    .jsonObject
                    .getValue("/users/{id}")
                    .jsonObject
                    .getValue("get")
                    .jsonObject
            val parameters =
                operation
                    .getValue(
                        "parameters",
                    ).jsonArray
                    .map {
                        it.jsonObject
                            .getValue("name")
                            .jsonPrimitive.content
                    }
            assertEquals(listOf("id"), parameters)
            assertTrue("RdClock" !in document, "a dependency type must not appear in the document")
        }

    @Test
    fun `a factory can be the dependency, to get something new on each request`() {
        val created = AtomicInteger()
        val sessions = mutableListOf<RdSession>()
        testApplication {
            application {
                dependencies {
                    provide<() -> RdSession> {
                        {
                            RdSession(created.incrementAndGet()).also { sessions += it }
                        }
                    }
                }
                installKastApi {
                    get<NoInput, RdOut, () -> RdSession>("/session") { _, newSession ->
                        newSession().use { RdOut("session-${it.id}") }
                    }
                }
            }
            assertEquals("""{"text":"session-1"}""", client.get("/session").bodyAsText())
            assertEquals("""{"text":"session-2"}""", client.get("/session").bodyAsText())
        }
        assertEquals(2, sessions.size)
        assertTrue(sessions.all { it.closed }, "the handler closes what it creates")
    }

    @Test
    fun `a provider registered with a constructor reference works`() =
        testApplication {
            application {
                dependencies {
                    provide<RdClock> { RdClock("from-the-container") }
                    provide<RdUsers>(::RdUsersWithClock)
                }
                installKastApi {
                    get<RdPath, RdOut, RdUsers>("/ref/{id}") { path, users -> RdOut(users.name(path.id)) }
                }
            }
            assertEquals("""{"text":"from-the-container-4"}""", client.get("/ref/4").bodyAsText())
        }

    @Test
    fun `the same instance is shared by two routes`() {
        val seen = mutableListOf<RdClock>()
        testApplication {
            application {
                dependencies { provide<RdClock> { RdClock("shared") } }
                installKastApi {
                    get<NoInput, RdOut, RdClock>("/one") { _, clock ->
                        seen += clock
                        RdOut("1")
                    }
                    get<NoInput, RdOut, RdClock>("/two") { _, clock ->
                        seen += clock
                        RdOut("2")
                    }
                }
            }
            client.get("/one")
            client.get("/two")
        }
        assertEquals(2, seen.size)
        assertSame(seen[0], seen[1])
    }
}

@Serializable
data class RdBodyWithId(
    val id: Long,
    val note: String,
)

class FakeUsers : RdUsers {
    override fun name(id: Long): String = "fake-$id"
}
