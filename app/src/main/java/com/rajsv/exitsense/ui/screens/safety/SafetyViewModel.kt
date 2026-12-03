package com.rajsv.exitsense.ui.screens.safety

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.rajsv.exitsense.data.model.safety.SafetyZone
import com.rajsv.exitsense.data.repository.safety.SafetyZonesRepository
import com.rajsv.exitsense.service.safety.SafetyScoreCalculator
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * ViewModel managing the Tourist Safety UI experience and score evaluation.
 */
class SafetyViewModel(
    private val customScope: CoroutineScope? = null
) : ViewModel() {

    private val scope: CoroutineScope
        get() = customScope ?: viewModelScope

    private val _uiState = MutableStateFlow(SafetyUiState())
    val uiState: StateFlow<SafetyUiState> = _uiState.asStateFlow()

    private var currentSelectedZoneId: String? = null

    /**
     * Starts observing safety zones from [SafetyZonesRepository].
     */
    fun observeZones(context: Context) {
        _uiState.update { it.copy(isLoading = true) }
        scope.launch {
            try {
                SafetyZonesRepository.getAllSafetyZones(context).collect { zones ->
                    updateZonesInternal(zones, currentSelectedZoneId)
                }
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        errorMessage = e.message ?: "Failed to load safety zones"
                    )
                }
            }
        }
    }

    /**
     * Directly sets zones in memory (useful for testing and instant updates).
     */
    fun setZones(zones: List<SafetyZone>, selectedZoneId: String? = null) {
        currentSelectedZoneId = selectedZoneId
        updateZonesInternal(zones, selectedZoneId)
    }

    /**
     * Selects a specific safety zone by ID to inspect its local safety score and advisory.
     */
    fun selectZoneById(zoneId: String?) {
        currentSelectedZoneId = zoneId
        val currentZones = _uiState.value.allZones
        updateZonesInternal(currentZones, zoneId)
    }

    private fun updateZonesInternal(zones: List<SafetyZone>, preferredZoneId: String?) {
        val selected = if (!preferredZoneId.isNullOrBlank()) {
            zones.firstOrNull { it.id == preferredZoneId }
        } else {
            // Default to the first active zone, or null if none active
            zones.firstOrNull { it.isActive }
        }

        val scoreResult = SafetyScoreCalculator.calculate(selected)

        _uiState.update {
            it.copy(
                allZones = zones,
                selectedZone = selected,
                scoreResult = scoreResult,
                isLoading = false,
                errorMessage = null
            )
        }
    }
}
