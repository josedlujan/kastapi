package dev.kastapi.input

import kotlinx.serialization.SerialInfo

/**
 * Reads this property of the route's input from a request header instead of the path, the query or the body.
 *
 * ```kotlin
 * @Serializable
 * data class CreateOrder(
 *     @Header("X-Request-Id") val requestId: String,
 *     @Min(1) val quantity: Int,
 * )
 * ```
 *
 * The value is converted and validated like a query parameter: `String`, numbers, `Boolean` and enums are supported,
 * a nullable type or a default value makes the header optional, and the validation annotations apply. A missing or
 * invalid header is a `422` error with `location` `header`. The error never includes the received value, so a secret
 * such as `Authorization` is not echoed. Lists are not supported.
 *
 * The annotation only works on the properties of the route's input class, not on the ones of nested classes, and
 * not together with [Cookie] or on a property that is a path parameter; otherwise the application fails at startup.
 *
 * In the OpenAPI document it is a parameter `in: header`, except for `Accept`, `Content-Type` and `Authorization`,
 * which the OpenAPI specification says must be ignored as parameters. Those are still read.
 *
 * @property name header name, compared without regard to case. If it is blank, the property name is used.
 */
@SerialInfo
@Target(AnnotationTarget.PROPERTY)
public annotation class Header(
    public val name: String = "",
)

/**
 * Reads this property of the route's input from a request cookie instead of the path, the query or the body.
 *
 * It behaves like [Header]: same types, same validation, same `422` error (with `location` `cookie`) that never
 * includes the received value, and the same restrictions on where it can be used. In the OpenAPI document it is a
 * parameter `in: cookie`.
 *
 * @property name cookie name, which is case-sensitive. If it is blank, the property name is used.
 */
@SerialInfo
@Target(AnnotationTarget.PROPERTY)
public annotation class Cookie(
    public val name: String = "",
)
