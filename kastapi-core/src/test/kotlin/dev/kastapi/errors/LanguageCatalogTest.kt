package dev.kastapi.errors

import dev.kastapi.ErrorMessages
import dev.kastapi.SpanishErrorMessages
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertSame
import kotlin.test.assertTrue
import kotlin.time.measureTime

/** How `Accept-Language` chooses a language (ADR-0007). */
class LanguageCatalogTest {
    private val english = ErrorMessages()
    private val spanish = SpanishErrorMessages()
    private val brazilian = object : ErrorMessages() {}
    private val catalog =
        LanguageCatalog(mapOf("en" to english, "es" to spanish, "pt-br" to brazilian), defaultLanguage = "en")

    private fun tag(header: String?): String = catalog.resolve(header).tag

    @Test
    fun `no header gives the default language`() {
        assertEquals("en", tag(null))
        assertEquals("en", tag(""))
        assertEquals("en", tag("   "))
    }

    @Test
    fun `the messages belong to the chosen language`() {
        assertSame(spanish, catalog.resolve("es").messages)
        assertSame(english, catalog.resolve("en").messages)
        assertSame(english, catalog.resolve(null).messages)
    }

    @Test
    fun `a language is matched without regard to case`() {
        assertEquals("es", tag("ES"))
        assertEquals("pt-br", tag("PT-br"))
    }

    @Test
    fun `a regional tag falls back to its language`() {
        assertEquals("es", tag("es-MX"))
        assertEquals("en", tag("en-US"))
    }

    @Test
    fun `an exact tag wins over its language`() {
        assertEquals("pt-br", tag("pt-BR"))
    }

    @Test
    fun `a language that is not available falls back to the default`() {
        assertEquals("en", tag("fr"))
        assertEquals("en", tag("pt"))
        assertEquals("en", tag("pt-PT"))
    }

    @Test
    fun `the quality values decide the order`() {
        assertEquals("es", tag("en;q=0.3,es;q=0.9"))
        assertEquals("en", tag("en;q=0.9,es;q=0.3"))
        assertEquals("es", tag("fr,es;q=0.8,en;q=0.5"))
    }

    @Test
    fun `a tie keeps the order of the header`() {
        assertEquals("es", tag("es,en"))
        assertEquals("en", tag("en,es"))
    }

    @Test
    fun `a range with quality zero is not acceptable`() {
        assertEquals("en", tag("es;q=0"))
        assertEquals("en", tag("es;q=0,en"))
        assertEquals("es", tag("en;q=0,es"))
    }

    @Test
    fun `a wildcard gives the default language`() {
        assertEquals("en", tag("*"))
        assertEquals("es", tag("es,*;q=0.1"))
        assertEquals("en", tag("*;q=0.5,es;q=0.4"))
    }

    @Test
    fun `a quality that cannot be read ignores that range`() {
        assertEquals("en", tag("es;q=abc,en"))
        assertEquals("es", tag("en;q=,es"))
    }

    @Test
    fun `a quality above one counts as one`() {
        assertEquals("es", tag("en;q=0.9,es;q=5"))
        // Both count as one, so the order of the header decides.
        assertEquals("en", tag("en,es;q=5"))
    }

    @Test
    fun `spaces and unknown parameters are tolerated`() {
        assertEquals("es", tag("  fr ; q=0.9 , es ; q=0.8 ; level=1"))
    }

    @Test
    fun `a malformed range is skipped`() {
        assertEquals("es", tag("!!!,es"))
        assertEquals("es", tag(",,,es"))
        assertEquals("en", tag("es_MX"))
        assertEquals("en", tag("a".repeat(500)))
    }

    @Test
    fun `a header is read only up to a limit of characters`() {
        // `es` is the second range, but it starts after the 1024th character, so it is not seen.
        assertEquals("en", tag("a".repeat(1_100) + ",es"))
        assertEquals("es", tag("a".repeat(900) + ",es"))
    }

    @Test
    fun `a header with a huge number of ranges is processed in bounded time`() {
        val header = ",".repeat(200_000) + "es;q=;q=;q=" + ";".repeat(50_000)
        val elapsed = measureTime { assertEquals("en", tag(header)) }
        assertTrue(elapsed.inWholeMilliseconds < 1_000, "took $elapsed")
    }

    @Test
    fun `only the first ranges count`() {
        val header = (1..60).joinToString(",") { "x$it" } + ",es"
        assertEquals("en", tag(header))
    }

    @Test
    fun `the language is negotiated only when there is more than one`() {
        assertTrue(catalog.negotiates)
        assertFalse(LanguageCatalog(mapOf("en" to english), "en").negotiates)
    }

    @Test
    fun `with a single language the header is ignored`() {
        val single = LanguageCatalog(mapOf("en" to english), "en")
        assertEquals("en", single.resolve("es").tag)
    }

    @Test
    fun `the default language can be another one`() {
        val spanishFirst = LanguageCatalog(mapOf("en" to english, "es" to spanish), defaultLanguage = "es")
        assertEquals("es", spanishFirst.resolve(null).tag)
        assertEquals("es", spanishFirst.resolve("fr").tag)
        assertEquals("en", spanishFirst.resolve("en").tag)
    }
}
