package dev.kastapi

/**
 * The texts that KastAPI puts in the `message` of an error response: the summary of the error and the message of
 * each detail. The values here are the English ones.
 *
 * To answer in another language, extend this class, override the texts you translate and register it in
 * [KastApiConfig.languages]. Every member has an English default, so a language only has to override what it changes
 * and a text added in a future version does not break it:
 *
 * ```kotlin
 * class Portuguese : ErrorMessages() {
 *     override val required: String get() = "é obrigatório"
 *     override fun min(value: Long): String = "deve ser maior ou igual a $value"
 * }
 *
 * KastApiConfig {
 *     languages = mapOf("en" to ErrorMessages(), "pt" to Portuguese())
 * }
 * ```
 *
 * The `error`, `code`, `field` and `location` of a response are never translated, because clients rely on them. The
 * message of an [HttpError] is the one you write, and the startup problems, the log and the OpenAPI document stay in
 * English.
 *
 * An instance is shared by all the requests, so it must not keep any state.
 */
public open class ErrorMessages {
    /** A required value is missing. */
    public open val required: String get() = "is required"

    /** A value is `null` where it must not be. */
    public open val notNull: String get() = "must not be null"

    /** `@NotBlank` failed. */
    public open val notBlank: String get() = "must not be blank"

    /** `@Email` failed. */
    public open val email: String get() = "must be a valid email address"

    /** `@Pattern` failed, or its length or time limit was exceeded. */
    public open val pattern: String get() = "does not match the required format"

    /** The body has a property that the input does not have. */
    public open val unknownField: String get() = "unknown field"

    /** The value must be text. */
    public open val expectedText: String get() = "must be a string"

    /** The value must be an integer. */
    public open val expectedInteger: String get() = "must be an integer"

    /** The value must be a decimal number. */
    public open val expectedDecimal: String get() = "must be a decimal number"

    /** The value must be `true` or `false`. */
    public open val expectedBoolean: String get() = "must be true or false"

    /** The value must be a JSON object. */
    public open val expectedObject: String get() = "must be an object"

    /** The value must be a JSON array. */
    public open val expectedArray: String get() = "must be an array"

    /** Summary of a `500`. */
    public open val internalError: String get() = "Internal server error"

    /** Summary of a `400`: the body is not valid JSON. */
    public open val malformedJson: String get() = "The request body is not valid JSON"

    /** The body is valid JSON but could not be decoded into the input. */
    public open val invalidBody: String get() = "The request body could not be interpreted"

    /** Summary of a `415`: the `Content-Type` is not JSON. [received] is the (shortened) header, or `null` if missing. */
    public open fun contentTypeNotJson(received: String?): String =
        if (received == null) {
            "Content-Type must be application/json, but the header is missing"
        } else {
            "Content-Type must be application/json, but was $received"
        }

    /** Summary of a `415`: the `Content-Type` declares a [charset] other than UTF-8. */
    public open fun contentTypeNotUtf8(charset: String): String =
        "Content-Type must be application/json encoded in UTF-8, but the charset was $charset"

    /** Summary of a `413`: the body is larger than [maxBodyBytes]. */
    public open fun payloadTooLarge(maxBodyBytes: Long): String =
        "The request body exceeds the maximum of $maxBodyBytes bytes"

    /** The value must be one of [values] (the names of an enum). */
    public open fun expectedOneOf(values: Collection<String>): String = "must be one of: ${values.joinToString(", ")}"

    /** `@Min` failed. */
    public open fun min(value: Long): String = "must be greater than or equal to $value"

    /** `@Max` failed. */
    public open fun max(value: Long): String = "must be less than or equal to $value"

    /**
     * `@Length` failed on a text. [min] is 0 when there is no minimum and [max] is [Int.MAX_VALUE] when there is no
     * maximum; the three cases (both, only a minimum, only a maximum) are the ones the English default tells apart.
     */
    public open fun textLength(
        min: Int,
        max: Int,
    ): String = englishLength(min, max, "characters")

    /** `@Length` failed on a list; see [textLength] for the meaning of [min] and [max]. */
    public open fun listLength(
        min: Int,
        max: Int,
    ): String = englishLength(min, max, "items")

    /** Summary of a `404`. */
    public open fun notFound(
        method: String,
        path: String,
    ): String = "Route $method $path does not exist"

    /** Summary of a `405`. */
    public open fun methodNotAllowed(
        method: String,
        path: String,
    ): String = "Method $method is not allowed on $path"

    /** Summary of a `422` with [count] details. */
    public open fun validationSummary(count: Int): String =
        if (count == 1) {
            "The request has 1 validation error"
        } else {
            "The request has $count validation errors"
        }
}

private fun englishLength(
    min: Int,
    max: Int,
    unit: String,
): String =
    when {
        min > 0 && max < Int.MAX_VALUE -> "must have between $min and $max $unit"
        min > 0 -> "must have at least $min $unit"
        else -> "must have at most $max $unit"
    }
