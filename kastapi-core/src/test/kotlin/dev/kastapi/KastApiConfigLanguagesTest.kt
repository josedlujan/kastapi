package dev.kastapi

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotEquals
import kotlin.test.assertSame
import kotlin.test.assertTrue

/** The `languages` and `defaultLanguage` settings (ADR-0007). */
class KastApiConfigLanguagesTest {
    @Test
    fun `the default configuration has English and Spanish and English is the default`() {
        val config = KastApiConfig()
        assertEquals(setOf("en", "es"), config.languages.keys)
        assertEquals("en", config.defaultLanguage)
        assertTrue(config.languages.getValue("es") is SpanishErrorMessages)
    }

    @Test
    fun `two default configurations are equal and share the same messages`() {
        val first = KastApiConfig()
        val second = KastApiConfig()
        assertEquals(first, second)
        assertEquals(first.hashCode(), second.hashCode())
        assertSame(first.languages.getValue("es"), second.languages.getValue("es"))
    }

    @Test
    fun `the old named-argument form keeps the default languages`() {
        @Suppress("DEPRECATION_ERROR")
        val config = KastApiConfig(docsPath = "/help")
        assertEquals(KastApiConfig().languages, config.languages)
        assertEquals("en", config.defaultLanguage)
    }

    @Test
    fun `the languages and the default language can be set`() {
        val french = object : ErrorMessages() {}
        val config =
            KastApiConfig {
                languages = mapOf("en" to ErrorMessages(), "fr" to french)
                defaultLanguage = "fr"
            }
        assertEquals(setOf("en", "fr"), config.languages.keys)
        assertSame(french, config.languages.getValue("fr"))
        assertEquals("fr", config.defaultLanguage)
    }

    @Test
    fun `the languages must not be empty`() {
        assertFailsWith<IllegalArgumentException> { KastApiConfig { languages = emptyMap() } }
    }

    @Test
    fun `the default language must be one of the languages`() {
        assertFailsWith<IllegalArgumentException> { KastApiConfig { defaultLanguage = "fr" } }
        assertFailsWith<IllegalArgumentException> {
            KastApiConfig { languages = mapOf("es" to SpanishErrorMessages()) }
        }
    }

    @Test
    fun `a language tag must be a valid tag`() {
        for (tag in listOf("", " ", "e s", "es_MX", "es;q=1", "*", "a".repeat(36))) {
            assertFailsWith<IllegalArgumentException>("'$tag' must be rejected") {
                KastApiConfig {
                    languages = mapOf("en" to ErrorMessages(), tag to ErrorMessages())
                }
            }
        }
    }

    @Test
    fun `a regional tag is accepted`() {
        val config = KastApiConfig { languages = mapOf("en" to ErrorMessages(), "pt-BR" to ErrorMessages()) }
        assertTrue("pt-br" in config.languages)
    }

    @Test
    fun `tags are kept in lower case and two that differ only in case are rejected`() {
        val config =
            KastApiConfig {
                languages = mapOf("EN" to ErrorMessages())
                defaultLanguage = "en"
            }
        assertEquals(setOf("en"), config.languages.keys)
        assertFailsWith<IllegalArgumentException> {
            KastApiConfig { languages = mapOf("en" to ErrorMessages(), "EN" to ErrorMessages()) }
        }
    }

    @Test
    fun `the default language is compared without regard to case`() {
        val config = KastApiConfig { defaultLanguage = "ES" }
        assertEquals("es", config.defaultLanguage)
    }

    @Test
    fun `changing the map afterwards does not change the configuration`() {
        val map = mutableMapOf("en" to ErrorMessages())
        val config = KastApiConfig { languages = map }
        map["fr"] = ErrorMessages()
        assertEquals(setOf("en"), config.languages.keys)
    }

    @Test
    fun `equals and toString take the languages into account`() {
        val one = KastApiConfig { languages = mapOf("en" to ErrorMessages()) }
        assertNotEquals(KastApiConfig(), one)
        assertNotEquals(KastApiConfig(), KastApiConfig { defaultLanguage = "es" })
        assertTrue("defaultLanguage=en" in KastApiConfig().toString())
        assertTrue("languages=[en, es]" in KastApiConfig().toString())
    }
}
