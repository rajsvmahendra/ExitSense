package com.rajsv.exitsense

import com.rajsv.exitsense.data.model.recovery.Conversation
import com.rajsv.exitsense.data.model.recovery.LostAndFoundPost
import com.rajsv.exitsense.data.model.recovery.PostLocation
import com.rajsv.exitsense.data.model.recovery.PostStatus
import com.rajsv.exitsense.data.model.recovery.PostType
import com.rajsv.exitsense.data.repository.recovery.ConversationGateway
import com.rajsv.exitsense.data.repository.recovery.LostAndFoundGateway
import com.rajsv.exitsense.data.repository.recovery.RecoveryIdentity
import com.rajsv.exitsense.ui.screens.recovery.CreatePostViewModel
import com.rajsv.exitsense.ui.screens.recovery.PostDetailViewModel
import com.rajsv.exitsense.ui.screens.recovery.RecoveryFeedTab
import com.rajsv.exitsense.ui.screens.recovery.RecoveryFeedViewModel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
import org.junit.Assert.*
import org.junit.Test

class RecoveryPhase3CViewModelTest {

    private val aliceIdentity = RecoveryIdentity(
        uid = "uid-alice",
        publicId = "EXT-2026-ALIC1",
        maskedPublicId = "EXT-••LIC1",
        displayName = "Alice"
    )

    private val bobIdentity = RecoveryIdentity(
        uid = "uid-bob",
        publicId = "EXT-2026-BOB22",
        maskedPublicId = "EXT-••OB22",
        displayName = "Bob"
    )

    private class FakeLostAndFoundGateway(
        initialPosts: List<LostAndFoundPost> = emptyList(),
        var shouldFailFeed: Boolean = false,
        var shouldFailMutation: Boolean = false
    ) : LostAndFoundGateway {
        val postsFlow = MutableStateFlow(initialPosts)
        val createdPosts = mutableListOf<LostAndFoundPost>()
        val updatedPosts = mutableListOf<LostAndFoundPost>()

        override suspend fun createPost(post: LostAndFoundPost): Result<String> {
            if (shouldFailMutation) return Result.failure(RuntimeException("Network offline"))
            val id = "created-${createdPosts.size + 1}"
            val stored = post.copy(id = id)
            createdPosts.add(stored)
            postsFlow.value = postsFlow.value + stored
            return Result.success(id)
        }

        override suspend fun getPost(postId: String): Result<LostAndFoundPost?> {
            if (shouldFailMutation) return Result.failure(RuntimeException("Network offline"))
            return Result.success(postsFlow.value.firstOrNull { it.id == postId })
        }

        override fun observePost(postId: String): Flow<LostAndFoundPost?> {
            return postsFlow.map { list -> list.firstOrNull { it.id == postId } }
        }

        override fun observeFeedPosts(): Flow<List<LostAndFoundPost>> {
            if (shouldFailFeed) {
                return flow { throw RuntimeException("network unavailable") }
            }
            return postsFlow.map { list ->
                list.filter {
                    it.status == PostStatus.ACTIVE ||
                        it.status == PostStatus.IN_CONTACT ||
                        it.status == PostStatus.RETURNED
                }
            }
        }

        override fun observeUserPosts(userId: String): Flow<List<LostAndFoundPost>> {
            return postsFlow.map { list -> list.filter { it.createdByUid == userId } }
        }

        override suspend fun updatePost(post: LostAndFoundPost): Result<Unit> {
            if (shouldFailMutation) return Result.failure(RuntimeException("Network offline"))
            updatedPosts.add(post)
            postsFlow.value = postsFlow.value.map { if (it.id == post.id) post else it }
            return Result.success(Unit)
        }

        override suspend fun updatePostStatus(postId: String, status: PostStatus): Result<Unit> {
            if (shouldFailMutation) return Result.failure(RuntimeException("Network offline"))
            postsFlow.value = postsFlow.value.map {
                if (it.id == postId) it.copy(status = status) else it
            }
            return Result.success(Unit)
        }

        override suspend fun closePost(postId: String): Result<Unit> {
            return updatePostStatus(postId, PostStatus.CLOSED)
        }

        override suspend fun deletePost(postId: String): Result<Unit> {
            if (shouldFailMutation) return Result.failure(RuntimeException("Network offline"))
            postsFlow.value = postsFlow.value.filterNot { it.id == postId }
            return Result.success(Unit)
        }
    }

    private class FakeConversationGateway(
        var shouldFail: Boolean = false
    ) : ConversationGateway {
        val createdForPosts = mutableListOf<Pair<String, String>>()

        override suspend fun getConversation(conversationId: String): Result<Conversation?> =
            Result.success(null)

        override fun observeConversation(conversationId: String): Flow<Conversation?> =
            MutableStateFlow(null)

        override fun observeUserConversations(userId: String): Flow<List<Conversation>> =
            MutableStateFlow(emptyList())

        override suspend fun findConversationForPost(postId: String, currentUid: String): Result<Conversation?> =
            Result.success(null)

        override suspend fun getOrCreateConversation(
            post: LostAndFoundPost,
            currentUid: String,
            currentPublicId: String
        ): Result<String> {
            if (post.isOwner(currentUid)) {
                return Result.failure(IllegalArgumentException("Cannot start a conversation on your own post"))
            }
            if (shouldFail) return Result.failure(RuntimeException("Network offline"))
            val convId = "${post.id}_$currentUid"
            createdForPosts.add(post.id to currentUid)
            return Result.success(convId)
        }

        override suspend fun closeConversation(conversationId: String): Result<Unit> =
            Result.success(Unit)
    }

    private fun samplePost(
        id: String,
        type: PostType,
        owner: RecoveryIdentity,
        category: String = "Electronics",
        status: PostStatus = PostStatus.ACTIVE,
        title: String = "Sample $id",
        area: String = "Central Station"
    ) = LostAndFoundPost(
        id = id,
        type = type,
        title = title,
        description = "Detailed description for $title",
        category = category,
        location = PostLocation(37.77, -122.42, area),
        eventTime = 1790856000000L,
        createdByUid = owner.uid,
        creatorPublicId = owner.publicId,
        posterDisplayName = owner.displayName,
        status = status
    )

    @Test
    fun testFeedTabsSearchCategoryAndErrorRecovery() {
        val testScope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        try {
            val posts = listOf(
                samplePost("p1", PostType.LOST, aliceIdentity, "Wallet & ID", PostStatus.ACTIVE, "Brown Wallet", "Union Square"),
                samplePost("p2", PostType.FOUND, bobIdentity, "Keys", PostStatus.IN_CONTACT, "Silver Keychain", "Metro Gate"),
                samplePost("p3", PostType.FOUND, bobIdentity, "Electronics", PostStatus.RETURNED, "Blue Earbuds", "Library"),
                samplePost("p4", PostType.LOST, aliceIdentity, "Bags", PostStatus.CLOSED, "Canvas Tote", "Park Bench")
            )
            val gateway = FakeLostAndFoundGateway(posts)
            val vm = RecoveryFeedViewModel(gateway, customScope = testScope)

            vm.startObserving(aliceIdentity.uid)

            // ALL excludes CLOSED posts (3 feed posts visible)
            assertFalse(vm.uiState.value.isLoading)
            assertEquals(3, vm.uiState.value.filteredPosts.size)

            // LOST tab shows ACTIVE/IN_CONTACT LOST posts
            vm.onTabSelected(RecoveryFeedTab.LOST)
            assertEquals(listOf("p1"), vm.uiState.value.filteredPosts.map { it.id })

            // FOUND tab shows ACTIVE/IN_CONTACT FOUND posts (excludes RETURNED)
            vm.onTabSelected(RecoveryFeedTab.FOUND)
            assertEquals(listOf("p2"), vm.uiState.value.filteredPosts.map { it.id })

            // RETURNED tab shows returned posts
            vm.onTabSelected(RecoveryFeedTab.RETURNED)
            assertEquals(listOf("p3"), vm.uiState.value.filteredPosts.map { it.id })

            // MY_POSTS includes Alice's CLOSED post too
            vm.onTabSelected(RecoveryFeedTab.MY_POSTS)
            assertEquals(setOf("p1", "p4"), vm.uiState.value.filteredPosts.map { it.id }.toSet())

            // Search and Category filter
            vm.onTabSelected(RecoveryFeedTab.ALL)
            vm.onSearchQueryChanged("Metro")
            assertEquals(listOf("p2"), vm.uiState.value.filteredPosts.map { it.id })

            vm.onSearchQueryChanged("")
            vm.onCategorySelected("Wallet & ID")
            assertEquals(listOf("p1"), vm.uiState.value.filteredPosts.map { it.id })

            vm.clearFilters()
            assertEquals(3, vm.uiState.value.filteredPosts.size)

            // Offline error handling and retry
            gateway.shouldFailFeed = true
            vm.retry(aliceIdentity.uid)
            assertNotNull(vm.uiState.value.errorMessage)
            assertTrue(vm.uiState.value.isOfflineError)

            gateway.shouldFailFeed = false
            vm.retry(aliceIdentity.uid)
            assertNull(vm.uiState.value.errorMessage)
            assertEquals(3, vm.uiState.value.filteredPosts.size)
        } finally {
            testScope.cancel()
        }
    }

    @Test
    fun testCreatePostValidationRoundingAndEditLocks() = runBlocking {
        val gateway = FakeLostAndFoundGateway()
        val vm = CreatePostViewModel(gateway, customScope = this)

        // Submitting empty form triggers field errors without calling repository
        vm.submitPost(aliceIdentity)
        yield()
        assertNotNull(vm.uiState.value.titleError)
        assertNotNull(vm.uiState.value.locationError)
        assertTrue(gateway.createdPosts.isEmpty())

        // Valid LOST post rounds coordinates to 2 decimals
        vm.onPostTypeSelected(PostType.LOST)
        vm.onTitleChanged("Passport Cover")
        vm.onDescriptionChanged("Navy blue leather cover")
        vm.onCategorySelected("Documents")
        vm.onAreaDetected(37.774928, -122.419415, "Downtown Terminal")
        vm.submitPost(aliceIdentity, nowMs = 1790860000000L)
        yield()

        assertEquals(1, gateway.createdPosts.size)
        val saved = gateway.createdPosts.first()
        assertEquals(PostType.LOST, saved.type)
        assertEquals("Passport Cover", saved.title)
        assertEquals(37.77, saved.location.latitude, 0.0001)
        assertEquals(-122.42, saved.location.longitude, 0.0001)
        assertEquals(saved.id, vm.uiState.value.savedPostId)

        // Edit mode locks postType and rejects non-owners or RETURNED posts
        val returnedPost = samplePost("p-ret", PostType.FOUND, aliceIdentity, status = PostStatus.RETURNED)
        gateway.postsFlow.value = gateway.postsFlow.value + returnedPost

        val editReturnedVm = CreatePostViewModel(gateway, customScope = this)
        editReturnedVm.loadPostForEdit("p-ret", aliceIdentity.uid)
        yield()
        assertTrue(editReturnedVm.uiState.value.errorMessage?.contains("Returned") == true)

        val nonOwnerVm = CreatePostViewModel(gateway, customScope = this)
        nonOwnerVm.loadPostForEdit(saved.id, bobIdentity.uid)
        yield()
        assertTrue(nonOwnerVm.uiState.value.errorMessage?.contains("creator") == true)

        val ownerEditVm = CreatePostViewModel(gateway, customScope = this)
        ownerEditVm.loadPostForEdit(saved.id, aliceIdentity.uid)
        yield()
        assertTrue(ownerEditVm.uiState.value.isEditMode)
        ownerEditVm.onPostTypeSelected(PostType.FOUND) // Should remain LOST
        assertEquals(PostType.LOST, ownerEditVm.uiState.value.postType)
        ownerEditVm.onTitleChanged("Passport Cover (Updated)")
        ownerEditVm.submitPost(aliceIdentity)
        yield()
        assertEquals("Passport Cover (Updated)", gateway.updatedPosts.first().title)
    }

    @Test
    fun testPostDetailOwnerActionsAndContactPrevention() {
        val testScope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        try {
            val activePost = samplePost("p-detail", PostType.LOST, aliceIdentity, status = PostStatus.ACTIVE)
            val gateway = FakeLostAndFoundGateway(listOf(activePost))
            val convGateway = FakeConversationGateway()

            // Owner view: close -> reopen -> delete
            val ownerVm = PostDetailViewModel(gateway, convGateway, customScope = testScope)
            ownerVm.observePost("p-detail", aliceIdentity.uid)
            assertTrue(ownerVm.uiState.value.isOwner)

            // Self-contact prevented
            ownerVm.contactPoster(aliceIdentity)
            assertTrue(ownerVm.uiState.value.errorMessage?.contains("own post") == true)

            ownerVm.closePost()
            assertEquals(PostStatus.CLOSED, ownerVm.uiState.value.post?.status)

            ownerVm.reopenPost()
            assertEquals(PostStatus.ACTIVE, ownerVm.uiState.value.post?.status)

            // Non-owner view: initiates conversation safely
            val bobVm = PostDetailViewModel(gateway, convGateway, customScope = testScope)
            bobVm.observePost("p-detail", bobIdentity.uid)
            assertFalse(bobVm.uiState.value.isOwner)
            bobVm.contactPoster(bobIdentity)
            assertEquals("p-detail_uid-bob", bobVm.uiState.value.navigatedConversationId)
            assertEquals(listOf("p-detail" to "uid-bob"), convGateway.createdForPosts)

            // Owner deletes active post
            ownerVm.deletePost()
            assertTrue(ownerVm.uiState.value.isDeleted)
        } finally {
            testScope.cancel()
        }
    }
}
