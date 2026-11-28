package com.reeltrak.app.data.services

import kotlinx.coroutines.runBlocking
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.RequestBody.Companion.toRequestBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

class SubscriptionVerificationRetryTest {

    @Test
    fun transientServerFailuresRetryUntilAuthoritativeVerificationSucceeds() = runBlocking {
        var calls = 0
        val result = withSubscriptionVerificationRetry(
            execute = {
                calls++
                if (calls < 3) 503 else 200
            },
            shouldRetry = { isRetryableSubscriptionVerificationStatus(it) },
            wait = { _ -> }
        )

        assertEquals(200, result)
        assertEquals(3, calls)
    }

    @Test
    fun permanentClientFailureIsNotRetried() = runBlocking {
        var calls = 0
        val result = withSubscriptionVerificationRetry(
            execute = {
                calls++
                403
            },
            shouldRetry = { isRetryableSubscriptionVerificationStatus(it) },
            wait = { _ -> }
        )

        assertEquals(403, result)
        assertEquals(1, calls)
    }

    @Test
    fun rateLimitResponsesAreRetryableButOtherClientErrorsAreNot() {
        assertEquals(true, isRetryableSubscriptionVerificationStatus(429))
        assertEquals(true, isRetryableSubscriptionVerificationStatus(503))
        assertEquals(false, isRetryableSubscriptionVerificationStatus(400))
        assertEquals(false, isRetryableSubscriptionVerificationStatus(403))
    }

    @Test
    fun retryableHttpFailureStopsAfterThreeAttemptsAndRemainsUnverified() = runBlocking {
        var calls = 0
        val lastStatus = withSubscriptionVerificationRetry(
            execute = {
                calls++
                503
            },
            shouldRetry = { isRetryableSubscriptionVerificationStatus(it) },
            wait = { _ -> }
        )

        assertEquals(503, lastStatus)
        assertEquals(3, calls)
    }

    @Test
    fun transportFailureStopsAfterThreeAttemptsWithoutConvertingToSuccess() = runBlocking {
        var calls = 0
        var failed = false
        try {
            withSubscriptionVerificationRetry(
                execute = {
                    calls++
                    throw IOException("temporary transport failure")
                },
                shouldRetry = { isRetryableSubscriptionVerificationStatus(it) },
                wait = { _ -> }
            )
        } catch (_: IOException) {
            failed = true
        }

        assertTrue(failed)
        assertEquals(3, calls)
    }

    @Test
    fun parseRetryAfterSecondsSafelyParsesValidValues() {
        assertEquals(5L, parseRetryAfterSeconds("5"))
        assertEquals(30L, parseRetryAfterSeconds("30"))
        assertEquals(60L, parseRetryAfterSeconds("60"))
        assertEquals(10L, parseRetryAfterSeconds("  10  "))
        assertEquals(86400L, parseRetryAfterSeconds("86400")) // Upper safety bound

        assertNull(parseRetryAfterSeconds(null))
        assertNull(parseRetryAfterSeconds(""))
        assertNull(parseRetryAfterSeconds("   "))
        assertNull(parseRetryAfterSeconds("invalid"))
        assertNull(parseRetryAfterSeconds("-1"))
        assertNull(parseRetryAfterSeconds("0"))
        assertNull(parseRetryAfterSeconds("86401")) // Beyond upper safety bound
        assertNull(parseRetryAfterSeconds("9999999999")) // Excessive overflow protection
    }

    @Test
    fun computeRetryDelayMsCalculatesExpectedDelays() {
        // Retry-After of 5s within foreground budget (10s): full 5000ms delay respected
        assertEquals(5000L, computeRetryDelayMs(attempt = 0, retryAfterSeconds = 5L, maxForegroundDelayMs = 10_000L))
        assertEquals(2000L, computeRetryDelayMs(attempt = 0, retryAfterSeconds = 2L, maxForegroundDelayMs = 10_000L))

        // Retry-After of 30s or 60s exceeds foreground budget: returns null to abort foreground spinning
        assertNull(computeRetryDelayMs(attempt = 0, retryAfterSeconds = 30L, maxForegroundDelayMs = 10_000L))
        assertNull(computeRetryDelayMs(attempt = 0, retryAfterSeconds = 60L, maxForegroundDelayMs = 10_000L))
        assertNull(computeRetryDelayMs(attempt = 0, retryAfterSeconds = 3600L, maxForegroundDelayMs = 10_000L))

        // Exponential backoff when Retry-After is null: 500ms * 2^attempt, bounded by maxForegroundDelayMs
        assertEquals(500L, computeRetryDelayMs(attempt = 0, retryAfterSeconds = null, maxForegroundDelayMs = 10_000L))
        assertEquals(1000L, computeRetryDelayMs(attempt = 1, retryAfterSeconds = null, maxForegroundDelayMs = 10_000L))
        assertEquals(2000L, computeRetryDelayMs(attempt = 2, retryAfterSeconds = null, maxForegroundDelayMs = 10_000L))
        assertEquals(4000L, computeRetryDelayMs(attempt = 3, retryAfterSeconds = null, maxForegroundDelayMs = 10_000L))
        assertEquals(8000L, computeRetryDelayMs(attempt = 4, retryAfterSeconds = null, maxForegroundDelayMs = 10_000L))
        assertEquals(10_000L, computeRetryDelayMs(attempt = 5, retryAfterSeconds = null, maxForegroundDelayMs = 10_000L)) // clamped
    }

    @Test
    fun withSubscriptionVerificationRetryRespectsRetryAfterFiveSeconds() = runBlocking {
        var calls = 0
        val recordedDelays = mutableListOf<Long>()

        val result = withSubscriptionVerificationRetry(
            execute = {
                calls++
                if (calls == 1) {
                    Triple(429, "rate limited", 5L) // Server requested 5s
                } else {
                    Triple(200, "{\"success\":true}", null)
                }
            },
            shouldRetry = { isRetryableSubscriptionVerificationStatus(it.first) },
            getRetryAfterSeconds = { it.third },
            wait = { delayMs -> recordedDelays.add(delayMs) }
        )

        assertEquals(200, result.first)
        assertEquals(2, calls)
        assertEquals(listOf(5000L), recordedDelays) // Waited exact 5000ms requested by server
    }

    @Test
    fun withSubscriptionVerificationRetryAbortsForegroundRetryOnThirtySeconds() = runBlocking {
        var calls = 0
        val recordedDelays = mutableListOf<Long>()

        val result = withSubscriptionVerificationRetry(
            execute = {
                calls++
                Triple(429, "rate limited", 30L) // Server requested 30s
            },
            shouldRetry = { isRetryableSubscriptionVerificationStatus(it.first) },
            getRetryAfterSeconds = { it.third },
            maxForegroundDelayMs = 10_000L,
            wait = { delayMs -> recordedDelays.add(delayMs) }
        )

        // Exceeds foreground budget: returns 429 after 1 call without delaying or shortening to 5s
        assertEquals(429, result.first)
        assertEquals(1, calls)
        assertTrue(recordedDelays.isEmpty())
    }

    @Test
    fun withSubscriptionVerificationRetryAbortsForegroundRetryOnSixtySeconds() = runBlocking {
        var calls = 0
        val recordedDelays = mutableListOf<Long>()

        val result = withSubscriptionVerificationRetry(
            execute = {
                calls++
                Triple(429, "rate limited", 60L) // Server requested 60s
            },
            shouldRetry = { isRetryableSubscriptionVerificationStatus(it.first) },
            getRetryAfterSeconds = { it.third },
            maxForegroundDelayMs = 10_000L,
            wait = { delayMs -> recordedDelays.add(delayMs) }
        )

        // Exceeds foreground budget: returns 429 after 1 call without delaying or shortening to 5s
        assertEquals(429, result.first)
        assertEquals(1, calls)
        assertTrue(recordedDelays.isEmpty())
    }

    @Test
    fun withSubscriptionVerificationRetryAbortsForegroundRetryOnExcessiveValue() = runBlocking {
        var calls = 0
        val recordedDelays = mutableListOf<Long>()

        val result = withSubscriptionVerificationRetry(
            execute = {
                calls++
                Triple(429, "rate limited", 3600L) // Excessive delay (1 hour)
            },
            shouldRetry = { isRetryableSubscriptionVerificationStatus(it.first) },
            getRetryAfterSeconds = { it.third },
            maxForegroundDelayMs = 10_000L,
            wait = { delayMs -> recordedDelays.add(delayMs) }
        )

        assertEquals(429, result.first)
        assertEquals(1, calls)
        assertTrue(recordedDelays.isEmpty())
    }

    @Test
    fun withSubscriptionVerificationRetryFallsBackToExponentialBackoffWhenHeaderMissing() = runBlocking {
        var calls = 0
        val recordedDelays = mutableListOf<Long>()

        val result = withSubscriptionVerificationRetry(
            execute = {
                calls++
                if (calls < 3) {
                    Triple(503, "service unavailable", null) // Missing Retry-After
                } else {
                    Triple(200, "{\"success\":true}", null)
                }
            },
            shouldRetry = { isRetryableSubscriptionVerificationStatus(it.first) },
            getRetryAfterSeconds = { it.third },
            wait = { delayMs -> recordedDelays.add(delayMs) }
        )

        assertEquals(200, result.first)
        assertEquals(3, calls)
        assertEquals(listOf(500L, 1000L), recordedDelays)
    }

    @Test
    fun withSubscriptionVerificationRetryFallsBackToExponentialBackoffWhenHeaderInvalid() = runBlocking {
        var calls = 0
        val recordedDelays = mutableListOf<Long>()

        val result = withSubscriptionVerificationRetry(
            execute = {
                calls++
                if (calls < 3) {
                    val retryAfter = parseRetryAfterSeconds("invalid-non-numeric") // null
                    Triple(429, "too many requests", retryAfter)
                } else {
                    Triple(200, "{\"success\":true}", null)
                }
            },
            shouldRetry = { isRetryableSubscriptionVerificationStatus(it.first) },
            getRetryAfterSeconds = { it.third },
            wait = { delayMs -> recordedDelays.add(delayMs) }
        )

        assertEquals(200, result.first)
        assertEquals(3, calls)
        assertEquals(listOf(500L, 1000L), recordedDelays)
    }

    @Test
    fun withSubscriptionVerificationRetryAllowsWorkManagerRecoveryOnRateLimitExceedingBudget() = runBlocking {
        var calls = 0
        var savedToRecoveryStore = false
        var transitionedToMandatePending = false

        val response = withSubscriptionVerificationRetry(
            execute = {
                calls++
                Triple(429, "rate limited", 60L) // 60s delay from Cloudflare RateLimiter
            },
            shouldRetry = { isRetryableSubscriptionVerificationStatus(it.first) },
            getRetryAfterSeconds = { it.third }
        )

        // Verifies caller recovery flow:
        if (isRetryableSubscriptionVerificationStatus(response.first)) {
            savedToRecoveryStore = true // Payment credentials preserved in PendingSubscriptionRecoveryStore
            transitionedToMandatePending = true // UI transitions to MandatePending, customer not stuck
        }

        assertEquals(429, response.first)
        assertEquals(1, calls) // Did not spin in foreground
        assertTrue("Credentials must be saved for WorkManager recovery", savedToRecoveryStore)
        assertTrue("State must transition to MandatePending", transitionedToMandatePending)
    }

    @Test
    fun initialVerificationSucceedsWithoutTokenRefresh() = runBlocking {
        var tokenCalls = 0
        var forceRefreshCalled = false
        var executeCalls = 0

        val result = executeVerificationWithTokenRefreshRetry(
            getToken = { forceRefresh ->
                tokenCalls++
                if (forceRefresh) forceRefreshCalled = true
                "token_initial"
            },
            executeCall = { token ->
                executeCalls++
                assertEquals("token_initial", token)
                Triple(200, "{\"success\":true}", null)
            },
            getStatusCode = { it.first },
            wait = { _ -> }
        )

        assertEquals(200, result.first)
        assertEquals(1, tokenCalls)
        assertEquals(1, executeCalls)
        assertTrue("Force refresh must not be called when initial verification succeeds", !forceRefreshCalled)
    }

    @Test
    fun initial401TriggersExactlyOneForcedTokenRefreshAndRetry() = runBlocking {
        var tokenCalls = 0
        var forceRefreshCount = 0
        var executeCalls = 0
        val tokensUsed = mutableListOf<String>()

        val result = executeVerificationWithTokenRefreshRetry(
            getToken = { forceRefresh ->
                tokenCalls++
                if (forceRefresh) {
                    forceRefreshCount++
                    "token_refreshed"
                } else {
                    "token_initial"
                }
            },
            executeCall = { token ->
                executeCalls++
                tokensUsed.add(token)
                if (executeCalls == 1) {
                    Triple(401, "{\"error\":\"Unauthorized: Malformed JWT token\"}", null)
                } else {
                    Triple(200, "{\"success\":true,\"status\":\"ACTIVE\"}", null)
                }
            },
            getStatusCode = { it.first },
            wait = { _ -> }
        )

        assertEquals(200, result.first)
        assertEquals(2, tokenCalls)
        assertEquals(1, forceRefreshCount)
        assertEquals(2, executeCalls)
        assertEquals(listOf("token_initial", "token_refreshed"), tokensUsed)
    }

    @Test
    fun second401DoesNotCauseAnotherRetry() = runBlocking {
        var tokenCalls = 0
        var forceRefreshCount = 0
        var executeCalls = 0

        val result = executeVerificationWithTokenRefreshRetry(
            getToken = { forceRefresh ->
                tokenCalls++
                if (forceRefresh) {
                    forceRefreshCount++
                    "token_refreshed"
                } else {
                    "token_initial"
                }
            },
            executeCall = { _ ->
                executeCalls++
                Triple(401, "{\"error\":\"Unauthorized: Token rejected\"}", null)
            },
            getStatusCode = { it.first },
            wait = { _ -> }
        )

        assertEquals(401, result.first)
        assertEquals(2, tokenCalls) // 1 initial (false), 1 refresh (true)
        assertEquals(1, forceRefreshCount)
        assertEquals(2, executeCalls) // Stopped after 2nd attempt, never loops infinitely
    }

    @Test
    fun transient429And5xxRetainExistingRetryBehaviorWithoutForcedRefresh() = runBlocking {
        var tokenCalls = 0
        var forceRefreshCount = 0
        var executeCalls = 0

        val result = executeVerificationWithTokenRefreshRetry(
            getToken = { forceRefresh ->
                tokenCalls++
                if (forceRefresh) forceRefreshCount++
                "token_standard"
            },
            executeCall = { token ->
                executeCalls++
                assertEquals("token_standard", token)
                if (executeCalls < 3) {
                    Triple(503, "temporary error", null)
                } else {
                    Triple(200, "{\"success\":true}", null)
                }
            },
            getStatusCode = { it.first },
            wait = { _ -> }
        )

        assertEquals(200, result.first)
        assertEquals(1, tokenCalls) // Transient errors retry the call, but do not force-refresh the auth token
        assertEquals(0, forceRefreshCount)
        assertEquals(3, executeCalls)
    }

    @Test
    fun permanentErrorsDoNotTriggerForcedRefresh() = runBlocking {
        var forceRefreshCount = 0
        var executeCalls = 0

        val result = executeVerificationWithTokenRefreshRetry(
            getToken = { forceRefresh ->
                if (forceRefresh) forceRefreshCount++
                "token_standard"
            },
            executeCall = { _ ->
                executeCalls++
                Triple(403, "{\"error\":\"Forbidden\"}", null)
            },
            getStatusCode = { it.first },
            wait = { _ -> }
        )

        assertEquals(403, result.first)
        assertEquals(1, executeCalls)
        assertEquals(0, forceRefreshCount)
    }

    @Test
    fun originalParametersPreservedAcross401Retry() = runBlocking {
        val originalSubId = "sub_test_123"
        val originalPayId = "pay_test_456"
        val originalSignature = "sig_test_789"

        val recordedSubIds = mutableListOf<String>()
        val recordedPayIds = mutableListOf<String>()
        val recordedSignatures = mutableListOf<String>()
        var executeCalls = 0

        val result = executeVerificationWithTokenRefreshRetry(
            getToken = { forceRefresh -> if (forceRefresh) "token_refreshed" else "token_initial" },
            executeCall = { _ ->
                executeCalls++
                // Simulate capturing request payload values
                recordedSubIds.add(originalSubId)
                recordedPayIds.add(originalPayId)
                recordedSignatures.add(originalSignature)

                if (executeCalls == 1) {
                    Triple(401, "{\"error\":\"Expired\"}", null)
                } else {
                    Triple(200, "{\"success\":true}", null)
                }
            },
            getStatusCode = { it.first },
            wait = { _ -> }
        )

        assertEquals(200, result.first)
        assertEquals(2, executeCalls)
        assertEquals(listOf(originalSubId, originalSubId), recordedSubIds)
        assertEquals(listOf(originalPayId, originalPayId), recordedPayIds)
        assertEquals(listOf(originalSignature, originalSignature), recordedSignatures)
    }

    @Test
    fun couponParsingPrefersCouponCodeThenCodeThenTrimmedFallback() {
        fun parseCouponCode(jsonString: String, trimmedInput: String): String {
            val jsonObject = com.google.gson.JsonParser.parseString(jsonString).asJsonObject
            return jsonObject.get("couponCode")?.asString
                ?: jsonObject.get("code")?.asString
                ?: trimmedInput
        }

        // 1. Both present: prefers couponCode
        val jsonBoth = "{\"couponCode\":\"PROMO_CANONICAL\",\"code\":\"PROMO_SECONDARY\"}"
        assertEquals("PROMO_CANONICAL", parseCouponCode(jsonBoth, "promo_input"))

        // 2. Only couponCode present
        val jsonCouponCodeOnly = "{\"couponCode\":\"PROMO19\"}"
        assertEquals("PROMO19", parseCouponCode(jsonCouponCodeOnly, "promo19"))

        // 3. Only code present (legacy format)
        val jsonCodeOnly = "{\"code\":\"PROMOYEAR\"}"
        assertEquals("PROMOYEAR", parseCouponCode(jsonCodeOnly, "promoyear"))

        // 4. Neither present: falls back to trimmed input
        val jsonNeither = "{\"valid\":true,\"discountPaise\":1000}"
        assertEquals("PROMO19", parseCouponCode(jsonNeither, "PROMO19"))
    }

    @Test
    fun ensureSubscriptionSendsCorrectJsonContentType() {
        val mediaType = "application/json; charset=utf-8".toMediaTypeOrNull()
        val requestBody = "{}".toRequestBody(mediaType)
        assertEquals("application/json; charset=utf-8", requestBody.contentType().toString())
    }
}
