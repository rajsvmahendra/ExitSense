package com.rajsv.exitsense.data.model

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.google.firebase.auth.FirebaseAuth
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

val Context.userDataStore: DataStore<Preferences> by preferencesDataStore(name = "user_data")

object UserDataStore {

    private val IS_LOGGED_IN = booleanPreferencesKey("is_logged_in")
    private val AUTH_MODE = stringPreferencesKey("auth_mode")
    private val ACTIVE_ACCOUNT_ID = stringPreferencesKey("active_account_id")
    private val USER_NAME = stringPreferencesKey("user_name")
    private val USER_EMAIL = stringPreferencesKey("user_email")
    private val USER_PHOTO_URL = stringPreferencesKey("user_photo_url")
    private val IS_FIRST_LOGIN = booleanPreferencesKey("is_first_login")

    private fun resolveEffectiveAuthMode(preferences: Preferences): AuthMode {
        val isLoggedIn = preferences[IS_LOGGED_IN] ?: false
        if (!isLoggedIn) return AuthMode.NONE

        val storedMode = AuthMode.fromStorage(preferences[AUTH_MODE])
        if (storedMode != AuthMode.NONE) return storedMode

        val email = preferences[USER_EMAIL].orEmpty()
        val name = preferences[USER_NAME].orEmpty()
        val firebaseUid = runCatching { FirebaseAuth.getInstance().currentUser }
            .getOrNull()
            ?.takeIf { !it.isAnonymous && it.uid.isNotBlank() }
            ?.uid

        return when {
            email.equals(AccountScope.LEGACY_GUEST_EMAIL, ignoreCase = true) -> AuthMode.GUEST
            firebaseUid != null -> AuthMode.GOOGLE
            name.equals("Guest", ignoreCase = true) -> AuthMode.GUEST
            else -> AuthMode.NONE
        }
    }

    private fun resolveScopeIdFromPreferences(preferences: Preferences): String? {
        val isLoggedIn = preferences[IS_LOGGED_IN] ?: false
        val authMode = resolveEffectiveAuthMode(preferences)
        val activeAccountId = preferences[ACTIVE_ACCOUNT_ID]
        val email = preferences[USER_EMAIL]
        val firebaseUid = runCatching { FirebaseAuth.getInstance().currentUser }
            .getOrNull()
            ?.takeIf { !it.isAnonymous && it.uid.isNotBlank() }
            ?.uid

        return AccountScope.resolveScopeId(
            isLoggedIn = isLoggedIn,
            authMode = authMode,
            activeAccountId = activeAccountId,
            email = email,
            firebaseUid = firebaseUid
        )
    }

    // Check if user is logged in
    fun isLoggedIn(context: Context): Flow<Boolean> {
        return context.userDataStore.data.map { preferences ->
            preferences[IS_LOGGED_IN] ?: false
        }
    }

    // Get effective auth mode (GUEST, GOOGLE, or NONE)
    fun getAuthMode(context: Context): Flow<AuthMode> {
        return context.userDataStore.data.map { preferences ->
            resolveEffectiveAuthMode(preferences)
        }.distinctUntilChanged()
    }

    // Reactive isolated account scope ID ("guest" or "google_<uid>", or null when logged out)
    fun getActiveScopeIdFlow(context: Context): Flow<String?> {
        return context.userDataStore.data.map { preferences ->
            resolveScopeIdFromPreferences(preferences)
        }.distinctUntilChanged()
    }

    suspend fun getCurrentScopeId(context: Context): String? {
        return getActiveScopeIdFlow(context).first()
    }

    // Display-safe user name (never leaks previous Google identity in Guest mode)
    fun getUserName(context: Context): Flow<String> {
        return context.userDataStore.data.map { preferences ->
            when (resolveEffectiveAuthMode(preferences)) {
                AuthMode.GUEST -> "Guest"
                AuthMode.GOOGLE -> preferences[USER_NAME]?.takeIf { it.isNotBlank() } ?: "User"
                AuthMode.NONE -> ""
            }
        }
    }

    // Display-safe user email (never shows guest@exitsense.app or leaked Google email in Guest mode)
    fun getUserEmail(context: Context): Flow<String> {
        return context.userDataStore.data.map { preferences ->
            when (resolveEffectiveAuthMode(preferences)) {
                AuthMode.GUEST -> ""
                AuthMode.GOOGLE -> preferences[USER_EMAIL] ?: ""
                AuthMode.NONE -> ""
            }
        }
    }

    // Display-safe photo URL (always null outside verified Google sessions)
    fun getUserPhotoUrl(context: Context): Flow<String?> {
        return context.userDataStore.data.map { preferences ->
            if (resolveEffectiveAuthMode(preferences) == AuthMode.GOOGLE) {
                preferences[USER_PHOTO_URL]?.takeIf { it.isNotBlank() }
            } else {
                null
            }
        }
    }

    fun getAccountProfile(context: Context): Flow<AccountProfile> {
        return context.userDataStore.data.map { preferences ->
            val mode = resolveEffectiveAuthMode(preferences)
            AccountScope.normalizeProfileForDisplay(
                authMode = mode,
                storedName = preferences[USER_NAME] ?: "",
                storedEmail = preferences[USER_EMAIL] ?: "",
                storedPhotoUrl = preferences[USER_PHOTO_URL]
            )
        }.distinctUntilChanged()
    }

    suspend fun loginAsGuest(context: Context) {
        context.userDataStore.edit { preferences ->
            preferences[IS_LOGGED_IN] = true
            preferences[AUTH_MODE] = AuthMode.GUEST.storageValue
            preferences[ACTIVE_ACCOUNT_ID] = AccountScope.GUEST_SCOPE_ID
            preferences[USER_NAME] = "Guest"
            preferences[USER_EMAIL] = ""
            preferences.remove(USER_PHOTO_URL)
        }
    }

    suspend fun loginAsGoogle(
        context: Context,
        uid: String,
        name: String,
        email: String,
        photoUrl: String? = null
    ) {
        context.userDataStore.edit { preferences ->
            preferences[IS_LOGGED_IN] = true
            preferences[AUTH_MODE] = AuthMode.GOOGLE.storageValue
            preferences[ACTIVE_ACCOUNT_ID] = uid
            preferences[USER_NAME] = name
            preferences[USER_EMAIL] = email
            if (!photoUrl.isNullOrBlank()) {
                preferences[USER_PHOTO_URL] = photoUrl
            } else {
                preferences.remove(USER_PHOTO_URL)
            }
        }
    }

    /**
     * Reconciles persisted local auth metadata with live FirebaseAuth state on app startup
     * without deleting or overwriting account data stores.
     */
    suspend fun reconcileAuthState(context: Context) {
        val prefs = context.userDataStore.data.first()
        val isLoggedIn = prefs[IS_LOGGED_IN] ?: false
        val storedMode = AuthMode.fromStorage(prefs[AUTH_MODE])
        val storedAccountId = prefs[ACTIVE_ACCOUNT_ID].orEmpty()
        val storedName = prefs[USER_NAME].orEmpty()
        val storedEmail = prefs[USER_EMAIL].orEmpty()
        val storedPhoto = prefs[USER_PHOTO_URL]
        val firebaseUser = runCatching { FirebaseAuth.getInstance().currentUser }
            .getOrNull()
            ?.takeIf { !it.isAnonymous && it.uid.isNotBlank() }

        if (!isLoggedIn) {
            if (storedMode != AuthMode.NONE ||
                storedAccountId.isNotEmpty() ||
                storedName.isNotEmpty() ||
                storedEmail.isNotEmpty() ||
                storedPhoto != null
            ) {
                logout(context)
            }
            return
        }

        when (storedMode) {
            AuthMode.GUEST -> {
                if (firebaseUser != null) {
                    runCatching { FirebaseAuth.getInstance().signOut() }
                }
                if (storedAccountId != AccountScope.GUEST_SCOPE_ID ||
                    storedName != "Guest" ||
                    storedEmail.isNotEmpty() ||
                    storedPhoto != null
                ) {
                    loginAsGuest(context)
                }
            }
            AuthMode.GOOGLE -> {
                if (firebaseUser == null) {
                    logout(context)
                } else if (storedAccountId != firebaseUser.uid ||
                    storedName.isBlank() ||
                    storedEmail.isBlank()
                ) {
                    loginAsGoogle(
                        context = context,
                        uid = firebaseUser.uid,
                        name = firebaseUser.displayName ?: storedName.ifBlank { "User" },
                        email = firebaseUser.email ?: storedEmail,
                        photoUrl = firebaseUser.photoUrl?.toString()
                    )
                }
            }
            AuthMode.NONE -> {
                val looksLikeLegacyGuest =
                    storedEmail.equals(AccountScope.LEGACY_GUEST_EMAIL, ignoreCase = true) ||
                        (firebaseUser == null && storedName.equals("Guest", ignoreCase = true))
                when {
                    looksLikeLegacyGuest -> {
                        if (firebaseUser != null) {
                            runCatching { FirebaseAuth.getInstance().signOut() }
                        }
                        loginAsGuest(context)
                    }
                    firebaseUser != null -> {
                        loginAsGoogle(
                            context = context,
                            uid = firebaseUser.uid,
                            name = firebaseUser.displayName ?: storedName.ifBlank { "User" },
                            email = firebaseUser.email ?: storedEmail,
                            photoUrl = firebaseUser.photoUrl?.toString() ?: storedPhoto
                        )
                    }
                    else -> logout(context)
                }
            }
        }
    }

    // Login user
    suspend fun login(context: Context, name: String, email: String, photoUrl: String? = null) {
        val isExplicitGuest = email.equals(AccountScope.LEGACY_GUEST_EMAIL, ignoreCase = true) ||
            (name.equals("Guest", ignoreCase = true) && email.isBlank() && photoUrl.isNullOrBlank())
        if (isExplicitGuest) {
            loginAsGuest(context)
        } else {
            val uid = runCatching { com.google.firebase.auth.FirebaseAuth.getInstance().currentUser?.uid }.getOrNull().orEmpty()
            loginAsGoogle(context, uid = uid, name = name, email = email, photoUrl = photoUrl)
        }
    }

    // Set first login complete
    suspend fun setFirstLoginComplete(context: Context) {
        context.userDataStore.edit { preferences ->
            preferences[IS_FIRST_LOGIN] = false
        }
    }

    // Logout user
    suspend fun logout(context: Context) {
        context.userDataStore.edit { preferences ->
            preferences[IS_LOGGED_IN] = false
            preferences[AUTH_MODE] = AuthMode.NONE.storageValue
            preferences[ACTIVE_ACCOUNT_ID] = ""
            preferences[USER_NAME] = ""
            preferences[USER_EMAIL] = ""
            preferences.remove(USER_PHOTO_URL)
        }
    }

    // Clear all user data
    suspend fun clearAllData(context: Context) {
        context.userDataStore.edit { preferences ->
            preferences.clear()
        }
    }
}