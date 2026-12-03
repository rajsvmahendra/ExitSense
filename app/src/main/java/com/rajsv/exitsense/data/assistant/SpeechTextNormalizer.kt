package com.rajsv.exitsense.data.assistant

import com.rajsv.exitsense.data.model.Location
import com.rajsv.exitsense.data.model.ReminderItem
import java.util.Locale

/**
 * Speech normalization and contextual candidate resolution layer for ExitSense Voice Assistant.
 * Bridges real-world acoustic speech recognition (including Indian English speech patterns,
 * number words, phonetic prefix artifacts, and conversational affirmations) with structured intent parsing.
 */
object SpeechTextNormalizer {

    private val numberWordsMap = mapOf(
        "zero" to "0", "one" to "1", "two" to "2", "three" to "3", "four" to "4",
        "five" to "5", "six" to "6", "seven" to "7", "eight" to "8", "nine" to "9",
        "ten" to "10", "eleven" to "11", "twelve" to "12", "thirteen" to "13", "fourteen" to "14",
        "fifteen" to "15", "sixteen" to "16", "seventeen" to "17", "eighteen" to "18", "nineteen" to "19",
        "twenty" to "20", "thirty" to "30", "forty" to "40", "fifty" to "50",
        "sixty" to "60", "seventy" to "70", "eighty" to "80", "ninety" to "90"
    )

    /**
     * Converts compound spoken numbers into digits.
     * Examples:
     *  "block thirty four" -> "block 34"
     *  "block twenty-nine" -> "block 29"
     *  "hundred meters" -> "100 meters"
     */
    fun convertSpokenNumbers(text: String): String {
        var result = text.trim()
        val lower = result.lowercase(Locale.getDefault())

        // Handle compound numbers: "thirty four", "twenty nine", etc.
        val tens = listOf("twenty", "thirty", "forty", "fifty", "sixty", "seventy", "eighty", "ninety")
        val units = mapOf(
            "one" to 1, "two" to 2, "three" to 3, "four" to 4, "five" to 5,
            "six" to 6, "seven" to 7, "eight" to 8, "nine" to 9
        )

        for (ten in tens) {
            val baseVal = when (ten) {
                "twenty" -> 20; "thirty" -> 30; "forty" -> 40; "fifty" -> 50
                "sixty" -> 60; "seventy" -> 70; "eighty" -> 80; "ninety" -> 90
                else -> 0
            }
            for ((unitStr, unitVal) in units) {
                val patterns = listOf("$ten $unitStr", "$ten-$unitStr")
                val total = (baseVal + unitVal).toString()
                for (pat in patterns) {
                    if (lower.contains(pat)) {
                        result = result.replace(Regex("(?i)\\b$pat\\b"), total)
                    }
                }
            }
        }

        // Handle single number words: "one", "two", "ten", etc.
        for ((word, digit) in numberWordsMap) {
            result = result.replace(Regex("(?i)\\b$word\\b"), digit)
        }

        return result
    }

    /**
     * Context-aware candidate selection across multiple speech recognition results.
     * Evaluates candidates against active conversation state, slot targets, and known entities.
     */
    fun selectBestCandidate(
        candidates: List<String>,
        sessionState: SessionState,
        knownLocations: List<Location>,
        knownItems: List<ReminderItem>
    ): String {
        val nonBlank = candidates.map { it.trim() }.filter { it.isNotBlank() }
        if (nonBlank.isEmpty()) return ""
        if (nonBlank.size == 1) return nonBlank.first()

        var bestCandidate = nonBlank.first()
        var highestScore = -100

        for (candidate in nonBlank) {
            val score = scoreCandidate(candidate, sessionState, knownLocations, knownItems)
            if (score > highestScore) {
                highestScore = score
                bestCandidate = candidate
            }
        }

        return bestCandidate
    }

    private fun scoreCandidate(
        candidate: String,
        sessionState: SessionState,
        knownLocations: List<Location>,
        knownItems: List<ReminderItem>
    ): Int {
        val lower = convertSpokenNumbers(candidate).lowercase(Locale.getDefault())
        var score = 0

        when (sessionState) {
            is SessionState.CollectingItem -> {
                when (sessionState.draft.targetSlot) {
                    SlotToCollect.ITEM_LOCATION -> {
                        // High score for matching known location
                        for (loc in knownLocations) {
                            val locLower = loc.name.lowercase(Locale.getDefault())
                            if (lower.contains(locLower) || locLower.contains(lower)) {
                                score += 50
                            }
                        }
                        if (lower.contains("block") || lower.contains("home") || lower.contains("college") || lower.contains("hostel") || lower.contains("office")) {
                            score += 20
                        }
                        if (lower.contains("anywhere") || lower.contains("none")) {
                            score += 30
                        }
                    }

                    SlotToCollect.ITEM_CONDITION -> {
                        if (lower.contains("leave") || lower.contains("leaving") || lower.contains("exit")) score += 40
                        if (lower.contains("arrive") || lower.contains("arriving")) score += 40
                        if (lower.contains("always") || lower.contains("every time")) score += 30
                        if (lower.contains("time") || lower.contains("am") || lower.contains("pm") || lower.contains("clock")) score += 30
                    }

                    SlotToCollect.ITEM_IMPORTANCE -> {
                        if (lower.contains("critical") || lower.contains("urgent") || lower.contains("highest")) score += 50
                        if (lower.contains("high") || lower.contains("important")) score += 40
                        if (lower.contains("medium") || lower.contains("normal") || lower.contains("regular")) score += 40
                        if (lower.contains("low")) score += 40
                    }

                    SlotToCollect.ITEM_NAME -> {
                        if (containsKnownCanonicalItem(lower)) score += 40
                        if (lower.startsWith("add") || lower.startsWith("need") || lower.startsWith("remind")) score += 20
                    }

                    SlotToCollect.CONFIRM_ACTION -> {
                        if (isAffirmative(lower)) score += 50
                        if (isNegative(lower)) score += 50
                    }

                    else -> {}
                }
            }

            is SessionState.CollectingLocation -> {
                when (sessionState.draft.targetSlot) {
                    SlotToCollect.LOCATION_NAME -> {
                        if (lower.isNotBlank()) score += 20
                    }
                    SlotToCollect.LOCATION_RADIUS -> {
                        if (Regex("\\d+").containsMatchIn(lower)) score += 50
                    }
                    else -> {}
                }
            }

            is SessionState.ConfirmingPendingAction -> {
                if (isAffirmative(lower)) score += 60
                if (isNegative(lower)) score += 60
            }

            is SessionState.Idle -> {
                if (lower.startsWith("add") || lower.startsWith("create") || lower.startsWith("remind") || lower.startsWith("i need")) score += 30
                if (containsKnownCanonicalItem(lower)) score += 40
                for (loc in knownLocations) {
                    if (lower.contains(loc.name.lowercase(Locale.getDefault()))) score += 20
                }
            }
        }

        // Slight preference for multi-word phrases over single ambiguous syllables
        val wordCount = candidate.split("\\s+".toRegex()).size
        if (wordCount > 1) score += 2

        return score
    }

    private fun containsKnownCanonicalItem(text: String): Boolean {
        val keywords = listOf(
            "laptop", "phone", "mobile", "id", "card", "charger", "keys", "wallet",
            "bag", "backpack", "bottle", "water", "headphone", "earbud", "glasses",
            "umbrella", "watch", "medicine", "document", "file", "book", "notebook", "lunch"
        )
        return keywords.any { text.contains(it) }
    }

    private fun isAffirmative(text: String): Boolean {
        val yesWords = listOf("yes", "yeah", "yep", "sure", "ok", "okay", "save", "confirm", "proceed", "do it", "add it")
        return yesWords.any { text == it || text.startsWith("$it ") }
    }

    private fun isNegative(text: String): Boolean {
        val noWords = listOf("no", "nope", "nah", "cancel", "stop", "never mind", "nevermind", "don't save", "abort")
        return noWords.any { text == it || text.startsWith("$it ") }
    }

    /**
     * Cleans and normalizes spoken input by resolving number words, stripping garbled acoustic prefixes,
     * and ensuring canonical item alignment without altering original intent.
     */
    fun normalizeUtterance(
        rawText: String,
        sessionState: SessionState,
        knownLocations: List<Location>,
        knownItems: List<ReminderItem>
    ): String {
        var clean = convertSpokenNumbers(rawText.trim())
        val lower = clean.lowercase(Locale.getDefault())

        // 1. Check if user is answering a location slot: "block 34", "block thirty four", etc.
        if (sessionState is SessionState.CollectingItem && sessionState.draft.targetSlot == SlotToCollect.ITEM_LOCATION) {
            val matched = knownLocations.firstOrNull { loc ->
                val locLower = loc.name.lowercase(Locale.getDefault())
                locLower == lower || lower.contains(locLower) || locLower.contains(lower)
            }
            if (matched != null) {
                return matched.name
            }
        }

        // 2. Check if user is answering importance: "high", "hi", "critical", "critically"
        if (sessionState is SessionState.CollectingItem && sessionState.draft.targetSlot == SlotToCollect.ITEM_IMPORTANCE) {
            when {
                lower == "hi" || lower == "high" || lower.contains("high") || lower.contains("important") -> return "High"
                lower == "critical" || lower.contains("critical") || lower.contains("urgent") -> return "Critical"
                lower == "medium" || lower.contains("medium") || lower == "normal" || lower == "regular" -> return "Medium"
                lower == "low" || lower.contains("low") -> return "Low"
            }
        }

        // 3. Check for acoustic garbled prefixes before an item add intent:
        // Examples: "AJ laptop", "a j laptop", "at laptop", "ad laptop", "ah laptop", "uh laptop", "and laptop" -> "add laptop" or "laptop"
        val garbledPrefixes = listOf(
            "aj ", "a j ", "at ", "ad ", "ah ", "uh ", "um ", "er ", "egg ", "apt ", "app ", "and "
        )
        for (gp in garbledPrefixes) {
            if (lower.startsWith(gp)) {
                val remainder = lower.removePrefix(gp).trim()
                if (containsKnownCanonicalItem(remainder)) {
                    // Turn "aj laptop" -> "add laptop"
                    clean = "add $remainder"
                    break
                }
            }
        }

        return clean
    }
}
