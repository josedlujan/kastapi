package dev.kastapi

import io.ktor.server.application.ApplicationCall

/**
 * Receiver of the handlers. Gives access to the request and lets you drop down to plain Ktor.
 *
 * @property call the current Ktor call (`ApplicationCall`).
 * @property language tag of the language of this request, chosen with its `Accept-Language` header among
 * [KastApiConfig.languages] (for example `en`). Use it to write the message of an [HttpError] in the same language
 * as the messages that KastAPI sends.
 */
public class KastCall internal constructor(
    public val call: ApplicationCall,
    public val language: String,
) {
    /**
     * Returns the value of the [name] header, or `null` if the request does not carry it.
     */
    public fun header(name: String): String? = call.request.headers[name]
}
