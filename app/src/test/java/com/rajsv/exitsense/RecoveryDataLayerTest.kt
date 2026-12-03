package com.rajsv.exitsense

import com.google.firebase.firestore.FirebaseFirestoreException
import com.rajsv.exitsense.data.model.recovery.*
import com.rajsv.exitsense.data.repository.recovery.*
import com.rajsv.exitsense.ui.screens.recovery.RecoveryIdentityUiState
import com.rajsv.exitsense.ui.screens.recovery.RecoveryIdentityViewModel
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class RecoveryDataLayerTest {

    private val sampleLocation = PostLocation(
        latitude = 37.7749,
        longitude = -122.4194,
        displayName = "Union Square, San Francisco",
        placeTag = "Hotel Lobby"
    )

    private val sampleLostPost = LostAndFoundPost(
        id = "post-lost-101",
        type = PostType.LOST,
        title = "Black Leather Wallet",
        description = "Left on counter near entrance with ID and credit cards",
        category = "Accessories",
        imageUrls = emptyList(),
        location = sampleLocation,
        eventTime = 1790856000000L,
        createdAt = 1790856100000L,
        updatedAt = 1790856100000L,
        createdByUid = "firebase-auth-uid-user-a",
        creatorPublicId = "EXT-2026-X89K2",
        posterDisplayName = "Tourist Explorer",
        status = PostStatus.ACTIVE,
        linkedPostId = null,
        matchStatus = MatchStatus.NONE,
        returnedByPublicId = null,
        returnedToPublicId = null,
        returnedAt = null
    )

    private val sampleFoundPost = LostAndFoundPost(
        id = "post-found-202",
        type = PostType.FOUND,
        title = "Keys with Blue Keychain",
        description = "Found near the fountain",
        category = "Keys",
        imageUrls = emptyList(),
        location = sampleLocation.copy(placeTag = "Fountain Bench"),
        eventTime = 1790857000000L,
        createdAt = 1790857100000L,
        updatedAt = 1790857100000L,
        createdByUid = "firebase-auth-uid-user-b",
        creatorPublicId = "EXT-2026-T71Z9",
        posterDisplayName = "Good Samaritan",
        status = PostStatus.ACTIVE,
        linkedPostId = null,
        matchStatus = MatchStatus.NONE
    )

    // =========================================================================
    // 1. LOST AND FOUND POST SERIALIZATION & DESERIALIZATION
    // =========================================================================
    @Test
    fun testLostPostSerializationAndDeserialization() {
        val map = sampleLostPost.toDocumentMap()
        assertNotNull(map)
        assertEquals("post-lost-101", map["id"])
        assertEquals("LOST", map["type"])
        assertEquals("Black Leather Wallet", map["title"])
        assertEquals("firebase-auth-uid-user-a", map["createdByUid"])
        assertEquals("EXT-2026-X89K2", map["creatorPublicId"])
        assertEquals("ACTIVE", map["status"])

        val parsed = LostAndFoundPost.fromDocument("post-lost-101", map)
        assertNotNull(parsed)
        assertEquals(sampleLostPost.id, parsed?.id)
        assertEquals(sampleLostPost.type, parsed?.type)
        assertEquals(sampleLostPost.title, parsed?.title)
        assertEquals(sampleLostPost.description, parsed?.description)
        assertEquals(sampleLostPost.category, parsed?.category)
        assertEquals(sampleLostPost.location.latitude, parsed?.location?.latitude)
        assertEquals(sampleLostPost.location.displayName, parsed?.location?.displayName)
        assertEquals(sampleLostPost.location.placeTag, parsed?.location?.placeTag)
        assertEquals(sampleLostPost.createdByUid, parsed?.createdByUid)
        assertEquals(sampleLostPost.creatorPublicId, parsed?.creatorPublicId)
        assertEquals(sampleLostPost.posterUid, parsed?.posterUid)
        assertEquals(sampleLostPost.posterPublicId, parsed?.posterPublicId)
        assertEquals(sampleLostPost.status, parsed?.status)
    }

    @Test
    fun testFoundPostSerializationAndDeserialization() {
        val map = sampleFoundPost.toDocumentMap()
        assertEquals("FOUND", map["type"])
        assertEquals("Keys with Blue Keychain", map["title"])

        val parsed = LostAndFoundPost.fromDocument("post-found-202", map)
        assertNotNull(parsed)
        assertEquals(PostType.FOUND, parsed?.type)
        assertEquals("Keys with Blue Keychain", parsed?.title)
        assertEquals("EXT-2026-T71Z9", parsed?.creatorPublicId)
    }

    // =========================================================================
    // 2. ENUM VALUES INTEGRITY
    // =========================================================================
    @Test
    fun testPostTypeEnumValues() {
        assertEquals(2, PostType.values().size)
        assertTrue(PostType.values().contains(PostType.LOST))
        assertTrue(PostType.values().contains(PostType.FOUND))
        assertNotEquals(PostType.LOST, PostType.FOUND)
    }

    @Test
    fun testPostStatusEnumValues() {
        assertEquals(4, PostStatus.values().size)
        assertEquals(PostStatus.ACTIVE, PostStatus.valueOf("ACTIVE"))
        assertEquals(PostStatus.IN_CONTACT, PostStatus.valueOf("IN_CONTACT"))
        assertEquals(PostStatus.RETURNED, PostStatus.valueOf("RETURNED"))
        assertEquals(PostStatus.CLOSED, PostStatus.valueOf("CLOSED"))
    }

    @Test
    fun testMatchStatusEnumValues() {
        assertEquals(3, MatchStatus.values().size)
        assertEquals(MatchStatus.NONE, MatchStatus.valueOf("NONE"))
        assertEquals(MatchStatus.POSSIBLE_MATCH, MatchStatus.valueOf("POSSIBLE_MATCH"))
        assertEquals(MatchStatus.CONFIRMED_LINK, MatchStatus.valueOf("CONFIRMED_LINK"))
    }

    @Test
    fun testConversationStatusEnumValues() {
        assertEquals(3, ConversationStatus.values().size)
        assertEquals(ConversationStatus.ACTIVE, ConversationStatus.valueOf("ACTIVE"))
        assertEquals(ConversationStatus.ARCHIVED, ConversationStatus.valueOf("ARCHIVED"))
        assertEquals(ConversationStatus.CLOSED, ConversationStatus.valueOf("CLOSED"))
    }

    @Test
    fun testReturnStatusEnumValues() {
        assertEquals(3, ReturnStatus.values().size)
        assertEquals(ReturnStatus.PENDING, ReturnStatus.valueOf("PENDING"))
        assertEquals(ReturnStatus.CONFIRMED, ReturnStatus.valueOf("CONFIRMED"))
        assertEquals(ReturnStatus.CANCELLED, ReturnStatus.valueOf("CANCELLED"))
    }

    // =========================================================================
    // 3. OPTIONAL FIELDS AND NULL SAFETY
    // =========================================================================
    @Test
    fun testOptionalFieldsHandlingInPost() {
        val minimalPost = LostAndFoundPost(
            id = "min-post",
            type = PostType.LOST,
            title = "Scarf",
            description = "",
            category = "Clothing",
            location = PostLocation(35.6762, 139.6503, "Tokyo Station"),
            eventTime = 1790000000000L,
            createdByUid = "uid-123",
            creatorPublicId = "EXT-2026-A1B2C"
        )

        val map = minimalPost.toDocumentMap()
        assertNull(map["placeTag"])
        assertNull(map["linkedPostId"])
        assertNull(map["returnedByPublicId"])
        assertNull(map["returnedToPublicId"])
        assertNull(map["returnedAt"])
        assertTrue((map["imageUrls"] as List<*>).isEmpty())

        val parsed = LostAndFoundPost.fromDocument("min-post", map)
        assertNotNull(parsed)
        assertNull(parsed?.location?.placeTag)
        assertNull(parsed?.linkedPostId)
        assertNull(parsed?.returnedAt)
        assertEquals(MatchStatus.NONE, parsed?.matchStatus)
        assertEquals(PostStatus.ACTIVE, parsed?.status)
    }

    // =========================================================================
    // 4. MALFORMED / MISSING FIRESTORE DATA
    // =========================================================================
    @Test
    fun testMissingRequiredFieldsReturnsNull() {
        // Missing type
        val missingTypeMap = mapOf<String, Any?>(
            "title" to "Item",
            "createdByUid" to "uid-1",
            "location" to sampleLocation.toMap()
        )
        assertNull(LostAndFoundPost.fromDocument("id", missingTypeMap))

        // Missing title
        val missingTitleMap = mapOf<String, Any?>(
            "type" to "LOST",
            "createdByUid" to "uid-1",
            "location" to sampleLocation.toMap()
        )
        assertNull(LostAndFoundPost.fromDocument("id", missingTitleMap))

        // Missing createdByUid
        val missingUidMap = mapOf<String, Any?>(
            "type" to "LOST",
            "title" to "Item",
            "location" to sampleLocation.toMap()
        )
        assertNull(LostAndFoundPost.fromDocument("id", missingUidMap))

        // Missing location
        val missingLocMap = mapOf<String, Any?>(
            "type" to "LOST",
            "title" to "Item",
            "createdByUid" to "uid-1"
        )
        assertNull(LostAndFoundPost.fromDocument("id", missingLocMap))

        // Corrupted type
        val corruptedTypeMap = mapOf<String, Any?>(
            "type" to "INVALID_TYPE",
            "title" to "Item",
            "createdByUid" to "uid-1",
            "location" to sampleLocation.toMap()
        )
        assertNull(LostAndFoundPost.fromDocument("id", corruptedTypeMap))
    }

    // =========================================================================
    // 5. POST OWNERSHIP LOGIC
    // =========================================================================
    @Test
    fun testPostOwnershipValidation() {
        val ownerUid = "firebase-auth-uid-user-a"
        val strangerUid = "firebase-auth-uid-user-b"

        assertTrue(sampleLostPost.isOwner(ownerUid))
        assertFalse(sampleLostPost.isOwner(strangerUid))
        assertFalse(sampleLostPost.isOwner(null))
        assertFalse(sampleLostPost.isOwner(""))
        assertFalse(sampleLostPost.isOwner("   "))
    }

    // =========================================================================
    // 6. CONVERSATION MODEL TESTS
    // =========================================================================
    @Test
    fun testConversationSerializationAndParticipants() {
        val conversation = Conversation(
            conversationId = "conv-101",
            postId = "post-lost-101",
            participantUids = listOf("uid-user-a", "uid-user-b"),
            participantPublicIds = listOf("EXT-2026-X89K2", "EXT-2026-T71Z9"),
            createdAt = 1790858000000L,
            updatedAt = 1790858100000L,
            status = ConversationStatus.ACTIVE,
            lastMessage = "I have your wallet",
            lastMessageTimestamp = 1790858100000L
        )

        val map = conversation.toDocumentMap()
        assertEquals("conv-101", map["conversationId"])
        assertEquals("post-lost-101", map["postId"])
        assertEquals("I have your wallet", map["lastMessage"])

        val parsed = Conversation.fromDocument("conv-101", map)
        assertNotNull(parsed)
        assertEquals(conversation.conversationId, parsed?.conversationId)
        assertEquals(conversation.postId, parsed?.postId)
        assertEquals(2, parsed?.participantUids?.size)
        assertEquals(2, parsed?.participantPublicIds?.size)
        assertEquals("I have your wallet", parsed?.lastMessage)

        // Test participant check
        assertTrue(conversation.isParticipant("uid-user-a"))
        assertTrue(conversation.isParticipant("uid-user-b"))
        assertFalse(conversation.isParticipant("stranger-uid"))
        assertFalse(conversation.isParticipant(null))
    }

    @Test
    fun testMalformedConversationReturnsNull() {
        val emptyParticipantsMap = mapOf<String, Any?>(
            "postId" to "post-1",
            "participantUids" to emptyList<String>()
        )
        assertNull(Conversation.fromDocument("conv-1", emptyParticipantsMap))

        val missingPostIdMap = mapOf<String, Any?>(
            "participantUids" to listOf("uid-1")
        )
        assertNull(Conversation.fromDocument("conv-1", missingPostIdMap))
    }

    // =========================================================================
    // 7. MESSAGE MODEL TESTS
    // =========================================================================
    @Test
    fun testMessageSerializationAndDeserialization() {
        val message = Message(
            messageId = "msg-001",
            conversationId = "conv-101",
            senderUid = "uid-user-b",
            senderPublicId = "EXT-2026-T71Z9",
            text = "Hello! I found your wallet at the hotel counter.",
            createdAt = 1790858050000L
        )

        val map = message.toDocumentMap()
        assertEquals("msg-001", map["messageId"])
        assertEquals("conv-101", map["conversationId"])
        assertEquals("uid-user-b", map["senderUid"])
        assertEquals("EXT-2026-T71Z9", map["senderPublicId"])
        assertEquals("Hello! I found your wallet at the hotel counter.", map["text"])

        val parsed = Message.fromDocument("msg-001", map)
        assertNotNull(parsed)
        assertEquals(message.messageId, parsed?.messageId)
        assertEquals(message.conversationId, parsed?.conversationId)
        assertEquals(message.senderUid, parsed?.senderUid)
        assertEquals(message.senderPublicId, parsed?.senderPublicId)
        assertEquals(message.text, parsed?.text)
        assertEquals(message.createdAt, parsed?.createdAt)
    }

    @Test
    fun testMalformedMessageReturnsNull() {
        val missingTextMap = mapOf<String, Any?>(
            "conversationId" to "conv-1",
            "senderUid" to "uid-1"
        )
        assertNull(Message.fromDocument("msg-1", missingTextMap))

        val missingSenderMap = mapOf<String, Any?>(
            "conversationId" to "conv-1",
            "text" to "Hello"
        )
        assertNull(Message.fromDocument("msg-1", missingSenderMap))
    }

    // =========================================================================
    // 8. RETURN RECORD MODEL TESTS
    // =========================================================================
    @Test
    fun testReturnRecordSerializationAndStatus() {
        val returnRecord = ReturnRecord(
            returnId = "ret-501",
            postId = "post-lost-101",
            reporterUid = "uid-user-a",
            finderUid = "uid-user-b",
            reporterPublicId = "EXT-2026-X89K2",
            finderPublicId = "EXT-2026-T71Z9",
            verificationCodeHash = "hash_sha256_xyz",
            status = ReturnStatus.CONFIRMED,
            returnedAt = 1790860000000L,
            createdAt = 1790859000000L,
            updatedAt = 1790860000000L
        )

        val map = returnRecord.toDocumentMap()
        assertEquals("ret-501", map["returnId"])
        assertEquals("CONFIRMED", map["status"])
        assertEquals(1790860000000L, map["returnedAt"])

        val parsed = ReturnRecord.fromDocument("ret-501", map)
        assertNotNull(parsed)
        assertEquals(returnRecord.returnId, parsed?.returnId)
        assertEquals(returnRecord.postId, parsed?.postId)
        assertEquals(returnRecord.reporterUid, parsed?.reporterUid)
        assertEquals(returnRecord.finderUid, parsed?.finderUid)
        assertEquals(ReturnStatus.CONFIRMED, parsed?.status)
        assertEquals(returnRecord.verificationCodeHash, parsed?.verificationCodeHash)
        assertEquals(returnRecord.returnedAt, parsed?.returnedAt)

        // Participant check
        assertTrue(returnRecord.isParticipant("uid-user-a"))
        assertTrue(returnRecord.isParticipant("uid-user-b"))
        assertFalse(returnRecord.isParticipant("stranger-uid"))
    }

    @Test
    fun testMalformedReturnRecordReturnsNull() {
        val missingReporterMap = mapOf<String, Any?>(
            "postId" to "post-1",
            "finderUid" to "uid-finder"
        )
        assertNull(ReturnRecord.fromDocument("ret-1", missingReporterMap))

        val missingFinderMap = mapOf<String, Any?>(
            "postId" to "post-1",
            "reporterUid" to "uid-reporter"
        )
        assertNull(ReturnRecord.fromDocument("ret-1", missingFinderMap))
    }

    // =========================================================================
    // 9. PRIVACY BOUNDARIES TEST
    // =========================================================================
    @Test
    fun testPublicPostMapNeverExposesSensitiveAuthOrHardwareData() {
        val map = sampleLostPost.toDocumentMap()
        val serializedString = map.toString().lowercase()

        // Sensitive credentials/device boundaries
        assertFalse(serializedString.contains("authtoken"))
        assertFalse(serializedString.contains("idtoken"))
        assertFalse(serializedString.contains("password"))
        assertFalse(serializedString.contains("imei"))
        assertFalse(serializedString.contains("macaddress"))
        assertFalse(serializedString.contains("androidid"))
        assertFalse(serializedString.contains("email"))
        assertFalse(serializedString.contains("phone"))
    }

    // =========================================================================
    // 10. CONVERSATION METADATA AUTHORIZATION & PREVIEW TESTS
    // =========================================================================
    @Test
    fun testConversationWithSenderUidSerialization() {
        val conversation = Conversation(
            conversationId = "conv-preview-1",
            postId = "post-lost-101",
            participantUids = listOf("uid-user-a", "uid-user-b"),
            participantPublicIds = listOf("EXT-2026-X89K2", "EXT-2026-T71Z9"),
            createdAt = 1790858000000L,
            updatedAt = 1790858200000L,
            status = ConversationStatus.ACTIVE,
            lastMessage = "I have your item ready for handover.",
            lastMessageTimestamp = 1790858200000L,
            lastMessageSenderUid = "uid-user-b"
        )

        val map = conversation.toDocumentMap()
        assertEquals("uid-user-b", map["lastMessageSenderUid"])
        assertEquals("I have your item ready for handover.", map["lastMessage"])
        assertEquals(1790858200000L, map["lastMessageTimestamp"])

        val parsed = Conversation.fromDocument("conv-preview-1", map)
        assertNotNull(parsed)
        assertEquals("uid-user-b", parsed?.lastMessageSenderUid)
        assertEquals("I have your item ready for handover.", parsed?.lastMessage)
        assertEquals(1790858200000L, parsed?.lastMessageTimestamp)
    }

    // =========================================================================
    // 11. MUTUAL TWO-PARTY RETURN CONFIRMATION STATE TRANSITIONS
    // =========================================================================
    @Test
    fun testReturnRecordInitialStateDefaultsToUnconfirmedPending() {
        val initial = ReturnRecord(
            returnId = "ret-pending-1",
            postId = "post-lost-101",
            reporterUid = "uid-reporter",
            finderUid = "uid-finder",
            reporterPublicId = "EXT-2026-X89K2",
            finderPublicId = "EXT-2026-T71Z9"
        )

        assertFalse(initial.reporterConfirmed)
        assertFalse(initial.finderConfirmed)
        assertNull(initial.reporterConfirmedAt)
        assertNull(initial.finderConfirmedAt)
        assertNull(initial.returnedAt)
        assertEquals(ReturnStatus.PENDING, initial.status)

        val map = initial.toDocumentMap()
        assertEquals(false, map["reporterConfirmed"])
        assertEquals(false, map["finderConfirmed"])
        assertNull(map["reporterConfirmedAt"])
        assertNull(map["finderConfirmedAt"])
        assertNull(map["returnedAt"])
        assertEquals("PENDING", map["status"])

        val parsed = ReturnRecord.fromDocument("ret-pending-1", map)
        assertNotNull(parsed)
        assertFalse(parsed!!.reporterConfirmed)
        assertFalse(parsed.finderConfirmed)
        assertNull(parsed.reporterConfirmedAt)
        assertNull(parsed.finderConfirmedAt)
        assertNull(parsed.returnedAt)
        assertEquals(ReturnStatus.PENDING, parsed.status)
    }

    @Test
    fun testReporterConfirmsFirstLeavesRecordPending() {
        val initial = ReturnRecord(
            returnId = "ret-mut-1",
            postId = "post-lost-101",
            reporterUid = "uid-reporter",
            finderUid = "uid-finder",
            reporterPublicId = "EXT-2026-X89K2",
            finderPublicId = "EXT-2026-T71Z9"
        )

        val now = 1790859500000L
        // Reporter confirms first
        val reporterConfirmedState = initial.copy(
            reporterConfirmed = true,
            reporterConfirmedAt = now,
            updatedAt = now
        )

        assertTrue(reporterConfirmedState.reporterConfirmed)
        assertFalse(reporterConfirmedState.finderConfirmed)
        assertEquals(now, reporterConfirmedState.reporterConfirmedAt)
        assertNull(reporterConfirmedState.finderConfirmedAt)
        assertNull(reporterConfirmedState.returnedAt)
        assertEquals(ReturnStatus.PENDING, reporterConfirmedState.status)

        // Then Finder confirms second
        val completedNow = 1790860000000L
        val fullyConfirmedState = reporterConfirmedState.copy(
            finderConfirmed = true,
            finderConfirmedAt = completedNow,
            status = ReturnStatus.CONFIRMED,
            returnedAt = completedNow,
            updatedAt = completedNow
        )

        assertTrue(fullyConfirmedState.reporterConfirmed)
        assertTrue(fullyConfirmedState.finderConfirmed)
        assertEquals(now, fullyConfirmedState.reporterConfirmedAt)
        assertEquals(completedNow, fullyConfirmedState.finderConfirmedAt)
        assertEquals(completedNow, fullyConfirmedState.returnedAt)
        assertEquals(ReturnStatus.CONFIRMED, fullyConfirmedState.status)
    }

    @Test
    fun testFinderConfirmsFirstLeavesRecordPending() {
        val initial = ReturnRecord(
            returnId = "ret-mut-2",
            postId = "post-lost-101",
            reporterUid = "uid-reporter",
            finderUid = "uid-finder",
            reporterPublicId = "EXT-2026-X89K2",
            finderPublicId = "EXT-2026-T71Z9"
        )

        val now = 1790859500000L
        // Finder confirms first
        val finderConfirmedState = initial.copy(
            finderConfirmed = true,
            finderConfirmedAt = now,
            updatedAt = now
        )

        assertFalse(finderConfirmedState.reporterConfirmed)
        assertTrue(finderConfirmedState.finderConfirmed)
        assertNull(finderConfirmedState.reporterConfirmedAt)
        assertEquals(now, finderConfirmedState.finderConfirmedAt)
        assertNull(finderConfirmedState.returnedAt)
        assertEquals(ReturnStatus.PENDING, finderConfirmedState.status)

        // Then Reporter confirms second
        val completedNow = 1790860000000L
        val fullyConfirmedState = finderConfirmedState.copy(
            reporterConfirmed = true,
            reporterConfirmedAt = completedNow,
            status = ReturnStatus.CONFIRMED,
            returnedAt = completedNow,
            updatedAt = completedNow
        )

        assertTrue(fullyConfirmedState.reporterConfirmed)
        assertTrue(fullyConfirmedState.finderConfirmed)
        assertEquals(completedNow, fullyConfirmedState.reporterConfirmedAt)
        assertEquals(now, fullyConfirmedState.finderConfirmedAt)
        assertEquals(completedNow, fullyConfirmedState.returnedAt)
        assertEquals(ReturnStatus.CONFIRMED, fullyConfirmedState.status)
    }

    @Test
    fun testSafeCancellationPolicyTransitionsToTerminalCancelled() {
        val initial = ReturnRecord(
            returnId = "ret-cancel-1",
            postId = "post-lost-101",
            reporterUid = "uid-reporter",
            finderUid = "uid-finder",
            reporterPublicId = "EXT-2026-X89K2",
            finderPublicId = "EXT-2026-T71Z9",
            status = ReturnStatus.PENDING
        )

        val cancelTime = 1790860500000L
        val cancelledState = initial.copy(
            status = ReturnStatus.CANCELLED,
            returnedAt = null,
            updatedAt = cancelTime
        )

        assertEquals(ReturnStatus.CANCELLED, cancelledState.status)
        assertNull(cancelledState.returnedAt)
        assertFalse(cancelledState.reporterConfirmed)
        assertFalse(cancelledState.finderConfirmed)

        val map = cancelledState.toDocumentMap()
        assertEquals("CANCELLED", map["status"])
        assertNull(map["returnedAt"])
    }

    @Test
    fun testParticipantAuthorizationSecurityCheck() {
        val record = ReturnRecord(
            returnId = "ret-auth-1",
            postId = "post-lost-101",
            reporterUid = "uid-reporter",
            finderUid = "uid-finder",
            reporterPublicId = "EXT-2026-X89K2",
            finderPublicId = "EXT-2026-T71Z9"
        )

        assertTrue(record.isParticipant("uid-reporter"))
        assertTrue(record.isParticipant("uid-finder"))
        assertFalse(record.isParticipant("attacker-uid"))
        assertFalse(record.isParticipant(null))
        assertFalse(record.isParticipant(""))
    }

    // =========================================================================
    // 7. ATOMIC RECOVERY CONTRACT & TIMESTAMPS
    // =========================================================================
    @Test
    fun testReturnIdSerializationAndDeserialization() {
        val postWithReturn = sampleLostPost.copy(
            status = PostStatus.RETURNED,
            returnId = "ret-recovery-789",
            returnedAt = 1790860000000L,
            returnedByPublicId = "EXT-2026-T71Z9",
            returnedToPublicId = "EXT-2026-X89K2"
        )
        val map = postWithReturn.toDocumentMap()
        assertEquals("ret-recovery-789", map["returnId"])
        assertEquals("RETURNED", map["status"])

        val parsed = LostAndFoundPost.fromDocument("post-lost-101", map)
        assertNotNull(parsed)
        assertEquals("ret-recovery-789", parsed?.returnId)
        assertEquals(PostStatus.RETURNED, parsed?.status)
        assertEquals(1790860000000L, parsed?.returnedAt)
    }

    @Test
    fun testConversationLastMessageIdSerializationAndDeserialization() {
        val conv = Conversation(
            conversationId = "conv-101",
            postId = "post-lost-101",
            participantUids = listOf("uid-user-a", "uid-user-b"),
            participantPublicIds = listOf("EXT-2026-X89K2", "EXT-2026-T71Z9"),
            lastMessage = "I have your item safe",
            lastMessageTimestamp = 1790858000000L,
            lastMessageSenderUid = "uid-user-b",
            lastMessageId = "msg-atomic-99"
        )
        val map = conv.toDocumentMap()
        assertEquals("msg-atomic-99", map["lastMessageId"])
        assertEquals("I have your item safe", map["lastMessage"])
        assertEquals("uid-user-b", map["lastMessageSenderUid"])

        val parsed = Conversation.fromDocument("conv-101", map)
        assertNotNull(parsed)
        assertEquals("msg-atomic-99", parsed?.lastMessageId)
        assertEquals("I have your item safe", parsed?.lastMessage)
        assertEquals("uid-user-b", parsed?.lastMessageSenderUid)
    }

    @Test
    fun testTimestampParsingWithFirestoreTimestampObject() {
        val testDate = java.util.Date(1790860000000L)
        val firestoreTimestamp = com.google.firebase.Timestamp(testDate)

        val postMap = sampleLostPost.toDocumentMap().toMutableMap()
        postMap["createdAt"] = firestoreTimestamp
        postMap["updatedAt"] = firestoreTimestamp
        postMap["returnedAt"] = firestoreTimestamp

        val parsedPost = LostAndFoundPost.fromDocument("post-lost-101", postMap)
        assertNotNull(parsedPost)
        assertEquals(1790860000000L, parsedPost?.createdAt)
        assertEquals(1790860000000L, parsedPost?.updatedAt)
        assertEquals(1790860000000L, parsedPost?.returnedAt)

        val convMap = mutableMapOf<String, Any?>(
            "conversationId" to "conv-ts",
            "postId" to "post-lost-101",
            "participantUids" to listOf("uid-a", "uid-b"),
            "participantPublicIds" to listOf("EXT-2026-A", "EXT-2026-B"),
            "createdAt" to firestoreTimestamp,
            "updatedAt" to firestoreTimestamp,
            "lastMessageTimestamp" to firestoreTimestamp,
            "lastMessage" to "Hello",
            "lastMessageSenderUid" to "uid-a",
            "lastMessageId" to "msg-ts-1"
        )
        val parsedConv = Conversation.fromDocument("conv-ts", convMap)
        assertNotNull(parsedConv)
        assertEquals(1790860000000L, parsedConv?.createdAt)
        assertEquals(1790860000000L, parsedConv?.updatedAt)
        assertEquals(1790860000000L, parsedConv?.lastMessageTimestamp)

        val returnMap = mutableMapOf<String, Any?>(
            "returnId" to "ret-ts",
            "postId" to "post-lost-101",
            "reporterUid" to "uid-a",
            "finderUid" to "uid-b",
            "reporterPublicId" to "EXT-2026-A",
            "finderPublicId" to "EXT-2026-B",
            "reporterConfirmed" to true,
            "finderConfirmed" to true,
            "reporterConfirmedAt" to firestoreTimestamp,
            "finderConfirmedAt" to firestoreTimestamp,
            "returnedAt" to firestoreTimestamp,
            "createdAt" to firestoreTimestamp,
            "updatedAt" to firestoreTimestamp
        )
        val parsedReturn = ReturnRecord.fromDocument("ret-ts", returnMap)
        assertNotNull(parsedReturn)
        assertEquals(1790860000000L, parsedReturn?.reporterConfirmedAt)
        assertEquals(1790860000000L, parsedReturn?.finderConfirmedAt)
        assertEquals(1790860000000L, parsedReturn?.returnedAt)
        assertEquals(1790860000000L, parsedReturn?.createdAt)
        assertEquals(1790860000000L, parsedReturn?.updatedAt)
    }

    // =========================================================================
    // 13. REPOSITORY INPUT VALIDATION & FAST-FAIL ERROR HANDLING
    // =========================================================================
    @Test
    fun testReturnRecordRepositoryValidationFailures() = runBlocking {
        val repo = ReturnRecordRepository(null)

        // Blank postId
        val res1 = repo.createReturnRecord(
            ReturnRecord(
                returnId = "ret-val-1",
                postId = "",
                reporterUid = "uid-rep",
                finderUid = "uid-fin",
                reporterPublicId = "EXT-A",
                finderPublicId = "EXT-B"
            )
        )
        assertTrue(res1.isFailure)
        assertTrue(res1.exceptionOrNull() is IllegalArgumentException)
        assertEquals("postId cannot be blank", res1.exceptionOrNull()?.message)

        // Blank reporterUid
        val res2 = repo.createReturnRecord(
            ReturnRecord(
                returnId = "ret-val-2",
                postId = "post-1",
                reporterUid = "   ",
                finderUid = "uid-fin",
                reporterPublicId = "EXT-A",
                finderPublicId = "EXT-B"
            )
        )
        assertTrue(res2.isFailure)
        assertTrue(res2.exceptionOrNull() is IllegalArgumentException)
        assertEquals("reporterUid cannot be blank", res2.exceptionOrNull()?.message)

        // Blank finderUid
        val res3 = repo.createReturnRecord(
            ReturnRecord(
                returnId = "ret-val-3",
                postId = "post-1",
                reporterUid = "uid-rep",
                finderUid = "",
                reporterPublicId = "EXT-A",
                finderPublicId = "EXT-B"
            )
        )
        assertTrue(res3.isFailure)
        assertTrue(res3.exceptionOrNull() is IllegalArgumentException)
        assertEquals("finderUid cannot be blank", res3.exceptionOrNull()?.message)

        // Same reporterUid and finderUid
        val res4 = repo.createReturnRecord(
            ReturnRecord(
                returnId = "ret-val-4",
                postId = "post-1",
                reporterUid = "same-uid",
                finderUid = "same-uid",
                reporterPublicId = "EXT-A",
                finderPublicId = "EXT-B"
            )
        )
        assertTrue(res4.isFailure)
        assertTrue(res4.exceptionOrNull() is IllegalArgumentException)
        assertEquals("reporterUid and finderUid must be distinct", res4.exceptionOrNull()?.message)

        // Blank returnId on getReturnRecord
        val res5 = repo.getReturnRecord("")
        assertTrue(res5.isFailure)
        assertTrue(res5.exceptionOrNull() is IllegalArgumentException)
        assertEquals("returnId cannot be blank", res5.exceptionOrNull()?.message)

        // Blank returnId or callerUid on confirmReturn
        val res6 = repo.confirmReturn("", "uid-caller")
        assertTrue(res6.isFailure)
        assertTrue(res6.exceptionOrNull() is IllegalArgumentException)
        assertEquals("returnId cannot be blank", res6.exceptionOrNull()?.message)

        val res7 = repo.confirmReturn("ret-1", "")
        assertTrue(res7.isFailure)
        assertTrue(res7.exceptionOrNull() is IllegalArgumentException)
        assertEquals("callerUid cannot be blank", res7.exceptionOrNull()?.message)

        // Blank returnId or callerUid on cancelReturn
        val res8 = repo.cancelReturn("", "uid-caller")
        assertTrue(res8.isFailure)
        assertTrue(res8.exceptionOrNull() is IllegalArgumentException)
        assertEquals("returnId cannot be blank", res8.exceptionOrNull()?.message)

        val res9 = repo.cancelReturn("ret-1", "  ")
        assertTrue(res9.isFailure)
        assertTrue(res9.exceptionOrNull() is IllegalArgumentException)
        assertEquals("callerUid cannot be blank", res9.exceptionOrNull()?.message)
    }

    @Test
    fun testConversationRepositoryValidationFailures() = runBlocking {
        val repo = ConversationRepository(null)

        // Blank postId
        val res1 = repo.createConversation(
            Conversation(
                conversationId = "conv-val-1",
                postId = "   ",
                participantUids = listOf("uid-a", "uid-b"),
                participantPublicIds = listOf("EXT-A", "EXT-B")
            )
        )
        assertTrue(res1.isFailure)
        assertTrue(res1.exceptionOrNull() is IllegalArgumentException)
        assertEquals("postId cannot be blank", res1.exceptionOrNull()?.message)

        // Empty participantUids
        val res2 = repo.createConversation(
            Conversation(
                conversationId = "conv-val-2",
                postId = "post-1",
                participantUids = emptyList(),
                participantPublicIds = listOf("EXT-A")
            )
        )
        assertTrue(res2.isFailure)
        assertTrue(res2.exceptionOrNull() is IllegalArgumentException)
        assertEquals("participantUids cannot be empty", res2.exceptionOrNull()?.message)

        // Blank conversationId on getConversation
        val res3 = repo.getConversation("")
        assertTrue(res3.isFailure)
        assertTrue(res3.exceptionOrNull() is IllegalArgumentException)
        assertEquals("conversationId cannot be blank", res3.exceptionOrNull()?.message)
    }

    @Test
    fun testMessageRepositoryValidationFailures() = runBlocking {
        val repo = MessageRepository(null)

        val validMsg = Message(
            messageId = "msg-1",
            conversationId = "conv-1",
            senderUid = "uid-a",
            senderPublicId = "EXT-A",
            text = "Hello there"
        )

        // Blank conversationId
        val res1 = repo.sendMessage("", validMsg)
        assertTrue(res1.isFailure)
        assertTrue(res1.exceptionOrNull() is IllegalArgumentException)
        assertEquals("conversationId cannot be blank", res1.exceptionOrNull()?.message)

        // Blank senderUid
        val res2 = repo.sendMessage("conv-1", validMsg.copy(senderUid = "  "))
        assertTrue(res2.isFailure)
        assertTrue(res2.exceptionOrNull() is IllegalArgumentException)
        assertEquals("senderUid cannot be blank", res2.exceptionOrNull()?.message)

        // Blank text
        val res3 = repo.sendMessage("conv-1", validMsg.copy(text = "   "))
        assertTrue(res3.isFailure)
        assertTrue(res3.exceptionOrNull() is IllegalArgumentException)
        assertEquals("message text cannot be blank", res3.exceptionOrNull()?.message)
    }

    @Test
    fun testLostAndFoundRepositoryValidationFailures() = runBlocking {
        val repo = LostAndFoundRepository(null)

        // Blank title on createPost
        val res1 = repo.createPost(sampleLostPost.copy(title = "  "))
        assertTrue(res1.isFailure)
        assertTrue(res1.exceptionOrNull() is IllegalArgumentException)
        assertEquals("Post title cannot be blank", res1.exceptionOrNull()?.message)

        // Blank createdByUid on createPost
        val res2 = repo.createPost(sampleLostPost.copy(createdByUid = ""))
        assertTrue(res2.isFailure)
        assertTrue(res2.exceptionOrNull() is IllegalArgumentException)
        assertEquals("createdByUid (Firebase UID) cannot be blank", res2.exceptionOrNull()?.message)

        // Blank id on updatePost
        val res3 = repo.updatePost(sampleLostPost.copy(id = ""))
        assertTrue(res3.isFailure)
        assertTrue(res3.exceptionOrNull() is IllegalArgumentException)
        assertEquals("Cannot update post without an id", res3.exceptionOrNull()?.message)

        // Blank postId on updatePostStatus
        val res4 = repo.updatePostStatus("", PostStatus.CLOSED)
        assertTrue(res4.isFailure)
        assertTrue(res4.exceptionOrNull() is IllegalArgumentException)
        assertEquals("postId cannot be blank", res4.exceptionOrNull()?.message)

        // Blank postId on deletePost
        val res5 = repo.deletePost("")
        assertTrue(res5.isFailure)
        assertTrue(res5.exceptionOrNull() is IllegalArgumentException)
        assertEquals("postId cannot be blank", res5.exceptionOrNull()?.message)
    }

    // =========================================================================
    // 14. PHASE 3B FOUNDATION: LOCATION OBFUSCATION, DEDUP, IDENTITY & CLOCK SKEW
    // =========================================================================
    @Test
    fun testPostLocationApproximateRoundingAndFirestoreKeyCompliance() {
        val precise = PostLocation(
            latitude = 37.7749281,
            longitude = -122.4194155,
            displayName = "Union Square",
            placeTag = "Hotel Lobby"
        )
        val approx = precise.toApproximate()
        assertEquals(37.77, approx.latitude, 0.0001)
        assertEquals(-122.42, approx.longitude, 0.0001)
        assertEquals("Union Square • Hotel Lobby", approx.displayName)

        val firestoreMap = approx.toFirestoreMap()
        assertFalse(firestoreMap.containsKey("placeTag"))
        assertTrue(firestoreMap.keys.all { it in setOf("latitude", "longitude", "displayName", "accuracy", "geohash") })
        assertEquals(37.77, firestoreMap["latitude"])
        assertEquals(-122.42, firestoreMap["longitude"])
        assertEquals("Union Square • Hotel Lobby", firestoreMap["displayName"])
    }

    @Test
    fun testLostAndFoundEventTimeClockSkewClampingAndReturnGuard() = runBlocking {
        val now = 1790860000000L
        assertEquals(now - 5_000L, LostAndFoundRepository.clampEventTime(now + 120_000L, now))
        assertEquals(now - 60_000L, LostAndFoundRepository.clampEventTime(now - 60_000L, now))
        assertEquals(1L, LostAndFoundRepository.clampEventTime(0L, now))

        val repo = LostAndFoundRepository(null)
        val directReturnedUpdate = repo.updatePost(sampleLostPost.copy(status = PostStatus.RETURNED))
        assertTrue(directReturnedUpdate.isFailure)
        assertTrue(directReturnedUpdate.exceptionOrNull() is IllegalArgumentException)

        val directStatusReturn = repo.updatePostStatus("post-lost-101", PostStatus.RETURNED)
        assertTrue(directStatusReturn.isFailure)
        assertTrue(directStatusReturn.exceptionOrNull() is IllegalArgumentException)

        val blankCreatorPublicId = repo.createPost(sampleLostPost.copy(creatorPublicId = "EXT"))
        assertTrue(blankCreatorPublicId.isFailure)
        assertTrue(blankCreatorPublicId.exceptionOrNull() is IllegalArgumentException)
    }

    @Test
    fun testConversationDeduplicationGuardsAndSelfContactPrevention() = runBlocking {
        assertEquals(
            "post-1_uid-bob",
            ConversationRepository.deterministicConversationId(" post-1 ", " uid-bob ")
        )

        val repo = ConversationRepository(null)
        // Self-contact blocked
        val selfContact = repo.getOrCreateConversation(
            post = sampleLostPost,
            currentUid = sampleLostPost.createdByUid,
            currentPublicId = sampleLostPost.creatorPublicId
        )
        assertTrue(selfContact.isFailure)
        assertEquals("Cannot start a conversation on your own post", selfContact.exceptionOrNull()?.message)

        // Closed / returned post cannot open new conversation
        val closedPostAttempt = repo.getOrCreateConversation(
            post = sampleLostPost.copy(status = PostStatus.RETURNED),
            currentUid = "uid-bob",
            currentPublicId = "EXT-2026-BOB1"
        )
        assertTrue(closedPostAttempt.isFailure)
        assertTrue(closedPostAttempt.exceptionOrNull() is IllegalStateException)

        // findConversationForPost & closeConversation blank checks
        assertTrue(repo.findConversationForPost("", "uid-bob").isFailure)
        assertTrue(repo.findConversationForPost("post-1", "").isFailure)
        assertTrue(repo.closeConversation("").isFailure)
    }

    @Test
    fun testMessageMaxLengthGuard() = runBlocking {
        val repo = MessageRepository(null)
        val longText = "a".repeat(MessageRepository.MAX_MESSAGE_LENGTH + 1)
        val res = repo.sendMessage(
            "conv-1",
            Message(
                conversationId = "conv-1",
                senderUid = "uid-a",
                senderPublicId = "EXT-2026-ALICE",
                text = longText
            )
        )
        assertTrue(res.isFailure)
        assertTrue(res.exceptionOrNull() is IllegalArgumentException)
    }

    @Test
    fun testIdentityMaskingSanitizationAndReservationCollisionRetry() = runBlocking {
        assertEquals("EXT-••89K2", RecoveryIdentityRepository.maskPublicId("EXT-2026-X89K2"))
        assertEquals("EXT-••••", RecoveryIdentityRepository.maskPublicId("EXT"))

        assertEquals("ExitSense User", RecoveryIdentityRepository.sanitizeDisplayName("alice@example.com"))
        assertEquals("ExitSense User", RecoveryIdentityRepository.sanitizeDisplayName("   "))
        assertEquals("Alice Explorer", RecoveryIdentityRepository.sanitizeDisplayName("  Alice Explorer  "))

        // Preferred ID succeeds immediately
        val direct = RecoveryIdentityRepository.reserveWithRetry(
            preferredPublicId = "EXT-2026-PREF1",
            maxAttempts = 5,
            tryReserve = { it == "EXT-2026-PREF1" },
            generateCandidate = { "EXT-2026-RAND1" }
        )
        assertEquals("EXT-2026-PREF1", direct)

        // Collision on preferred ID and first generated ID triggers retry until unclaimed candidate
        val takenIds = setOf("EXT-2026-TAKEN", "EXT-2026-COLL1")
        val generatedQueue = ArrayDeque(listOf("EXT-2026-COLL1", "EXT-2026-FREE2"))
        val retried = RecoveryIdentityRepository.reserveWithRetry(
            preferredPublicId = "EXT-2026-TAKEN",
            maxAttempts = 5,
            tryReserve = { it !in takenIds },
            generateCandidate = { generatedQueue.removeFirst() }
        )
        assertEquals("EXT-2026-FREE2", retried)

        // Exhausting all attempts returns null
        val exhausted = RecoveryIdentityRepository.reserveWithRetry(
            preferredPublicId = "EXT-2026-TAKEN",
            maxAttempts = 3,
            tryReserve = { false },
            generateCandidate = { "EXT-2026-FAIL" }
        )
        assertNull(exhausted)
    }

    @Test
    fun testRecoveryIdentityViewModelGuestGate() = runBlocking {
        val repo = RecoveryIdentityRepository(firebaseAuthInstance = null, firestoreInstance = null)
        assertFalse(repo.isFirebaseSignedIn())

        val guestGateway = object : RecoveryIdentityGateway {
            override fun isFirebaseSignedIn() = false
            override suspend fun ensureProvisionedIdentity(context: android.content.Context?) =
                RecoveryIdentityResult.UnauthenticatedGuest
        }
        val guestVm = RecoveryIdentityViewModel(identityRepository = guestGateway, customScope = this)
        assertTrue(guestVm.uiState.value is RecoveryIdentityUiState.Idle)
        guestVm.checkAndProvisionIdentity(null)
        kotlinx.coroutines.yield()
        assertTrue(guestVm.uiState.value is RecoveryIdentityUiState.UnauthenticatedGuest)

        val readyIdentity = RecoveryIdentity(
            uid = "uid-1",
            publicId = "EXT-2026-X89K2",
            maskedPublicId = "EXT-••89K2",
            displayName = "Alice"
        )
        val readyGateway = object : RecoveryIdentityGateway {
            override fun isFirebaseSignedIn() = true
            override suspend fun ensureProvisionedIdentity(context: android.content.Context?) =
                RecoveryIdentityResult.Ready(readyIdentity)
        }
        val readyVm = RecoveryIdentityViewModel(identityRepository = readyGateway, customScope = this)
        readyVm.checkAndProvisionIdentity(null)
        kotlinx.coroutines.yield()
        val readyState = readyVm.uiState.value as? RecoveryIdentityUiState.Ready
        assertNotNull(readyState)
        assertEquals("EXT-••89K2", readyState?.identity?.maskedPublicId)

        val errorGateway = object : RecoveryIdentityGateway {
            override fun isFirebaseSignedIn() = true
            override suspend fun ensureProvisionedIdentity(context: android.content.Context?) =
                RecoveryIdentityResult.Error("Network unavailable")
        }
        val errorVm = RecoveryIdentityViewModel(identityRepository = errorGateway, customScope = this)
        errorVm.checkAndProvisionIdentity(null)
        kotlinx.coroutines.yield()
        val errorState = errorVm.uiState.value as? RecoveryIdentityUiState.Error
        assertEquals("Network unavailable", errorState?.message)
    }

    private class FakeIdentityBackend(
        var authSnapshot: AuthIdentitySnapshot? = AuthIdentitySnapshot(
            uid = "uid-real-user-1",
            isAnonymous = false,
            displayName = "Rajsv",
            providers = listOf("google.com")
        ),
        var userProfile: UserProfileSnapshot = UserProfileSnapshot(
            exists = false,
            publicId = null,
            displayName = null,
            hasCreatedAt = false
        ),
        var publicIdOwners: MutableMap<String, String> = mutableMapOf(),
        var profileGetException: Exception? = null,
        var reserveException: Exception? = null
    ) : IdentityProvisioningBackend {
        var reserveCalls = 0
        var createProfileCalls = 0
        var backfillProfileCalls = 0

        override suspend fun getAuthenticatedUserSnapshot(): AuthIdentitySnapshot? = authSnapshot

        override suspend fun getUserProfile(uid: String): UserProfileSnapshot {
            profileGetException?.let { throw it }
            return userProfile
        }

        override suspend fun lookupPublicIdReservation(uid: String, publicId: String): PublicIdReservationLookup {
            val owner = publicIdOwners[publicId] ?: return PublicIdReservationLookup.MissingOrUnreadable
            return if (owner == uid) PublicIdReservationLookup.OwnedByUser else PublicIdReservationLookup.OwnedByOther
        }

        override suspend fun tryReservePublicId(uid: String, candidate: String): PublicIdReserveOutcome {
            reserveCalls++
            reserveException?.let { return PublicIdReserveOutcome.Failed(it) }
            val existingOwner = publicIdOwners[candidate]
            return when {
                existingOwner == null -> {
                    publicIdOwners[candidate] = uid
                    PublicIdReserveOutcome.Reserved
                }
                existingOwner == uid -> PublicIdReserveOutcome.AlreadyOwnedByCaller
                else -> PublicIdReserveOutcome.TakenByOther
            }
        }

        override suspend fun createUserProfile(uid: String, publicId: String, displayName: String) {
            createProfileCalls++
            userProfile = UserProfileSnapshot(
                exists = true,
                publicId = publicId,
                displayName = displayName,
                hasCreatedAt = true
            )
        }

        override suspend fun backfillUserProfile(
            uid: String,
            publicId: String,
            displayName: String,
            hasCreatedAt: Boolean
        ) {
            backfillProfileCalls++
            userProfile = UserProfileSnapshot(
                exists = true,
                publicId = publicId,
                displayName = displayName,
                hasCreatedAt = hasCreatedAt
            )
        }
    }

    @Test
    fun testRecoveryIdentityProvisioningAndIdempotency() = runBlocking {
        // 1. Anonymous session is treated as guest requiring permanent Google account
        val anonBackend = FakeIdentityBackend(
            authSnapshot = AuthIdentitySnapshot("anon-1", isAnonymous = true, displayName = null, providers = emptyList())
        )
        val anonRepo = RecoveryIdentityRepository(customBackend = anonBackend)
        assertTrue(anonRepo.ensureProvisionedIdentity(null) is RecoveryIdentityResult.UnauthenticatedGuest)

        // 2. New signed-in user gets one public ID & profile, and repeated launches are idempotent
        val freshBackend = FakeIdentityBackend()
        val freshRepo = RecoveryIdentityRepository(customBackend = freshBackend)
        val firstRes = freshRepo.ensureProvisionedIdentity(null) as RecoveryIdentityResult.Ready
        assertTrue(RecoveryIdentityRepository.isValidPublicId(firstRes.identity.publicId))
        assertEquals(1, freshBackend.reserveCalls)
        assertEquals(1, freshBackend.createProfileCalls)

        val secondRes = freshRepo.ensureProvisionedIdentity(null) as RecoveryIdentityResult.Ready
        assertEquals(firstRes.identity.publicId, secondRes.identity.publicId)
        assertEquals(1, freshBackend.reserveCalls) // Zero redundant reservations
        assertEquals(1, freshBackend.createProfileCalls)

        // 3. Existing user with valid /users/{uid} missing /public_ids/{id} repairs reservation without ID churn
        val repairBackend = FakeIdentityBackend(
            userProfile = UserProfileSnapshot(
                exists = true,
                publicId = "EXT-2026-KEEP1",
                displayName = "Rajsv",
                hasCreatedAt = true
            )
        )
        val repairRepo = RecoveryIdentityRepository(customBackend = repairBackend)
        val repairRes = repairRepo.ensureProvisionedIdentity(null) as RecoveryIdentityResult.Ready
        assertEquals("EXT-2026-KEEP1", repairRes.identity.publicId)
        assertEquals(1, repairBackend.reserveCalls)
        assertEquals(0, repairBackend.createProfileCalls)
        assertEquals("uid-real-user-1", repairBackend.publicIdOwners["EXT-2026-KEEP1"])

        // 4. Existing legacy /users/{uid} missing publicId backfills via update without overwriting createdAt
        val legacyBackend = FakeIdentityBackend(
            userProfile = UserProfileSnapshot(
                exists = true,
                publicId = null,
                displayName = "Rajsv",
                hasCreatedAt = true
            )
        )
        val legacyRepo = RecoveryIdentityRepository(customBackend = legacyBackend)
        val legacyRes = legacyRepo.ensureProvisionedIdentity(null) as RecoveryIdentityResult.Ready
        assertTrue(RecoveryIdentityRepository.isValidPublicId(legacyRes.identity.publicId))
        assertEquals(0, legacyBackend.createProfileCalls)
        assertEquals(1, legacyBackend.backfillProfileCalls)
    }

    @Test
    fun testRecoveryIdentityErrorMappingAndConflictSafety() = runBlocking {
        // 1. Owned-by-other public_ids reservation reports clear conflict instead of creating duplicate ID
        val conflictBackend = FakeIdentityBackend(
            userProfile = UserProfileSnapshot(
                exists = true,
                publicId = "EXT-2026-TAKEN",
                displayName = "Rajsv",
                hasCreatedAt = true
            ),
            publicIdOwners = mutableMapOf("EXT-2026-TAKEN" to "uid-someone-else")
        )
        val conflictRepo = RecoveryIdentityRepository(customBackend = conflictBackend)
        val conflictRes = conflictRepo.ensureProvisionedIdentity(null)
        assertTrue(conflictRes is RecoveryIdentityResult.Error)
        assertEquals("EXT-2026-TAKEN", conflictBackend.userProfile.publicId)

        // 2. PERMISSION_DENIED yields clear actionable error referencing project & step
        val permDenied = FirebaseFirestoreException(
            "Missing or insufficient permissions.",
            FirebaseFirestoreException.Code.PERMISSION_DENIED
        )
        val permBackend = FakeIdentityBackend(profileGetException = permDenied)
        val permRepo = RecoveryIdentityRepository(customBackend = permBackend)
        val permRes = permRepo.ensureProvisionedIdentity(null) as RecoveryIdentityResult.Error
        assertTrue(permRes.message.contains("reading your Recovery profile (/users)"))
        assertTrue(permRes.message.contains("exitsense-545c8a7d"))
        assertFalse(permRes.message.startsWith("PERMISSION_DENIED:"))

        // 3. UNAUTHENTICATED cleanly degrades to Guest re-auth prompt
        val unauthEx = FirebaseFirestoreException(
            "Auth missing",
            FirebaseFirestoreException.Code.UNAUTHENTICATED
        )
        val unauthBackend = FakeIdentityBackend(profileGetException = unauthEx)
        val unauthRepo = RecoveryIdentityRepository(customBackend = unauthBackend)
        assertTrue(unauthRepo.ensureProvisionedIdentity(null) is RecoveryIdentityResult.UnauthenticatedGuest)
    }
}

