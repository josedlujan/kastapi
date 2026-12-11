package dev.kastapi.errors

/**
 * The texts for whoever builds with KastAPI: the startup problems and the log lines. They are in English.
 *
 * The texts that reach a client, in the `message` of an error response, are in the public `ErrorMessages`, because
 * they depend on the language of the request (ADR-0007).
 */
internal object Messages {
    // Configuration messages for whoever builds with KastAPI (reported at startup, see StartupValidator).
    // Each problem is shown after "METHOD /path: ", which the validator adds.
    const val RESERVED_ROUTE = "the route is reserved for the API documentation."
    const val APPLIES_TO_NUMBER = "numeric types"
    const val APPLIES_TO_TEXT = "String"
    const val APPLIES_TO_TEXT_OR_LIST = "String and List"

    fun configurationProblems(problems: List<String>): String {
        val header =
            if (problems.size == 1) {
                "KastAPI found 1 configuration problem:"
            } else {
                "KastAPI found ${problems.size} configuration problems:"
            }
        return problems.mapIndexed { index, problem -> " ${index + 1}. $problem" }.joinToString("\n", "$header\n")
    }

    fun inputMustBeClass(typeName: String): String = "input '$typeName' must be a @Serializable data class or NoInput."

    fun pathParameterWithoutProperty(
        name: String,
        typeName: String,
    ): String = "path parameter {$name} does not exist as a property of '$typeName'."

    fun pathPropertyNullable(name: String): String = "path property '$name' must not be nullable."

    fun pathPropertyHasDefault(name: String): String = "path property '$name' must not have a default value."

    fun duplicateRoute(first: String): String = "duplicate route: already declared as $first."

    fun incompatibleAnnotation(
        annotation: String,
        property: String,
        typeName: String,
        appliesTo: String,
    ): String = "annotation @$annotation on '$property' (type '$typeName') only applies to $appliesTo."

    fun invalidHttpErrorStatus(status: Int): String = "HttpError status must be between 400 and 599, but was $status"

    // Message for the server log (never sent to the client).
    fun unhandledException(
        method: String,
        path: String,
    ): String = "Unhandled exception in $method $path"

    /** Server-side log line when a `@Pattern` match is stopped by the time limit. */
    fun patternTimeout(
        property: String,
        millis: Long,
    ): String = "the @Pattern annotation on '$property' took longer than $millis ms and the value was rejected"

    /** Reason shown when Ktor's container has nothing registered for a dependency. */
    const val NO_PROVIDER = "no provider is registered for it"

    fun dependencyNotResolved(
        dependency: String,
        reason: String,
    ): String = "the dependency '$dependency' cannot be resolved: $reason."

    fun invalidErrorStatus(status: Int): String = "the declared error status $status must be between 400 and 599"

    fun errorStatusAlreadyDocumented(status: Int): String =
        "the declared error status $status is one that KastAPI already documents for this route"

    fun invalidPattern(
        property: String,
        regex: String,
    ): String = "the @Pattern annotation on '$property' has an invalid regular expression: $regex"

    fun headerAndCookie(property: String): String =
        "property '$property' has both @Header and @Cookie; use only one of them."

    fun headerOnPathProperty(
        property: String,
        kind: String,
    ): String = "property '$property' is a path parameter and cannot also be read from a $kind."

    fun headerCookieType(
        property: String,
        typeName: String,
        kind: String,
    ): String =
        "property '$property' (type '$typeName') cannot be read from a $kind: " +
            "only text, numbers, booleans and enums are supported."

    fun invalidHttpName(
        property: String,
        kind: String,
        name: String,
    ): String = "property '$property' declares '$name', which is not a valid $kind name."

    fun duplicateWireName(
        kind: String,
        name: String,
        properties: String,
    ): String = "the $kind '$name' is read by more than one property: $properties."

    fun headerInNestedClass(property: String): String =
        "the annotation @Header or @Cookie on '$property' only works on the properties of the route's input class, " +
            "not on the ones of nested classes."

    fun unsupportedParameter(
        property: String,
        typeName: String,
    ): String = "property '$property' (type '$typeName') cannot be bound from path or query."
}
