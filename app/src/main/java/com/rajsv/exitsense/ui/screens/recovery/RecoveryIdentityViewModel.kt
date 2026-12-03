package com.rajsv.exitsense.ui.screens.recovery

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.rajsv.exitsense.data.repository.AuthRepository
import com.rajsv.exitsense.data.repository.recovery.RecoveryIdentityGateway
import com.rajsv.exitsense.data.repository.recovery.RecoveryIdentityRepository
import com.rajsv.exitsense.data.repository.recovery.RecoveryIdentityResult
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * Manages Firebase authentication gating and Public ID provisioning for Recovery Network screens.
 */
class RecoveryIdentityViewModel(
    private val identityRepository: RecoveryIdentityGateway = RecoveryIdentityRepository(),
    private val customScope: CoroutineScope? = null
) : ViewModel() {

    private val scope: CoroutineScope
        get() = customScope ?: viewModelScope

    private val _uiState = MutableStateFlow<RecoveryIdentityUiState>(RecoveryIdentityUiState.Idle)
    val uiState: StateFlow<RecoveryIdentityUiState> = _uiState.asStateFlow()

    /**
     * Checks Firebase Auth and ensures `/public_ids/{publicId}` + `/users/{uid}` are provisioned.
     */
    fun checkAndProvisionIdentity(context: Context?) {
        scope.launch {
            _uiState.value = RecoveryIdentityUiState.Loading
            when (val res = identityRepository.ensureProvisionedIdentity(context)) {
                is RecoveryIdentityResult.UnauthenticatedGuest -> {
                    _uiState.value = RecoveryIdentityUiState.UnauthenticatedGuest
                }
                is RecoveryIdentityResult.Ready -> {
                    _uiState.value = RecoveryIdentityUiState.Ready(res.identity)
                }
                is RecoveryIdentityResult.Error -> {
                    _uiState.value = RecoveryIdentityUiState.Error(res.message)
                }
            }
        }
    }

    /**
     * Upgrades a Guest session via existing [AuthRepository.signInWithGoogle] and immediately
     * provisions the user's Public ID for Recovery Network access.
     */
    fun upgradeGuestWithGoogle(context: Context, idToken: String, authRepository: AuthRepository) {
        scope.launch {
            _uiState.value = RecoveryIdentityUiState.Loading
            val authResult = authRepository.signInWithGoogle(idToken)
            if (authResult.isFailure) {
                _uiState.value = RecoveryIdentityUiState.Error(
                    authResult.exceptionOrNull()?.localizedMessage ?: "Google Sign-In failed"
                )
                return@launch
            }
            when (val res = identityRepository.ensureProvisionedIdentity(context)) {
                is RecoveryIdentityResult.UnauthenticatedGuest -> {
                    _uiState.value = RecoveryIdentityUiState.UnauthenticatedGuest
                }
                is RecoveryIdentityResult.Ready -> {
                    _uiState.value = RecoveryIdentityUiState.Ready(res.identity)
                }
                is RecoveryIdentityResult.Error -> {
                    _uiState.value = RecoveryIdentityUiState.Error(res.message)
                }
            }
        }
    }
}
