package com.rajsv.exitsense.ui.screens.tourist

import android.content.Context
import android.graphics.Bitmap
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.rajsv.exitsense.data.model.tourist.DigitalTouristId
import com.rajsv.exitsense.data.model.tourist.TouristIdQrPayload
import com.rajsv.exitsense.data.model.tourist.TouristIdQrPayloadBuilder
import com.rajsv.exitsense.data.repository.tourist.TouristIdRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class TouristIdUiState(
    val isLoading: Boolean = true,
    val touristId: DigitalTouristId? = null,
    val qrPayload: TouristIdQrPayload? = null,
    val qrContent: String? = null,
    val qrBitmap: Bitmap? = null
)

class TouristIdViewModel : ViewModel() {

    private val _uiState = MutableStateFlow(TouristIdUiState())
    val uiState: StateFlow<TouristIdUiState> = _uiState.asStateFlow()

    private var isObserving = false

    fun observeTouristId(context: Context) {
        if (isObserving) return
        isObserving = true

        viewModelScope.launch {
            TouristIdRepository.getTouristId(context).collectLatest { id ->
                if (id != null) {
                    val payload = TouristIdQrPayloadBuilder.fromTouristId(id)
                    val encoded = TouristIdQrPayloadBuilder.encode(payload)
                    val bitmap = withContext(Dispatchers.Default) {
                        QrCodeGenerator.generateQrBitmap(encoded, size = 512)
                    }

                    _uiState.value = TouristIdUiState(
                        isLoading = false,
                        touristId = id,
                        qrPayload = payload,
                        qrContent = encoded,
                        qrBitmap = bitmap
                    )
                } else {
                    _uiState.value = TouristIdUiState(
                        isLoading = false,
                        touristId = null,
                        qrPayload = null,
                        qrContent = null,
                        qrBitmap = null
                    )
                }
            }
        }
    }

    fun createTouristId(context: Context, name: String, nationality: String? = null) {
        viewModelScope.launch {
            val newId = TouristIdRepository.createDefaultId(name, nationality)
            TouristIdRepository.saveTouristId(context, newId)
        }
    }

    fun clearTouristId(context: Context) {
        viewModelScope.launch {
            TouristIdRepository.clearTouristId(context)
        }
    }
}
