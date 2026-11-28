package com.reeltrak.app.data.local.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import com.reeltrak.app.services.tracking.engine.model.SemanticFingerprint

/** Durable idempotency marker for the latest counted transition for an account and local day. */
@Entity(
    tableName = "accepted_reel_transition_state",
    primaryKeys = ["account_scope", "date_string"]
)
data class AcceptedReelTransitionState(
    @ColumnInfo(name = "account_scope") val accountScope: String,
    @ColumnInfo(name = "date_string") val dateString: String,
    @ColumnInfo(name = "platform") val platform: String,
    @ColumnInfo(name = "primary_identifier") val primaryIdentifier: String,
    @ColumnInfo(name = "secondary_identifier") val secondaryIdentifier: String,
    @ColumnInfo(name = "auxiliary_identifier") val auxiliaryIdentifier: String,
    @ColumnInfo(name = "updated_at_ms") val updatedAtMs: Long
) {
    val rawAuxiliaryIdentifier: String
        get() = if (auxiliaryIdentifier.contains("#tok:")) auxiliaryIdentifier.substringBefore("#tok:") else auxiliaryIdentifier

    val transitionToken: Long
        get() = if (auxiliaryIdentifier.contains("#tok:")) {
            auxiliaryIdentifier.substringAfter("#tok:").toLongOrNull() ?: 0L
        } else {
            0L
        }

    fun matches(fingerprint: SemanticFingerprint, currentAcceptedAtMs: Long = System.currentTimeMillis()): Boolean {
        // Cross-platform check: If both declare non-empty platforms and differ, NOT the same reel!
        if (platform.isNotEmpty() && fingerprint.platform.isNotEmpty() &&
            !platform.equals(fingerprint.platform, ignoreCase = true)) {
            return false
        }

        // Must match creator
        if (!primaryIdentifier.equals(fingerprint.primaryIdentifier, ignoreCase = true)) {
            return false
        }

        val storedCaption = secondaryIdentifier
        val incomingCaption = fingerprint.secondaryIdentifier
        val storedAudio = rawAuxiliaryIdentifier
        val incomingAudio = fingerprint.rawAuxiliary
        val storedToken = this.transitionToken
        val incomingToken = fingerprint.effectiveTransitionToken

        // 1. Audio check: If both possess non-empty audio and differ => DIFFERENT reels!
        if (storedAudio.isNotEmpty() && incomingAudio.isNotEmpty() &&
            !storedAudio.equals(incomingAudio, ignoreCase = true)) {
            return false
        }

        // 2. Both possess non-empty captions:
        if (storedCaption.isNotEmpty() && incomingCaption.isNotEmpty()) {
            if (storedCaption.equals(incomingCaption, ignoreCase = true) ||
                SemanticFingerprint.isCaptionEnrichment(storedCaption, incomingCaption)) {
                return true
            }
            // Distinct non-overlapping captions from same creator => DIFFERENT reels!
            return false
        }

        // 3. Stored had caption ("Reel with caption"), incoming has no caption (""):
        // Transitioned from captioned reel to uncaptioned reel => DIFFERENT reels!
        if (storedCaption.isNotEmpty() && incomingCaption.isEmpty()) {
            return false
        }

        // 4. Stored had no caption (""), incoming now has caption ("Reel with caption"):
        // Progressive caption loading for the same active reel => SAME reel!
        if (storedCaption.isEmpty() && incomingCaption.isNotEmpty()) {
            return true
        }

        // 5. Creator-only match (both captions are blank and audio matches/blank):
        if (storedToken > 0L && incomingToken > 0L) {
            if (incomingToken > storedToken) {
                return false // New forward gesture transition token => new uncaptioned reel!
            }
            return true // Same transition token => same uncaptioned reel!
        }

        return true
    }

    companion object {
        fun from(
            accountScope: String,
            dateString: String,
            fingerprint: SemanticFingerprint,
            updatedAtMs: Long
        ): AcceptedReelTransitionState {
            val token = fingerprint.effectiveTransitionToken
            val rawAux = fingerprint.rawAuxiliary
            val encodedAux = if (token > 0L) {
                if (rawAux.isNotEmpty()) "$rawAux#tok:$token" else "#tok:$token"
            } else {
                rawAux
            }
            return AcceptedReelTransitionState(
                accountScope = accountScope,
                dateString = dateString,
                platform = fingerprint.platform,
                primaryIdentifier = fingerprint.primaryIdentifier,
                secondaryIdentifier = fingerprint.secondaryIdentifier,
                auxiliaryIdentifier = encodedAux,
                updatedAtMs = updatedAtMs
            )
        }
    }
}

/** Stable, non-reversible account namespace for local transition idempotency records. */
object ReelCountAccountScope {
    const val DEVICE_LOCAL_SCOPE = "device_local"

    private val activeScope = kotlinx.coroutines.flow.MutableStateFlow("local")

    val currentFlow: kotlinx.coroutines.flow.StateFlow<String> = activeScope

    val current: String
        get() = activeScope.value

    fun setCurrent(scope: String) {
        activeScope.value = scope.ifBlank { "local" }
    }

    fun activateUid(uid: String?) {
        setCurrent(fromUid(uid))
    }

    fun fromUid(uid: String?): String {
        if (uid.isNullOrBlank()) return "local"
        val digest = java.security.MessageDigest.getInstance("SHA-256")
            .digest(uid.toByteArray(Charsets.UTF_8))
        return digest.joinToString(separator = "") { byte ->
            (byte.toInt() and 0xff).toString(16).padStart(2, '0')
        }
    }
}
