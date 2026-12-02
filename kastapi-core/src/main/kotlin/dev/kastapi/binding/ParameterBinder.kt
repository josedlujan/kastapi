package dev.kastapi.binding

import dev.kastapi.ErrorMessages
import dev.kastapi.NoInput
import dev.kastapi.errors.ErrorCode
import dev.kastapi.errors.ErrorDetail
import dev.kastapi.errors.ErrorLocation
import io.ktor.http.BadContentTypeFormatException
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.server.request.receiveChannel
import io.ktor.server.routing.RoutingCall
import io.ktor.utils.io.readBuffer
import kotlinx.io.readByteArray
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/** Result of building a route's input. */
internal sealed interface BindingResult {
    class Success(
        val input: Any?,
    ) : BindingResult

    class Failure(
        val errors: List<ErrorDetail>,
    ) : BindingResult

    /** The body is not valid JSON (400). */
    data object MalformedJson : BindingResult

    /** The body exceeds `maxBodyBytes` (413). */
    data object PayloadTooLarge : BindingResult

    /** The body is not JSON encoded in UTF-8 according to its `Content-Type` (415). */
    class UnsupportedMediaType(
        val message: String,
    ) : BindingResult
}

/**
 * Builds the route's input: assembles a `JsonObject` with the path, query and body values, validates it
 * against the descriptor and decodes it with the input's serializer (ADR-0002).
 * Collects all the errors, not just the first one.
 */
@OptIn(ExperimentalSerializationApi::class)
internal suspend fun RoutePlan.bind(
    call: RoutingCall,
    json: Json,
    maxBodyBytes: Long,
    messages: ErrorMessages,
): BindingResult {
    if (noInput) return BindingResult.Success(NoInput)

    val urlValues = mutableMapOf<String, JsonElement>()
    val errors = mutableListOf<ErrorDetail>()

    for (param in params) {
        val raw =
            when (param.location) {
                ParamLocation.PATH -> call.pathParameters.getAll(param.wireName)
                ParamLocation.QUERY -> call.request.queryParameters.getAll(param.wireName)
                ParamLocation.HEADER -> call.request.headers.getAll(param.wireName)
                ParamLocation.COOKIE -> call.request.cookies[param.wireName]?.let { listOf(it) }
            }

        if (raw.isNullOrEmpty()) {
            bindAbsent(param, urlValues, errors, messages)
        } else {
            bindPresent(param, raw, urlValues, errors, messages)
        }
    }

    val merged = mutableMapOf<String, JsonElement>()
    if (hasBody) {
        val mediaTypeProblem = mediaTypeProblem(call.request.headers[HttpHeaders.ContentType], messages)
        val declared = call.request.headers[HttpHeaders.ContentLength]?.toLongOrNull()
        // A declared body with the wrong type is rejected without reading it.
        if (mediaTypeProblem != null && declared != null && declared > 0) {
            return BindingResult.UnsupportedMediaType(mediaTypeProblem)
        }
        val bytes = call.readBodyBytes(maxBodyBytes, declared)
        // An empty body is treated as `{}` whatever its type; anything else must be JSON in UTF-8.
        if (mediaTypeProblem != null && (bytes == null || bytes.isNotEmpty())) {
            return BindingResult.UnsupportedMediaType(mediaTypeProblem)
        }
        if (bytes == null) return BindingResult.PayloadTooLarge
        val body = parseBody(String(bytes, Charsets.UTF_8), json) ?: return BindingResult.MalformedJson
        val ignoreUnknownKeys = json.configuration.ignoreUnknownKeys
        errors += validateBody(serializer.descriptor, body, nonBodyNames, ignoreUnknownKeys, rules, messages)
        if (body is JsonObject) {
            // The path, the headers and the cookies win: the properties that come from them are discarded from the body.
            body.filterKeys { it !in nonBodyNames }.forEach { (key, value) -> merged[key] = value }
        }
        bodyNullables.forEach { merged.putIfAbsent(it, JsonNull) }
    }

    if (errors.isNotEmpty()) return BindingResult.Failure(errors)
    merged.putAll(urlValues)
    return decode(JsonObject(merged), json, messages)
}

/**
 * Reads the body without ever loading more than [maxBodyBytes] bytes into memory; returns `null` if it exceeds that.
 * With a known `Content-Length` ([declared]) it is rejected before reading; without it (chunked) it reads up to
 * `maxBodyBytes + 1`.
 */
private suspend fun RoutingCall.readBodyBytes(
    maxBodyBytes: Long,
    declared: Long?,
): ByteArray? {
    if (declared != null && declared > maxBodyBytes) return null
    val bytes = receiveChannel().readBuffer(maxBodyBytes + 1).readByteArray()
    return if (bytes.size > maxBodyBytes) null else bytes
}

/** Longest `Content-Type` value echoed back in an error message. */
private const val MAX_ECHOED_HEADER = 80

/**
 * Why a request's [header] (its `Content-Type`, or `null` if it has none) is not acceptable for a JSON body, or `null`
 * if it is: `application/json` or any
 * structured JSON type such as `application/problem+json`, in any case, and with no `charset` or `charset=utf-8`.
 */
internal fun mediaTypeProblem(
    header: String?,
    messages: ErrorMessages = ErrorMessages(),
): String? {
    if (header == null) return messages.contentTypeNotJson(null)
    val type =
        try {
            ContentType.parse(header)
        } catch (_: BadContentTypeFormatException) {
            return messages.contentTypeNotJson(printable(header))
        }
    val isJson =
        type.contentType.equals("application", ignoreCase = true) &&
            (
                type.contentSubtype.equals("json", ignoreCase = true) ||
                    type.contentSubtype.endsWith("+json", ignoreCase = true)
            )
    if (!isJson) return messages.contentTypeNotJson(printable(header))
    val charset = type.parameter("charset")?.trim()?.trim('"')
    if (charset != null &&
        !charset.equals("utf-8", ignoreCase = true)
    ) {
        return messages.contentTypeNotUtf8(printable(charset))
    }
    return null
}

/** A request-controlled value made safe to echo: control characters removed and the length limited. */
private fun printable(value: String): String {
    val clean = value.filter { it >= ' ' && it != '\u007f' }
    return if (clean.length > MAX_ECHOED_HEADER) clean.take(MAX_ECHOED_HEADER) + "..." else clean
}

/** An empty body is treated as `{}`; returns `null` if it is not valid JSON. */
private fun parseBody(
    text: String,
    json: Json,
): JsonElement? =
    if (text.isBlank()) {
        JsonObject(emptyMap())
    } else {
        try {
            json.parseToJsonElement(text)
        } catch (_: SerializationException) {
            null
        }
    }

private fun RoutePlan.decode(
    element: JsonObject,
    json: Json,
    messages: ErrorMessages,
): BindingResult =
    try {
        BindingResult.Success(json.decodeFromJsonElement(serializer, element))
    } catch (_: SerializationException) {
        // Last resort: the validator did not detect the problem (uncommon types).
        val location = if (hasBody) ErrorLocation.BODY else ErrorLocation.QUERY
        BindingResult.Failure(listOf(ErrorDetail(location, "", ErrorCode.TYPE, messages.invalidBody)))
    }

private fun bindAbsent(
    param: ParamSpec,
    values: MutableMap<String, JsonElement>,
    errors: MutableList<ErrorDetail>,
    messages: ErrorMessages,
) {
    // With a default value it is omitted: the decoder applies it.
    if (param.hasDefault) return

    if (param.nullable) {
        values[param.name] = JsonNull
    } else {
        errors += ErrorDetail(param.location.label, param.wireName, ErrorCode.REQUIRED, messages.required)
    }
}

private fun RoutePlan.bindPresent(
    param: ParamSpec,
    raw: List<String>,
    values: MutableMap<String, JsonElement>,
    errors: MutableList<ErrorDetail>,
    messages: ErrorMessages,
) {
    if (!param.isList) {
        val element = convert(param, raw.first())
        if (element == null) {
            errors += typeError(param, param.wireName, raw.first(), messages)
        } else {
            values[param.name] = element
            checkRules(param, element, errors, messages)
        }
        return
    }

    val converted = raw.map { convert(param, it) }
    if (converted.all { it != null }) {
        val array = JsonArray(converted.filterNotNull())
        values[param.name] = array
        checkRules(param, array, errors, messages)
    } else {
        converted.forEachIndexed { index, element ->
            if (element == null) errors += typeError(param, "${param.wireName}[$index]", raw[index], messages)
        }
    }
}

/** Applies the validation annotations to an already converted path, query, header or cookie value. */
private fun RoutePlan.checkRules(
    param: ParamSpec,
    value: JsonElement,
    errors: MutableList<ErrorDetail>,
    messages: ErrorMessages,
) {
    for (rule in rules.rulesOf(serializer.descriptor, param.index)) {
        val violation = rule.check(value, messages) ?: continue
        // Where the value can be a secret (a header, a cookie), the error does not repeat it.
        val echoed = if (param.location.echoesValue) value as? JsonPrimitive else null
        errors += ErrorDetail(param.location.label, param.wireName, violation.code, violation.message, echoed)
    }
}

private fun typeError(
    param: ParamSpec,
    field: String,
    text: String,
    messages: ErrorMessages,
): ErrorDetail =
    ErrorDetail(
        param.location.label,
        field,
        ErrorCode.TYPE,
        expectedTypeMessage(param, messages),
        if (param.location.echoesValue) JsonPrimitive(text) else null,
    )

private fun expectedTypeMessage(
    param: ParamSpec,
    messages: ErrorMessages,
): String =
    when (param.scalar) {
        ScalarType.STRING -> messages.expectedText
        ScalarType.INT, ScalarType.LONG -> messages.expectedInteger
        ScalarType.DOUBLE -> messages.expectedDecimal
        ScalarType.BOOLEAN -> messages.expectedBoolean
        ScalarType.ENUM -> messages.expectedOneOf(param.enumNames)
    }

/** Converts [text] to the type of [param]; returns `null` if it is not valid. */
private fun convert(
    param: ParamSpec,
    text: String,
): JsonElement? =
    when (param.scalar) {
        ScalarType.STRING -> JsonPrimitive(text)
        ScalarType.INT -> text.toIntOrNull()?.let { JsonPrimitive(it) }
        ScalarType.LONG -> text.toLongOrNull()?.let { JsonPrimitive(it) }
        ScalarType.DOUBLE -> text.toDoubleOrNull()?.takeIf { it.isFinite() }?.let { JsonPrimitive(it) }
        ScalarType.BOOLEAN -> text.toBooleanStrictOrNull()?.let { JsonPrimitive(it) }
        ScalarType.ENUM -> if (text in param.enumNames) JsonPrimitive(text) else null
    }
