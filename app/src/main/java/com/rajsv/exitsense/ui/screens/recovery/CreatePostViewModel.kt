package com.rajsv.exitsense.ui.screens.recovery

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.rajsv.exitsense.data.model.Location
import com.rajsv.exitsense.data.model.recovery.LostAndFoundPost
import com.rajsv.exitsense.data.model.recovery.PostLocation
import com.rajsv.exitsense.data.model.recovery.PostStatus
import com.rajsv.exitsense.data.model.recovery.PostType
import com.rajsv.exitsense.data.repository.LocationsRepository
import com.rajsv.exitsense.data.repository.recovery.LostAndFoundGateway
import com.rajsv.exitsense.data.repository.recovery.LostAndFoundRepository
import com.rajsv.exitsense.data.repository.recovery.RecoveryIdentity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * ViewModel for creating and editing LOST/FOUND posts with strict input validation,
 * approximate coordinate rounding, and clock-skew protection.
 */
class CreatePostViewModel(
    private val lostAndFoundGateway: LostAndFoundGateway = LostAndFoundRepository(),
    private val customScope: CoroutineScope? = null
) : ViewModel() {

    private val scope: CoroutineScope
        get() = customScope ?: viewModelScope

    private val _uiState = MutableStateFlow(CreatePostUiState())
    val uiState: StateFlow<CreatePostUiState> = _uiState.asStateFlow()

    private var savedPlacesJob: Job? = null
    private var loadedPostId: String? = null

    fun observeSavedPlaces(context: Context) {
        if (savedPlacesJob?.isActive == true) return
        savedPlacesJob = scope.launch {
            LocationsRepository.getLocations(context).collect { places ->
                _uiState.update { it.copy(savedPlaces = places) }
            }
        }
    }

    /**
     * Loads an existing post when editing, verifying ownership and non-terminal status.
     */
    fun loadPostForEdit(postId: String?, currentUid: String) {
        if (postId.isNullOrBlank()) return
        if (loadedPostId == postId) return
        loadedPostId = postId

        scope.launch {
            _uiState.update {
                it.copy(
                    isLoadingInitial = true,
                    isEditMode = true,
                    editingPostId = postId,
                    errorMessage = null
                )
            }
            val result = lostAndFoundGateway.getPost(postId)
            result.fold(
                onSuccess = { post ->
                    when {
                        post == null -> {
                            _uiState.update {
                                it.copy(
                                    isLoadingInitial = false,
                                    errorMessage = "Post not found or was deleted."
                                )
                            }
                        }
                        !post.isOwner(currentUid) -> {
                            _uiState.update {
                                it.copy(
                                    isLoadingInitial = false,
                                    errorMessage = "Only the post creator can edit this listing."
                                )
                            }
                        }
                        post.status == PostStatus.RETURNED -> {
                            _uiState.update {
                                it.copy(
                                    isLoadingInitial = false,
                                    errorMessage = "Returned posts are locked to preserve handover records."
                                )
                            }
                        }
                        else -> {
                            _uiState.update {
                                it.copy(
                                    isLoadingInitial = false,
                                    isEditMode = true,
                                    editingPostId = post.id,
                                    editingOriginalPost = post,
                                    postType = post.type,
                                    title = post.title,
                                    description = post.description,
                                    category = post.category,
                                    locationDisplayName = post.location.formattedDisplayName(),
                                    approximateLatitude = post.location.latitude,
                                    approximateLongitude = post.location.longitude,
                                    eventTimeMs = post.eventTime,
                                    errorMessage = null
                                )
                            }
                        }
                    }
                },
                onFailure = { throwable ->
                    val (msg, offline) = mapRecoveryError(throwable, "Failed to load post for editing.")
                    _uiState.update {
                        it.copy(
                            isLoadingInitial = false,
                            errorMessage = msg,
                            isOfflineError = offline
                        )
                    }
                }
            )
        }
    }

    fun onPostTypeSelected(type: PostType) {
        if (_uiState.value.isEditMode) return // Type is immutable once created per firestore.rules
        _uiState.update { it.copy(postType = type) }
    }

    fun onTitleChanged(value: String) {
        _uiState.update {
            it.copy(
                title = value.take(LostAndFoundRepository.MAX_TITLE_LENGTH),
                titleError = null,
                errorMessage = null
            )
        }
    }

    fun onDescriptionChanged(value: String) {
        _uiState.update {
            it.copy(
                description = value.take(LostAndFoundRepository.MAX_DESCRIPTION_LENGTH),
                errorMessage = null
            )
        }
    }

    fun onCategorySelected(category: String) {
        _uiState.update {
            it.copy(
                category = category.take(LostAndFoundRepository.MAX_CATEGORY_LENGTH),
                categoryError = null,
                errorMessage = null
            )
        }
    }

    fun onLocationDisplayNameChanged(value: String) {
        _uiState.update {
            it.copy(
                locationDisplayName = value.take(120),
                locationError = null,
                errorMessage = null
            )
        }
    }

    fun onSavedPlaceSelected(place: Location) {
        val approx = PostLocation(
            latitude = place.latitude,
            longitude = place.longitude,
            displayName = place.name.ifBlank { place.address.ifBlank { "Saved Area" } }
        ).toApproximate()
        _uiState.update {
            it.copy(
                locationDisplayName = approx.displayName,
                approximateLatitude = approx.latitude,
                approximateLongitude = approx.longitude,
                locationError = null,
                errorMessage = null
            )
        }
    }

    fun onAreaDetectionStarted() {
        _uiState.update { it.copy(isDetectingArea = true, errorMessage = null) }
    }

    fun onAreaDetected(latitude: Double, longitude: Double, areaName: String) {
        val approx = PostLocation(
            latitude = latitude,
            longitude = longitude,
            displayName = areaName.ifBlank { "Current Neighborhood" }
        ).toApproximate()
        _uiState.update {
            it.copy(
                isDetectingArea = false,
                locationDisplayName = approx.displayName,
                approximateLatitude = approx.latitude,
                approximateLongitude = approx.longitude,
                locationError = null
            )
        }
    }

    fun onAreaDetectionFailed(message: String) {
        _uiState.update { it.copy(isDetectingArea = false, errorMessage = message) }
    }

    fun onEventTimeSelected(epochMs: Long) {
        val clamped = LostAndFoundRepository.clampEventTime(epochMs)
        _uiState.update {
            it.copy(
                eventTimeMs = clamped,
                eventTimeError = null,
                errorMessage = null
            )
        }
    }

    fun submitPost(identity: RecoveryIdentity, nowMs: Long = System.currentTimeMillis()) {
        val current = _uiState.value
        if (current.isSaving) return

        val cleanTitle = current.title.trim()
        val cleanCategory = current.category.trim()
        val cleanArea = current.locationDisplayName.trim()
        val cleanDesc = current.description.trim()

        val titleErr = when {
            cleanTitle.isBlank() -> "Enter an item title"
            cleanTitle.length > LostAndFoundRepository.MAX_TITLE_LENGTH ->
                "Title cannot exceed ${LostAndFoundRepository.MAX_TITLE_LENGTH} characters"
            else -> null
        }
        val categoryErr = if (cleanCategory.isBlank()) "Select a category" else null
        val locationErr = if (cleanArea.isBlank()) "Enter an approximate area or neighborhood" else null
        val timeErr = if (current.eventTimeMs <= 0L) "Select when the item was lost or found" else null

        if (titleErr != null || categoryErr != null || locationErr != null || timeErr != null) {
            _uiState.update {
                it.copy(
                    titleError = titleErr,
                    categoryError = categoryErr,
                    locationError = locationErr,
                    eventTimeError = timeErr
                )
            }
            return
        }

        val approxLocation = PostLocation(
            latitude = current.approximateLatitude,
            longitude = current.approximateLongitude,
            displayName = cleanArea
        ).toApproximate()
        val safeEventTime = LostAndFoundRepository.clampEventTime(current.eventTimeMs, nowMs)

        scope.launch {
            _uiState.update { it.copy(isSaving = true, errorMessage = null, isOfflineError = false) }

            if (current.isEditMode) {
                val original = current.editingOriginalPost
                if (original == null) {
                    _uiState.update {
                        it.copy(isSaving = false, errorMessage = "Original post is not loaded.")
                    }
                    return@launch
                }
                val updatedPost = original.copy(
                    title = cleanTitle,
                    description = cleanDesc,
                    category = cleanCategory,
                    location = approxLocation,
                    eventTime = safeEventTime,
                    posterDisplayName = "ExitSense Member"
                )
                val res = lostAndFoundGateway.updatePost(updatedPost)
                res.fold(
                    onSuccess = {
                        _uiState.update { it.copy(isSaving = false, savedPostId = original.id) }
                    },
                    onFailure = { throwable ->
                        val (msg, offline) = mapRecoveryError(throwable, "Could not update post.")
                        _uiState.update {
                            it.copy(isSaving = false, errorMessage = msg, isOfflineError = offline)
                        }
                    }
                )
            } else {
                val newPost = LostAndFoundPost(
                    id = "",
                    type = current.postType,
                    title = cleanTitle,
                    description = cleanDesc,
                    category = cleanCategory,
                    imageUrls = emptyList(),
                    location = approxLocation,
                    eventTime = safeEventTime,
                    createdByUid = identity.uid,
                    creatorPublicId = identity.publicId,
                    posterDisplayName = "ExitSense Member",
                    status = PostStatus.ACTIVE
                )
                val res = lostAndFoundGateway.createPost(newPost)
                res.fold(
                    onSuccess = { createdId ->
                        _uiState.update { it.copy(isSaving = false, savedPostId = createdId) }
                    },
                    onFailure = { throwable ->
                        val (msg, offline) = mapRecoveryError(throwable, "Could not publish post.")
                        _uiState.update {
                            it.copy(isSaving = false, errorMessage = msg, isOfflineError = offline)
                        }
                    }
                )
            }
        }
    }
}
