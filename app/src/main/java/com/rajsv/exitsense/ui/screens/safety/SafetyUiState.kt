package com.rajsv.exitsense.ui.screens.safety

import com.rajsv.exitsense.data.model.safety.SafetyScoreResult
import com.rajsv.exitsense.data.model.safety.SafetyZone

/**
 * UI State for the Tourist Safety screen and Home Safety card.
 */
data class SafetyUiState(
    val selectedZone: SafetyZone? = null,
    val allZones: List<SafetyZone> = emptyList(),
    val scoreResult: SafetyScoreResult? = null,
    val isLoading: Boolean = false,
    val errorMessage: String? = null
) {
    /**
     * True if there is an active safety zone currently selected or available.
     */
    val hasActiveZone: Boolean
        get() = selectedZone != null && selectedZone.isActive

    /**
     * Formatted score string (e.g. "80", "100") or "--" when insufficient data.
     */
    val formattedScore: String
        get() = scoreResult?.score?.toString() ?: "--"

    /**
     * True if safety score data is available and grounded in an active zone.
     */
    val hasSufficientData: Boolean
        get() = scoreResult?.hasSufficientData == true
}
