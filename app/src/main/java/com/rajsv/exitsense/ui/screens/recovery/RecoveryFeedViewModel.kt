package com.rajsv.exitsense.ui.screens.recovery

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.rajsv.exitsense.data.model.recovery.LostAndFoundPost
import com.rajsv.exitsense.data.model.recovery.PostStatus
import com.rajsv.exitsense.data.model.recovery.PostType
import com.rajsv.exitsense.data.repository.recovery.LostAndFoundGateway
import com.rajsv.exitsense.data.repository.recovery.LostAndFoundRepository
import com.rajsv.exitsense.data.repository.recovery.RecoveryIdentityRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * ViewModel driving [RecoveryFeedScreen] with real-time Firestore post streams,
 * tab switching, search, category filtering, and offline/error state management.
 */
class RecoveryFeedViewModel(
    private val lostAndFoundGateway: LostAndFoundGateway = LostAndFoundRepository(),
    private val customScope: CoroutineScope? = null
) : ViewModel() {

    private val scope: CoroutineScope
        get() = customScope ?: viewModelScope

    private val _uiState = MutableStateFlow(RecoveryFeedUiState())
    val uiState: StateFlow<RecoveryFeedUiState> = _uiState.asStateFlow()

    private var observationJob: Job? = null
    private var observedUid: String? = null

    /**
     * Starts observing real-time community posts and the current user's own posts.
     */
    fun startObserving(currentUid: String) {
        if (currentUid.isBlank()) return
        if (observationJob?.isActive == true && observedUid == currentUid) return

        observedUid = currentUid
        observationJob?.cancel()
        _uiState.update { it.copy(isLoading = true, errorMessage = null, isOfflineError = false) }

        observationJob = scope.launch {
            combine(
                lostAndFoundGateway.observeFeedPosts(),
                lostAndFoundGateway.observeUserPosts(currentUid)
            ) { feed, mine ->
                feed to mine
            }
                .catch { throwable ->
                    val (msg, offline) = mapRecoveryError(
                        throwable,
                        "Unable to load community posts."
                    )
                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            errorMessage = msg,
                            isOfflineError = offline
                        )
                    }
                }
                .collect { (feed, mine) ->
                    _uiState.update { current ->
                        val filtered = filterPosts(
                            feedPosts = feed,
                            userPosts = mine,
                            tab = current.selectedTab,
                            query = current.searchQuery,
                            category = current.selectedCategory
                        )
                        current.copy(
                            isLoading = false,
                            feedPosts = feed,
                            userPosts = mine,
                            filteredPosts = filtered,
                            errorMessage = null,
                            isOfflineError = false
                        )
                    }
                }
        }
    }

    fun retry(currentUid: String) {
        observedUid = null
        observationJob?.cancel()
        startObserving(currentUid)
    }

    fun onTabSelected(tab: RecoveryFeedTab) {
        _uiState.update { current ->
            current.copy(
                selectedTab = tab,
                filteredPosts = filterPosts(
                    feedPosts = current.feedPosts,
                    userPosts = current.userPosts,
                    tab = tab,
                    query = current.searchQuery,
                    category = current.selectedCategory
                )
            )
        }
    }

    fun onSearchQueryChanged(query: String) {
        _uiState.update { current ->
            current.copy(
                searchQuery = query,
                filteredPosts = filterPosts(
                    feedPosts = current.feedPosts,
                    userPosts = current.userPosts,
                    tab = current.selectedTab,
                    query = query,
                    category = current.selectedCategory
                )
            )
        }
    }

    fun onCategorySelected(category: String) {
        _uiState.update { current ->
            current.copy(
                selectedCategory = category,
                filteredPosts = filterPosts(
                    feedPosts = current.feedPosts,
                    userPosts = current.userPosts,
                    tab = current.selectedTab,
                    query = current.searchQuery,
                    category = category
                )
            )
        }
    }

    fun clearFilters() {
        _uiState.update { current ->
            current.copy(
                selectedTab = RecoveryFeedTab.ALL,
                searchQuery = "",
                selectedCategory = RecoveryCategories.ALL,
                filteredPosts = filterPosts(
                    feedPosts = current.feedPosts,
                    userPosts = current.userPosts,
                    tab = RecoveryFeedTab.ALL,
                    query = "",
                    category = RecoveryCategories.ALL
                )
            )
        }
    }

    companion object {
        fun filterPosts(
            feedPosts: List<LostAndFoundPost>,
            userPosts: List<LostAndFoundPost>,
            tab: RecoveryFeedTab,
            query: String,
            category: String
        ): List<LostAndFoundPost> {
            val baseList = when (tab) {
                RecoveryFeedTab.ALL -> feedPosts
                RecoveryFeedTab.LOST -> feedPosts.filter {
                    it.type == PostType.LOST &&
                        (it.status == PostStatus.ACTIVE || it.status == PostStatus.IN_CONTACT)
                }
                RecoveryFeedTab.FOUND -> feedPosts.filter {
                    it.type == PostType.FOUND &&
                        (it.status == PostStatus.ACTIVE || it.status == PostStatus.IN_CONTACT)
                }
                RecoveryFeedTab.RETURNED -> feedPosts.filter { it.status == PostStatus.RETURNED }
                RecoveryFeedTab.MY_POSTS -> userPosts
            }

            val trimmedQuery = query.trim()
            return baseList.filter { post ->
                val matchesCategory = category == RecoveryCategories.ALL ||
                    post.category.equals(category, ignoreCase = true)

                val matchesQuery = if (trimmedQuery.isEmpty()) {
                    true
                } else {
                    val maskedId = RecoveryIdentityRepository.maskPublicId(post.creatorPublicId)
                    post.title.contains(trimmedQuery, ignoreCase = true) ||
                        post.description.contains(trimmedQuery, ignoreCase = true) ||
                        post.category.contains(trimmedQuery, ignoreCase = true) ||
                        post.location.formattedDisplayName().contains(trimmedQuery, ignoreCase = true) ||
                        maskedId.contains(trimmedQuery, ignoreCase = true)
                }

                matchesCategory && matchesQuery
            }
        }
    }
}
