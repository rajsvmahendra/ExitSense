package com.rajsv.exitsense

import android.content.Context
import com.rajsv.exitsense.data.model.recovery.Conversation
import com.rajsv.exitsense.data.model.recovery.ConversationStatus
import com.rajsv.exitsense.data.model.recovery.LostAndFoundPost
import com.rajsv.exitsense.data.model.recovery.PostLocation
import com.rajsv.exitsense.data.model.recovery.PostStatus
import com.rajsv.exitsense.data.model.recovery.PostType
import com.rajsv.exitsense.data.model.recovery.ReturnRecord
import com.rajsv.exitsense.data.model.recovery.ReturnStatus
import com.rajsv.exitsense.data.repository.AccountDeletionBackend
import com.rajsv.exitsense.data.repository.AccountDeletionRepository
import com.rajsv.exitsense.data.repository.AccountDeletionResult
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class AccountDeletionTest {

    private val uid = "uid-disposable-tester"

    private val samplePosts = listOf(
        LostAndFoundPost(
            id = "p-active",
            type = PostType.LOST,
            title = "Active Item",
            description = "Sample active item",
            category = "Keys",
            location = PostLocation(37.77, -122.42, "Downtown"),
            eventTime = 1790856000000L,
            createdByUid = uid,
            creatorPublicId = "EXT-2026-TEST1",
            status = PostStatus.ACTIVE
        ),
        LostAndFoundPost(
            id = "p-closed",
            type = PostType.FOUND,
            title = "Closed Item",
            description = "Sample closed item",
            category = "Bags",
            location = PostLocation(37.77, -122.42, "Downtown"),
            eventTime = 1790856000000L,
            createdByUid = uid,
            creatorPublicId = "EXT-2026-TEST1",
            status = PostStatus.CLOSED
        ),
        LostAndFoundPost(
            id = "p-in-contact",
            type = PostType.LOST,
            title = "In Contact Item",
            description = "Sample in-contact item",
            category = "Wallet & ID",
            location = PostLocation(37.77, -122.42, "Downtown"),
            eventTime = 1790856000000L,
            createdByUid = uid,
            creatorPublicId = "EXT-2026-TEST1",
            status = PostStatus.IN_CONTACT
        ),
        LostAndFoundPost(
            id = "p-returned",
            type = PostType.FOUND,
            title = "Returned Item",
            description = "Sample returned item",
            category = "Electronics",
            location = PostLocation(37.77, -122.42, "Downtown"),
            eventTime = 1790856000000L,
            createdByUid = uid,
            creatorPublicId = "EXT-2026-TEST1",
            status = PostStatus.RETURNED
        )
    )

    private class FakeDeletionBackend(
        var signedInUid: String? = "uid-disposable-tester",
        var staleAuth: Boolean = false,
        var posts: List<LostAndFoundPost> = emptyList(),
        var conversations: List<Conversation> = emptyList(),
        var returnRecords: List<ReturnRecord> = emptyList(),
        var failDeletePostId: String? = null,
        var failClosePostId: String? = null,
        var failCancelReturnId: String? = null,
        var failScrubProfile: Boolean = false,
        var failAuthDelete: Throwable? = null
    ) : AccountDeletionBackend {
        val deletedPostIds = mutableListOf<String>()
        val closedPosts = mutableListOf<LostAndFoundPost>()
        val cancelledReturnIds = mutableListOf<String>()
        var profileScrubbed = false
        var authDeleted = false
        var localCleared = false
        var reauthCalled = false

        override fun currentUid(): String? = signedInUid

        override fun isRecentSignInRequired(recentWindowMs: Long): Boolean = staleAuth

        override suspend fun reauthenticateWithGoogleToken(idToken: String): Result<Unit> {
            reauthCalled = true
            staleAuth = false
            return Result.success(Unit)
        }

        override suspend fun getUserConversations(uid: String) = Result.success(conversations)

        override suspend fun getUserReturnRecords(uid: String) = Result.success(returnRecords)

        override suspend fun cancelPendingReturnRecord(returnId: String, callerUid: String): Result<Unit> {
            if (returnId == failCancelReturnId) {
                return Result.failure(RuntimeException("Network offline cancelling handover"))
            }
            cancelledReturnIds.add(returnId)
            returnRecords = returnRecords.map {
                if (it.returnId == returnId) it.copy(status = ReturnStatus.CANCELLED) else it
            }
            return Result.success(Unit)
        }

        override suspend fun getUserRecoveryPosts(uid: String) = Result.success(posts)

        override suspend fun closeAndAnonymizeRecoveryPost(post: LostAndFoundPost): Result<Unit> {
            if (post.id == failClosePostId) {
                return Result.failure(RuntimeException("Network offline closing shared post"))
            }
            val closedCopy = post.copy(
                status = PostStatus.CLOSED,
                posterDisplayName = AccountDeletionRepository.DELETED_USER_LABEL
            )
            closedPosts.add(closedCopy)
            posts = posts.map { if (it.id == post.id) closedCopy else it }
            return Result.success(Unit)
        }

        override suspend fun deleteRecoveryPost(postId: String): Result<Unit> {
            if (postId == failDeletePostId) {
                return Result.failure(RuntimeException("Network offline during post delete"))
            }
            deletedPostIds.add(postId)
            return Result.success(Unit)
        }

        override suspend fun scrubUserProfilePii(uid: String): Result<Unit> {
            if (failScrubProfile) {
                return Result.failure(RuntimeException("Profile scrub unavailable"))
            }
            profileScrubbed = true
            return Result.success(Unit)
        }

        override suspend fun deleteFirebaseAuthAccount(): Result<Unit> {
            failAuthDelete?.let { return Result.failure(it) }
            authDeleted = true
            return Result.success(Unit)
        }

        override suspend fun clearLocalAppData(context: Context?) {
            localCleared = true
        }
    }

    @Test
    fun deleteAccount_success_deletesUnsharedActiveClosed_closesInContact_preservesReturned() = runBlocking {
        val backend = FakeDeletionBackend(posts = samplePosts)
        val repo = AccountDeletionRepository(backend)

        val result = repo.deleteAccount(null)

        assertTrue(result is AccountDeletionResult.Success)
        assertEquals(listOf("p-active", "p-closed"), backend.deletedPostIds)
        assertEquals(listOf("p-in-contact"), backend.closedPosts.map { it.id })
        assertEquals(PostStatus.CLOSED, backend.closedPosts.single().status)
        assertEquals(AccountDeletionRepository.DELETED_USER_LABEL, backend.closedPosts.single().posterDisplayName)
        assertFalse(backend.deletedPostIds.contains("p-returned"))
        assertTrue(backend.profileScrubbed)
        assertTrue(backend.authDeleted)
        assertTrue(backend.localCleared)
    }

    @Test
    fun deleteAccount_activePostWithConversation_isClosedAndAnonymizedNeverDeleted() = runBlocking {
        val sharedActive = samplePosts.first { it.id == "p-active" }.copy(posterDisplayName = "Real Alice")
        val conversation = Conversation(
            conversationId = "conv-shared-1",
            postId = "p-active",
            participantUids = listOf(uid, "uid-bob"),
            participantPublicIds = listOf("EXT-2026-TEST1", "EXT-2026-BOB2"),
            status = ConversationStatus.ACTIVE
        )
        val backend = FakeDeletionBackend(
            posts = listOf(sharedActive),
            conversations = listOf(conversation)
        )
        val repo = AccountDeletionRepository(backend)

        val result = repo.deleteAccount(null)

        assertTrue(result is AccountDeletionResult.Success)
        assertTrue("Post with existing conversation must never be deleted", backend.deletedPostIds.isEmpty())
        assertEquals(1, backend.closedPosts.size)
        assertEquals(PostStatus.CLOSED, backend.closedPosts.single().status)
        assertEquals("Deleted User", backend.closedPosts.single().posterDisplayName)
        assertTrue(backend.profileScrubbed)
        assertTrue(backend.authDeleted)
    }

    @Test
    fun deleteAccount_pendingReturnRecord_isCancelled_andLinkedPostClosedNeverDeleted() = runBlocking {
        val linkedActive = samplePosts.first { it.id == "p-active" }
        val pendingReturn = ReturnRecord(
            returnId = "ret-pending-1",
            postId = "p-active",
            reporterUid = uid,
            finderUid = "uid-bob",
            reporterPublicId = "EXT-2026-TEST1",
            finderPublicId = "EXT-2026-BOB2",
            reporterConfirmed = true,
            finderConfirmed = false,
            status = ReturnStatus.PENDING
        )
        val confirmedReturn = ReturnRecord(
            returnId = "ret-confirmed-1",
            postId = "p-returned",
            reporterUid = uid,
            finderUid = "uid-bob",
            reporterPublicId = "EXT-2026-TEST1",
            finderPublicId = "EXT-2026-BOB2",
            reporterConfirmed = true,
            finderConfirmed = true,
            status = ReturnStatus.CONFIRMED
        )
        val backend = FakeDeletionBackend(
            posts = listOf(linkedActive, samplePosts.first { it.id == "p-returned" }),
            returnRecords = listOf(pendingReturn, confirmedReturn)
        )
        val repo = AccountDeletionRepository(backend)

        val result = repo.deleteAccount(null)

        assertTrue(result is AccountDeletionResult.Success)
        assertEquals(listOf("ret-pending-1"), backend.cancelledReturnIds)
        assertFalse(backend.cancelledReturnIds.contains("ret-confirmed-1"))
        assertTrue(backend.deletedPostIds.isEmpty())
        assertEquals(listOf("p-active"), backend.closedPosts.map { it.id })
        assertEquals(ReturnStatus.CANCELLED, backend.returnRecords.first { it.returnId == "ret-pending-1" }.status)
        assertEquals(ReturnStatus.CONFIRMED, backend.returnRecords.first { it.returnId == "ret-confirmed-1" }.status)
    }

    @Test
    fun deleteAccount_offlineRetry_recoversCleanlyAfterFailure() = runBlocking {
        val backend = FakeDeletionBackend(
            posts = samplePosts,
            failDeletePostId = "p-closed"
        )
        val repo = AccountDeletionRepository(backend)

        val failedAttempt = repo.deleteAccount(null)
        assertTrue(failedAttempt is AccountDeletionResult.Failure)
        assertFalse(backend.authDeleted)
        assertFalse(backend.localCleared)

        // Retry after connectivity returns
        backend.failDeletePostId = null
        val retryAttempt = repo.deleteAccount(null)
        assertTrue(retryAttempt is AccountDeletionResult.Success)
        assertTrue(backend.authDeleted)
        assertTrue(backend.localCleared)
    }

    @Test
    fun deleteAccount_staleAuth_requestsReauthBeforeAnyCloudOrLocalWrites() = runBlocking {
        val backend = FakeDeletionBackend(staleAuth = true, posts = samplePosts)
        val repo = AccountDeletionRepository(backend)

        val firstAttempt = repo.deleteAccount(null)
        assertTrue(firstAttempt is AccountDeletionResult.RequiresReauthentication)
        assertTrue(backend.deletedPostIds.isEmpty())
        assertFalse(backend.profileScrubbed)
        assertFalse(backend.authDeleted)
        assertFalse(backend.localCleared)

        // After reauthenticating with fresh Google token, deletion proceeds cleanly
        assertTrue(repo.reauthenticateWithGoogleToken("fresh-token").isSuccess)
        val retryAttempt = repo.deleteAccount(null)
        assertTrue(backend.reauthCalled)
        assertTrue(retryAttempt is AccountDeletionResult.Success)
        assertTrue(backend.authDeleted)
        assertTrue(backend.localCleared)
    }

    @Test
    fun deleteAccount_partialOrOfflineFailure_neverReportsSuccess_andPreservesAuthAndLocalData() = runBlocking {
        val backend = FakeDeletionBackend(
            posts = samplePosts,
            failDeletePostId = "p-closed"
        )
        val repo = AccountDeletionRepository(backend)

        val result = repo.deleteAccount(null)

        assertTrue(result is AccountDeletionResult.Failure)
        val failure = result as AccountDeletionResult.Failure
        assertTrue(failure.isOffline)
        assertTrue(failure.partialCleanupOccurred)
        assertFalse(backend.authDeleted)
        assertFalse(backend.localCleared)
    }

    @Test
    fun deleteAccount_guestUser_returnsNoCloudAccount_withoutClearingLocal() = runBlocking {
        val backend = FakeDeletionBackend(signedInUid = null)
        val repo = AccountDeletionRepository(backend)

        assertFalse(repo.hasSignedInCloudAccount())
        val result = repo.deleteAccount(null)
        assertTrue(result is AccountDeletionResult.NoCloudAccount)
        assertFalse(backend.localCleared)
    }
}
