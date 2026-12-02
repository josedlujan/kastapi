package dev.kastapi.errors

import dev.kastapi.ErrorMessages

/** The language chosen for one request: its tag (as in `languages`) and its messages. */
internal class RequestLanguage(
    val tag: String,
    val messages: ErrorMessages,
)

/**
 * The languages that the application offers and how a request's `Accept-Language` picks one of them (ADR-0007).
 *
 * The tags in [languages] and [defaultLanguage] are already in lower case (`KastApiConfig` normalizes them).
 */
internal class LanguageCatalog(
    private val languages: Map<String, ErrorMessages>,
    defaultLanguage: String,
) {
    private val default = RequestLanguage(defaultLanguage, languages.getValue(defaultLanguage))

    /** `true` when there is more than one language: only then do the responses say which one they use. */
    val negotiates: Boolean = languages.size > 1

    /** The language for a request with this `Accept-Language` header, or the default one. */
    fun resolve(acceptLanguage: String?): RequestLanguage {
        if (!negotiates || acceptLanguage.isNullOrBlank()) return default
        for (range in parseRanges(acceptLanguage)) {
            if (range.quality <= 0.0) continue
            if (range.tag == WILDCARD) return default
            languages[range.tag]?.let { return RequestLanguage(range.tag, it) }
            // `es-MX` falls back to `es`.
            val primary = range.tag.substringBefore('-')
            if (primary != range.tag) languages[primary]?.let { return RequestLanguage(primary, it) }
        }
        return default
    }
}

private class LanguageRange(
    val tag: String,
    val quality: Double,
)

private const val WILDCARD = "*"

/** `Accept-Language` is written by the client: only this many characters and this many ranges are looked at. */
private const val MAX_HEADER_LENGTH = 1024
private const val MAX_RANGES = 32
private const val MAX_TAG_LENGTH = 35
private const val MAX_QUALITY_LENGTH = 8

/**
 * The ranges of [header] in order of quality, highest first; a tie keeps the order of the header.
 * A range that is malformed is skipped. The work is linear in the (limited) length of the header.
 */
private fun parseRanges(header: String): List<LanguageRange> =
    header
        .take(MAX_HEADER_LENGTH)
        .splitToSequence(',')
        .take(MAX_RANGES)
        .mapNotNull { parseRange(it) }
        .sortedByDescending { it.quality }
        .toList()

private fun parseRange(item: String): LanguageRange? {
    val parts = item.split(';')
    val tag = parts[0].trim().lowercase()
    if (!isLanguageTag(tag)) return null
    var quality = 1.0
    for (index in 1 until parts.size) {
        val parameter = parts[index].trim()
        if (parameter.length < 2 || parameter[0].lowercaseChar() != 'q') continue
        val rest = parameter.substring(1).trimStart()
        if (!rest.startsWith('=')) continue
        // The first `q` is the one that counts; one that cannot be read makes the whole range unusable.
        return parseQuality(rest.substring(1).trim())?.let { LanguageRange(tag, it) }
    }
    return LanguageRange(tag, quality)
}

/** A language tag in lower case, or `*`. */
private fun isLanguageTag(tag: String): Boolean =
    tag == WILDCARD ||
        (
            tag.isNotEmpty() &&
                tag.length <= MAX_TAG_LENGTH &&
                tag.first() != '-' &&
                tag.last() != '-' &&
                tag.all { it in 'a'..'z' || it in '0'..'9' || it == '-' }
        )

/** Digits with at most one dot, clamped to 1; anything else (`abc`, `1e3`, `NaN`, an empty text) is not a quality. */
private fun parseQuality(text: String): Double? {
    if (text.isEmpty() || text.length > MAX_QUALITY_LENGTH) return null
    if (!text.all { it in '0'..'9' || it == '.' } || text.count { it == '.' } > 1 || text == ".") return null
    return text.toDoubleOrNull()?.coerceAtMost(1.0)
}
