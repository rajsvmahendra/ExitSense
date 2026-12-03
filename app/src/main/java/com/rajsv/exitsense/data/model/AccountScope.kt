package com.rajsv.exitsense.data.model

/**
 * Authentication mode persisted for the active ExitSense session.
 */
enum class AuthMode(val storageValue: String) {
    NONE(""),
    GUEST("guest"),
    GOOGLE("google");

    companion object {
        fun fromStorage(value: String?): AuthMode {
            return when (value?.trim()?.lowercase()) {
                GUEST.storageValue -> GUEST
                GOOGLE.storageValue -> GOOGLE
                else -> NONE
            }
        }
    }
}

/**
 * Display-safe representation of the current signed-in or guest profile.
 */
data class AccountProfile(
    val displayName: String,
    val subtitle: String,
    val photoUrl: String?,
    val isGuest: Boolean
)

/**
 * Pure helpers for account-scoped DataStore keys and leak-proof profile normalization.
 *
 * Pre-existing unscoped DataStore keys (such as "saved_items", "saved_locations",
 * "history_entries", "saved_safety_zones", "saved_tourist_id", and legacy "settings" keys)
 * remain untouched so prior local records are never deleted, overwritten, or silently
 * reassigned across Guest and Google accounts.
 */
object AccountScope {

    const val GUEST_SCOPE_ID = "guest"
    const val LEGACY_GUEST_EMAIL = "guest@exitsense.app"

    fun googleScopeId(uid: String): String {
        val sanitized = sanitizeScopeSegment(uid)
        return if (sanitized.isEmpty()) "" else "google_$sanitized"
    }

    fun sanitizeScopeSegment(raw: String): String {
        return raw.trim().replace(Regex("[^A-Za-z0-9_-]"), "_")
    }

    fun resolveScopeId(
        isLoggedIn: Boolean,
        authMode: AuthMode,
        activeAccountId: String?,
        email: String? = null,
        firebaseUid: String? = null
    ): String? {
        if (!isLoggedIn) return null
        return when (authMode) {
            AuthMode.GUEST -> GUEST_SCOPE_ID
            AuthMode.GOOGLE -> {
                val resolvedUid = activeAccountId?.takeIf { it.isNotBlank() }
                    ?: firebaseUid?.takeIf { it.isNotBlank() }
                    ?: return null
                googleScopeId(resolvedUid).takeIf { it.isNotBlank() }
            }
            AuthMode.NONE -> {
                val liveUid = firebaseUid?.takeIf { it.isNotBlank() }
                when {
                    liveUid != null -> googleScopeId(liveUid).takeIf { it.isNotBlank() }
                    email.equals(LEGACY_GUEST_EMAIL, ignoreCase = true) -> GUEST_SCOPE_ID
                    else -> null
                }
            }
        }
    }

    fun scopedKeyName(baseKey: String, scopeId: String?): String? {
        val cleanScope = scopeId?.trim()?.takeIf { it.isNotBlank() } ?: return null
        return "${baseKey}__${cleanScope}"
    }

    fun normalizeProfileForDisplay(
        authMode: AuthMode,
        storedName: String,
        storedEmail: String,
        storedPhotoUrl: String?
    ): AccountProfile {
        return when (authMode) {
            AuthMode.GUEST -> AccountProfile(
                displayName = "Guest",
                subtitle = "Local Guest Session",
                photoUrl = null,
                isGuest = true
            )
            AuthMode.GOOGLE -> AccountProfile(
                displayName = storedName.ifBlank { "User" },
                subtitle = storedEmail.ifBlank { "Google Account" },
                photoUrl = storedPhotoUrl?.takeIf { it.isNotBlank() },
                isGuest = false
            )
            AuthMode.NONE -> {
                val isLegacyGuest =
                    storedEmail.equals(LEGACY_GUEST_EMAIL, ignoreCase = true) ||
                        storedName.equals("Guest", ignoreCase = true)
                if (isLegacyGuest) {
                    AccountProfile(
                        displayName = "Guest",
                        subtitle = "Local Guest Session",
                        photoUrl = null,
                        isGuest = true
                    )
                } else {
                    val hasGoogleInfo = storedEmail.isNotBlank()
                    AccountProfile(
                        displayName = storedName.ifBlank { if (hasGoogleInfo) "User" else "Guest" },
                        subtitle = storedEmail.ifBlank { "Local Guest Session" },
                        photoUrl = if (hasGoogleInfo) storedPhotoUrl?.takeIf { it.isNotBlank() } else null,
                        isGuest = !hasGoogleInfo
                    )
                }
            }
        }
    }
}
