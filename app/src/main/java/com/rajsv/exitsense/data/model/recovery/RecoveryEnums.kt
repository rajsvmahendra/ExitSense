package com.rajsv.exitsense.data.model.recovery

/**
 * Type of post in the ExitSense Recovery Network.
 * LOST and FOUND are strictly distinct domain types.
 */
enum class PostType {
    LOST,
    FOUND
}

/**
 * Lifecycle status of a Lost & Found post.
 */
enum class PostStatus {
    ACTIVE,
    IN_CONTACT,
    RETURNED,
    CLOSED
}

/**
 * Match state between posts or items.
 * AI matching is not performed in Phase 2; defaults to NONE.
 */
enum class MatchStatus {
    NONE,
    POSSIBLE_MATCH,
    CONFIRMED_LINK
}

/**
 * Status of an in-app conversation between participants.
 */
enum class ConversationStatus {
    ACTIVE,
    ARCHIVED,
    CLOSED
}

/**
 * Status of a return verification workflow.
 */
enum class ReturnStatus {
    PENDING,
    CONFIRMED,
    CANCELLED
}
