package com.kingston.jarvis.plugins

/** The only supported execution boundary for plugin actions. Callers must supply a
 * per-action confirmation callback; no consent or confirmation means no execution. */
class PluginActionGateway(private val consent: PluginConsentStore) {
    data class Request(val pluginId: String, val action: String, val scope: String)

    sealed class Result<out T> {
        data class Executed<T>(val value: T) : Result<T>()
        data object Denied : Result<Nothing>()
        data object Cancelled : Result<Nothing>()
    }

    fun <T> execute(
        request: Request,
        confirm: (Request) -> Boolean,
        action: () -> T
    ): Result<T> {
        if (!valid(request) || !consent.authorize(request.pluginId, request.action, request.scope)) {
            return Result.Denied
        }
        if (!runCatching { confirm(request) }.getOrDefault(false)) {
            consent.recordOutcome(request.pluginId, "${request.action}:CANCELLED", request.scope, false)
            return Result.Cancelled
        }
        // Re-check immediately after confirmation so expiry/revocation during the
        // prompt cannot race through to execution.
        if (!consent.authorize(request.pluginId, request.action, request.scope)) return Result.Denied
        return try {
            Result.Executed(action())
        } catch (failure: Throwable) {
            consent.recordOutcome(request.pluginId, "${request.action}:FAILED", request.scope, false)
            throw failure
        }
    }

    private fun valid(request: Request): Boolean =
        request.pluginId.matches(Regex("[A-Za-z0-9._-]{1,80}")) &&
            request.action.isNotBlank() && request.action.length <= 80 &&
            request.scope.matches(Regex("[A-Za-z0-9._:-]{1,80}"))
}
