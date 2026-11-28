package com.reeltrak.app.data.services

import kotlinx.coroutines.delay
import java.io.IOException

internal const val DEFAULT_MAX_FOREGROUND_DELAY_MS = 10_000L // 10 seconds max foreground wait
internal const val MAX_VALID_RETRY_AFTER_SECONDS = 86_400L // 24 hours upper safety bound

internal fun isRetryableSubscriptionVerificationStatus(statusCode: Int): Boolean =
    statusCode == 429 || statusCode >= 500

internal fun parseRetryAfterSeconds(headerValue: String?): Long? {
    if (headerValue.isNullOrBlank()) return null
    return try {
        val seconds = headerValue.trim().toLong()
        if (seconds in 1..MAX_VALID_RETRY_AFTER_SECONDS) seconds else null
    } catch (_: NumberFormatException) {
        null
    }
}

/**
 * Computes retry delay in milliseconds.
 *
 * If the server explicitly requests a delay via `Retry-After`:
 * - If `retryAfterSeconds` is within `maxForegroundDelayMs`, the full server-requested delay is respected.
 * - If `retryAfterSeconds` exceeds `maxForegroundDelayMs`, returns `null` to signal that foreground retry
 *   must be aborted to avoid keeping the customer stuck in checkout or violating the server's requested delay.
 *
 * If `retryAfterSeconds` is absent or invalid:
 * - Uses bounded exponential backoff: 500ms * 2^attempt, capped at `maxForegroundDelayMs`.
 */
internal fun computeRetryDelayMs(
    attempt: Int,
    retryAfterSeconds: Long?,
    maxForegroundDelayMs: Long = DEFAULT_MAX_FOREGROUND_DELAY_MS
): Long? {
    if (retryAfterSeconds != null) {
        val delayMs = retryAfterSeconds * 1000L
        return if (delayMs <= maxForegroundDelayMs) delayMs else null
    }
    val backoffMs = 500L * (1L shl attempt.coerceIn(0, 10))
    return minOf(backoffMs, maxForegroundDelayMs)
}

/**
 * Bounded retry for transient transport and server failures during authoritative verification.
 *
 * If the server requests a delay that exceeds `maxForegroundDelayMs` (e.g. 30s or 60s), foreground
 * retrying is aborted immediately and the response is returned so the caller can persist payment
 * credentials and allow background WorkManager recovery without blocking the customer.
 */
internal suspend fun <T> withSubscriptionVerificationRetry(
    execute: suspend () -> T,
    shouldRetry: (T) -> Boolean,
    getRetryAfterSeconds: ((T) -> Long?)? = null,
    maxForegroundDelayMs: Long = DEFAULT_MAX_FOREGROUND_DELAY_MS,
    wait: suspend (Long) -> Unit = { delay(it) }
): T {
    val maxAttempts = 3
    var lastError: IOException? = null

    repeat(maxAttempts) { attempt ->
        val result = try {
            execute()
        } catch (error: IOException) {
            lastError = error
            if (attempt == maxAttempts - 1) throw error
            val delayMs = computeRetryDelayMs(attempt, null, maxForegroundDelayMs) ?: 500L
            wait(delayMs)
            return@repeat
        }

        if (!shouldRetry(result) || attempt == maxAttempts - 1) return result
        val retryAfter = getRetryAfterSeconds?.invoke(result)
        val delayMs = computeRetryDelayMs(attempt, retryAfter, maxForegroundDelayMs)
            ?: return result // Server-requested delay exceeds foreground budget -> return result immediately for recovery

        wait(delayMs)
    }

    throw lastError ?: IOException("Subscription verification retries were exhausted.")
}

/**
 * Executes authoritative subscription verification with bounded transient retry (429/5xx/IOException)
 * and at most one forced token refresh retry if the server responds with HTTP 401 Unauthorized.
 *
 * Requirements:
 * - First attempt uses the existing Firebase ID token (via `getToken(false)`).
 * - If and only if the server returns HTTP 401, force-refreshes the token via `getToken(true)`.
 * - Retries the verification request exactly once with the refreshed token.
 * - If the second attempt returns 401, does not retry again.
 * - Transient retry handling for 429 and 5xx responses is fully preserved via `withSubscriptionVerificationRetry`.
 * - Permanent errors (e.g. 400, 403) do not trigger forced token refresh or retry.
 */
internal suspend fun <T> executeVerificationWithTokenRefreshRetry(
    getToken: suspend (forceRefresh: Boolean) -> String?,
    executeCall: suspend (token: String) -> T,
    getStatusCode: (T) -> Int,
    shouldRetryTransient: (T) -> Boolean = { isRetryableSubscriptionVerificationStatus(getStatusCode(it)) },
    getRetryAfterSeconds: ((T) -> Long?)? = null,
    maxForegroundDelayMs: Long = DEFAULT_MAX_FOREGROUND_DELAY_MS,
    wait: suspend (Long) -> Unit = { delay(it) }
): T {
    var token = getToken(false) ?: throw IllegalStateException("Sign-in could not be refreshed. Sign in again to continue payment verification.")
    var refreshedOn401 = false

    while (true) {
        val result = withSubscriptionVerificationRetry(
            execute = { executeCall(token) },
            shouldRetry = shouldRetryTransient,
            getRetryAfterSeconds = getRetryAfterSeconds,
            maxForegroundDelayMs = maxForegroundDelayMs,
            wait = wait
        )

        val statusCode = getStatusCode(result)
        if (statusCode == 401 && !refreshedOn401) {
            refreshedOn401 = true
            val refreshed = getToken(true)
            if (!refreshed.isNullOrBlank()) {
                token = refreshed
                continue
            }
        }
        return result
    }
}

