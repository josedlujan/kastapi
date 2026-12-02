package dev.kastapi

/**
 * The error messages in Spanish. It is part of the default [KastApiConfig.languages] under the tag `es`.
 *
 * The wording is neutral (`solicitud`, not `petición`). Extend it to change a text.
 */
public open class SpanishErrorMessages : ErrorMessages() {
    override val required: String get() = "es obligatorio"
    override val notNull: String get() = "no puede ser nulo"
    override val notBlank: String get() = "no puede estar en blanco"
    override val email: String get() = "debe ser una dirección de correo electrónico válida"
    override val pattern: String get() = "no tiene el formato requerido"
    override val unknownField: String get() = "campo desconocido"
    override val expectedText: String get() = "debe ser un texto"
    override val expectedInteger: String get() = "debe ser un número entero"
    override val expectedDecimal: String get() = "debe ser un número decimal"
    override val expectedBoolean: String get() = "debe ser true o false"
    override val expectedObject: String get() = "debe ser un objeto"
    override val expectedArray: String get() = "debe ser una lista"
    override val internalError: String get() = "Error interno del servidor"
    override val malformedJson: String get() = "El cuerpo de la solicitud no es un JSON válido"
    override val invalidBody: String get() = "No se pudo interpretar el cuerpo de la solicitud"

    override fun contentTypeNotJson(received: String?): String =
        if (received == null) {
            "Content-Type debe ser application/json, pero falta la cabecera"
        } else {
            "Content-Type debe ser application/json, pero fue $received"
        }

    override fun contentTypeNotUtf8(charset: String): String =
        "Content-Type debe ser application/json codificado en UTF-8, pero el charset fue $charset"

    override fun payloadTooLarge(maxBodyBytes: Long): String =
        "El cuerpo de la solicitud supera el máximo de $maxBodyBytes bytes"

    override fun expectedOneOf(values: Collection<String>): String = "debe ser uno de: ${values.joinToString(", ")}"

    override fun min(value: Long): String = "debe ser mayor o igual que $value"

    override fun max(value: Long): String = "debe ser menor o igual que $value"

    override fun textLength(
        min: Int,
        max: Int,
    ): String = spanishLength(min, max, "carácter", "caracteres")

    override fun listLength(
        min: Int,
        max: Int,
    ): String = spanishLength(min, max, "elemento", "elementos")

    override fun notFound(
        method: String,
        path: String,
    ): String = "La ruta $method $path no existe"

    override fun methodNotAllowed(
        method: String,
        path: String,
    ): String = "El método $method no está permitido en $path"

    override fun validationSummary(count: Int): String =
        if (count == 1) {
            "La solicitud tiene 1 error de validación"
        } else {
            "La solicitud tiene $count errores de validación"
        }
}

/** The unit is singular only for exactly one: `al menos 1 carácter`, `al menos 2 caracteres`. */
private fun spanishLength(
    min: Int,
    max: Int,
    singular: String,
    plural: String,
): String {
    fun unit(count: Int) = if (count == 1) singular else plural
    return when {
        min > 0 && max < Int.MAX_VALUE -> "debe tener entre $min y $max ${unit(max)}"
        min > 0 -> "debe tener al menos $min ${unit(min)}"
        else -> "debe tener como máximo $max ${unit(max)}"
    }
}
