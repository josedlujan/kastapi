package dev.kastapi

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

/**
 * The texts of the built-in languages. The English ones must stay exactly as they were before localization existed
 * (clients may compare them); the Spanish ones are reviewed by hand, so each one is written out here.
 */
class ErrorMessagesTest {
    private val en = ErrorMessages()
    private val es = SpanishErrorMessages()

    /** Every text of a language, in a fixed order, so two languages can be compared member by member. */
    private fun ErrorMessages.all(): List<String> =
        listOf(
            required,
            notNull,
            notBlank,
            email,
            pattern,
            unknownField,
            expectedText,
            expectedInteger,
            expectedDecimal,
            expectedBoolean,
            expectedObject,
            expectedArray,
            internalError,
            malformedJson,
            invalidBody,
            contentTypeNotJson(null),
            contentTypeNotJson("text/plain"),
            contentTypeNotUtf8("iso-8859-1"),
            payloadTooLarge(1024),
            expectedOneOf(listOf("A", "B")),
            min(18),
            max(65),
            textLength(3, 10),
            textLength(3, Int.MAX_VALUE),
            textLength(0, 10),
            listLength(1, 5),
            listLength(1, Int.MAX_VALUE),
            listLength(0, 5),
            notFound("GET", "/x"),
            methodNotAllowed("POST", "/x"),
            validationSummary(1),
            validationSummary(3),
        )

    @Test
    fun `English texts are the ones from before localization`() {
        assertEquals(
            listOf(
                "is required",
                "must not be null",
                "must not be blank",
                "must be a valid email address",
                "does not match the required format",
                "unknown field",
                "must be a string",
                "must be an integer",
                "must be a decimal number",
                "must be true or false",
                "must be an object",
                "must be an array",
                "Internal server error",
                "The request body is not valid JSON",
                "The request body could not be interpreted",
                "Content-Type must be application/json, but the header is missing",
                "Content-Type must be application/json, but was text/plain",
                "Content-Type must be application/json encoded in UTF-8, but the charset was iso-8859-1",
                "The request body exceeds the maximum of 1024 bytes",
                "must be one of: A, B",
                "must be greater than or equal to 18",
                "must be less than or equal to 65",
                "must have between 3 and 10 characters",
                "must have at least 3 characters",
                "must have at most 10 characters",
                "must have between 1 and 5 items",
                "must have at least 1 items",
                "must have at most 5 items",
                "Route GET /x does not exist",
                "Method POST is not allowed on /x",
                "The request has 1 validation error",
                "The request has 3 validation errors",
            ),
            en.all(),
        )
    }

    @Test
    fun `Spanish texts`() {
        assertEquals(
            listOf(
                "es obligatorio",
                "no puede ser nulo",
                "no puede estar en blanco",
                "debe ser una dirección de correo electrónico válida",
                "no tiene el formato requerido",
                "campo desconocido",
                "debe ser un texto",
                "debe ser un número entero",
                "debe ser un número decimal",
                "debe ser true o false",
                "debe ser un objeto",
                "debe ser una lista",
                "Error interno del servidor",
                "El cuerpo de la solicitud no es un JSON válido",
                "No se pudo interpretar el cuerpo de la solicitud",
                "Content-Type debe ser application/json, pero falta la cabecera",
                "Content-Type debe ser application/json, pero fue text/plain",
                "Content-Type debe ser application/json codificado en UTF-8, pero el charset fue iso-8859-1",
                "El cuerpo de la solicitud supera el máximo de 1024 bytes",
                "debe ser uno de: A, B",
                "debe ser mayor o igual que 18",
                "debe ser menor o igual que 65",
                "debe tener entre 3 y 10 caracteres",
                "debe tener al menos 3 caracteres",
                "debe tener como máximo 10 caracteres",
                "debe tener entre 1 y 5 elementos",
                "debe tener al menos 1 elemento",
                "debe tener como máximo 5 elementos",
                "La ruta GET /x no existe",
                "El método POST no está permitido en /x",
                "La solicitud tiene 1 error de validación",
                "La solicitud tiene 3 errores de validación",
            ),
            es.all(),
        )
    }

    @Test
    fun `every Spanish text differs from the English one, so none was left untranslated`() {
        val english = en.all()
        val spanish = es.all()
        assertEquals(english.size, spanish.size)
        // `debe ser true o false` and the `Content-Type` texts keep technical words, but each still differs.
        english.zip(spanish).forEachIndexed { index, (a, b) -> assertNotEquals(a, b, "text number $index") }
    }

    @Test
    fun `Spanish uses the singular for a limit of one`() {
        assertEquals("debe tener al menos 1 carácter", es.textLength(1, Int.MAX_VALUE))
        assertEquals("debe tener como máximo 1 carácter", es.textLength(0, 1))
        assertEquals("debe tener entre 1 y 1 carácter", es.textLength(1, 1))
        assertEquals("debe tener al menos 1 elemento", es.listLength(1, Int.MAX_VALUE))
        assertEquals("debe tener como máximo 1 elemento", es.listLength(0, 1))
        assertEquals("debe tener al menos 2 caracteres", es.textLength(2, Int.MAX_VALUE))
    }

    @Test
    fun `a subclass changes only what it overrides`() {
        val custom =
            object : ErrorMessages() {
                override val required: String get() = "obrigatório"
            }
        assertEquals("obrigatório", custom.required)
        assertEquals(en.notNull, custom.notNull)
        assertEquals(en.min(1), custom.min(1))
    }

    @Test
    fun `Spanish can be extended too`() {
        val custom =
            object : SpanishErrorMessages() {
                override val required: String get() = "falta"
            }
        assertEquals("falta", custom.required)
        assertEquals(es.notNull, custom.notNull)
    }

    @Test
    fun `no English text keeps a placeholder`() {
        assertTrue(en.all().none { "{" in it || "\$" in it })
        assertTrue(es.all().none { "{" in it || "\$" in it })
    }
}
