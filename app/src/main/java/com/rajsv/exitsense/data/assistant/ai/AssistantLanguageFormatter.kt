package com.rajsv.exitsense.data.assistant.ai

import com.rajsv.exitsense.data.model.HistoryEntry
import com.rajsv.exitsense.data.model.Location
import com.rajsv.exitsense.data.model.ReminderItem

/**
 * Formats verified ExitSense local application data into natural, fluent multilingual responses
 * in English, Hindi, Punjabi, and Hinglish.
 *
 * Adheres strictly to the architectural rule:
 * - The local application database is the sole source of truth for facts.
 * - Responses are formulated using verified local entity states.
 */
object AssistantLanguageFormatter {

    fun formatPlaceItems(
        placeName: String,
        items: List<ReminderItem>,
        language: AssistantLanguage
    ): String {
        if (items.isEmpty()) {
            return when (language) {
                AssistantLanguage.HINDI -> "$placeName के लिए आपकी चेकलिस्ट में कोई वस्तुएं नहीं हैं।"
                AssistantLanguage.PUNJABI -> "$placeName ਲਈ ਤੁਹਾਡੀ ਚੈਕਲਿਸਟ ਵਿੱਚ ਕੋਈ ਚੀਜ਼ਾਂ ਨਹੀਂ ਹਨ।"
                AssistantLanguage.HINGLISH -> "$placeName ke liye aapki checklist me koi items added nahi hain."
                AssistantLanguage.ENGLISH, AssistantLanguage.AUTO -> "You have no items configured for $placeName."
            }
        }

        val itemNames = items.map { it.name }
        val itemsListFormatted = formatItemList(itemNames, language)

        return when (language) {
            AssistantLanguage.HINDI -> "$placeName से निकलते समय आपको $itemsListFormatted लेकर जाना है।"
            AssistantLanguage.PUNJABI -> "$placeName ਤੋਂ ਨਿਕਲਦੇ ਸਮੇਂ ਤੁਹਾਨੂੰ $itemsListFormatted ਲੈ ਕੇ ਜਾਣਾ ਹੈ।"
            AssistantLanguage.HINGLISH -> "$placeName ke liye aapko $itemsListFormatted le jaana hai."
            AssistantLanguage.ENGLISH, AssistantLanguage.AUTO -> "For $placeName, you should take: $itemsListFormatted."
        }
    }

    fun formatAllItems(
        items: List<ReminderItem>,
        language: AssistantLanguage
    ): String {
        if (items.isEmpty()) {
            return when (language) {
                AssistantLanguage.HINDI -> "आपकी चेकलिस्ट अभी खाली है। नई वस्तुएं जोड़ने के लिए मुझे बताएं।"
                AssistantLanguage.PUNJABI -> "ਤੁਹਾਡੀ ਚੈਕਲਿਸਟ ਅਜੇ ਖਾਲੀ ਹੈ। ਨਵੀਆਂ ਚੀਜ਼ਾਂ ਜੋੜਨ ਲਈ ਮੈਨੂੰ ਦੱਸੋ।"
                AssistantLanguage.HINGLISH -> "Aapki checklist abhi empty hai. New items add karne ke liye mujhe batayein."
                AssistantLanguage.ENGLISH, AssistantLanguage.AUTO -> "Your checklist is currently empty. Tell me what items you'd like to add."
            }
        }

        val itemNames = items.map { it.name }
        val itemsListFormatted = formatItemList(itemNames, language)

        return when (language) {
            AssistantLanguage.HINDI -> "आपकी चेकलिस्ट में ये वस्तुएं हैं: $itemsListFormatted।"
            AssistantLanguage.PUNJABI -> "ਤੁਹਾਡੀ ਚੈਕਲਿਸਟ ਵਿੱਚ ਇਹ ਚੀਜ਼ਾਂ ਹਨ: $itemsListFormatted।"
            AssistantLanguage.HINGLISH -> "Aapki checklist me ye items hain: $itemsListFormatted."
            AssistantLanguage.ENGLISH, AssistantLanguage.AUTO -> "Here are the items in your checklist: $itemsListFormatted."
        }
    }

    fun formatReminderHistory(
        total: Int,
        acknowledged: Int,
        forgotten: Int,
        streak: Int,
        recentEntries: List<HistoryEntry>,
        language: AssistantLanguage
    ): String {
        if (total == 0) {
            return when (language) {
                AssistantLanguage.HINDI -> "अभी तक कोई रिमाइंडर इतिहास दर्ज नहीं हुआ है।"
                AssistantLanguage.PUNJABI -> "ਅਜੇ ਤੱਕ ਕੋਈ ਰੀਮਾਈਂਡਰ ਇਤਿਹਾਸ ਦਰਜ ਨਹੀਂ ਹੋਇਆ ਹੈ।"
                AssistantLanguage.HINGLISH -> "Abhi tak koi reminder history recorded nahi hai."
                AssistantLanguage.ENGLISH, AssistantLanguage.AUTO -> "No reminder history has been recorded yet."
            }
        }

        val recentSummary = if (recentEntries.isNotEmpty()) {
            val lastEntry = recentEntries.first()
            val statusStr = when (lastEntry.status.name) {
                "ACKNOWLEDGED" -> when (language) {
                    AssistantLanguage.HINDI -> "याद रखा"
                    AssistantLanguage.PUNJABI -> "ਯਾਦ ਰੱਖਿਆ"
                    AssistantLanguage.HINGLISH -> "pack kar liya tha"
                    else -> "acknowledged"
                }
                "FORGOT" -> when (language) {
                    AssistantLanguage.HINDI -> "भूल गए थे"
                    AssistantLanguage.PUNJABI -> "ਭੁੱਲ ਗਏ ਸੀ"
                    AssistantLanguage.HINGLISH -> "bhool gaye the"
                    else -> "forgotten"
                }
                else -> when (language) {
                    AssistantLanguage.HINDI -> "रिमाइंडर दिया गया"
                    AssistantLanguage.PUNJABI -> "ਰੀਮਾਈਂਡਰ ਦਿੱਤਾ ਗਿਆ"
                    AssistantLanguage.HINGLISH -> "remind kiya gaya"
                    else -> "reminded"
                }
            }
            when (language) {
                AssistantLanguage.HINDI -> "हाल ही में '${lastEntry.itemName}' $statusStr।"
                AssistantLanguage.PUNJABI -> "ਹਾਲ ਹੀ ਵਿੱਚ '${lastEntry.itemName}' $statusStr।"
                AssistantLanguage.HINGLISH -> "Recently '${lastEntry.itemName}' $statusStr."
                AssistantLanguage.ENGLISH, AssistantLanguage.AUTO -> "Recently '${lastEntry.itemName}' was $statusStr."
            }
        } else ""

        return when (language) {
            AssistantLanguage.HINDI -> "आपके कुल $total रिमाइंडर्स हैं, $streak दिनों की स्ट्रीक है। $recentSummary".trim()
            AssistantLanguage.PUNJABI -> "ਤੁਹਾਡੇ ਕੁੱਲ $total ਰੀਮਾਈਂਡਰ ਹਨ, $streak ਦਿਨਾਂ ਦੀ ਸਟ੍ਰੀਕ ਹੈ। $recentSummary".trim()
            AssistantLanguage.HINGLISH -> "Aapke total $total reminders hain aur $streak days ki streak hai. $recentSummary".trim()
            AssistantLanguage.ENGLISH, AssistantLanguage.AUTO -> "You have $total total reminders with a $streak-day streak. $recentSummary".trim()
        }
    }

    fun formatPlacesList(
        locations: List<Location>,
        language: AssistantLanguage
    ): String {
        if (locations.isEmpty()) {
            return when (language) {
                AssistantLanguage.HINDI -> "आपके पास कोई सहेजे गए स्थान नहीं हैं।"
                AssistantLanguage.PUNJABI -> "ਤੁਹਾਡੇ ਕੋਲ ਕੋਈ ਸੁਰੱਖਿਅਤ ਸਥਾਨ ਨਹੀਂ ਹਨ।"
                AssistantLanguage.HINGLISH -> "Aapke paas koi saved places nahi hain."
                AssistantLanguage.ENGLISH, AssistantLanguage.AUTO -> "You don't have any saved places configured."
            }
        }

        val names = locations.map { it.name }
        val formatted = formatItemList(names, language)

        return when (language) {
            AssistantLanguage.HINDI -> "आपके सहेजे गए स्थान हैं: $formatted।"
            AssistantLanguage.PUNJABI -> "ਤੁਹਾਡੇ ਸੁਰੱਖਿਅਤ ਸਥਾਨ ਹਨ: $formatted।"
            AssistantLanguage.HINGLISH -> "Aapke saved places hain: $formatted."
            AssistantLanguage.ENGLISH, AssistantLanguage.AUTO -> "Here are your saved places: $formatted."
        }
    }

    fun formatAddItemConfirmation(
        itemName: String,
        placeName: String?,
        language: AssistantLanguage
    ): String {
        val placeSuffix = if (!placeName.isNullOrBlank()) {
            when (language) {
                AssistantLanguage.HINDI -> " ($placeName के लिए)"
                AssistantLanguage.PUNJABI -> " ($placeName ਲਈ)"
                AssistantLanguage.HINGLISH -> " ($placeName ke liye)"
                AssistantLanguage.ENGLISH, AssistantLanguage.AUTO -> " for $placeName"
            }
        } else ""

        return when (language) {
            AssistantLanguage.HINDI -> "'$itemName'$placeSuffix आपकी चेकलिस्ट में जोड़ दिया गया है।"
            AssistantLanguage.PUNJABI -> "'$itemName'$placeSuffix ਤੁਹਾਡੀ ਚੈਕਲਿਸਟ ਵਿੱਚ ਜੋੜ ਦਿੱਤਾ ਗਿਆ ਹੈ।"
            AssistantLanguage.HINGLISH -> "'$itemName'$placeSuffix aapki checklist me add kar diya gaya hai."
            AssistantLanguage.ENGLISH, AssistantLanguage.AUTO -> "Added '$itemName'$placeSuffix to your checklist."
        }
    }

    fun formatAddMultipleItemsConfirmation(
        itemNames: List<String>,
        placeName: String?,
        language: AssistantLanguage
    ): String {
        val placeSuffix = if (!placeName.isNullOrBlank()) {
            when (language) {
                AssistantLanguage.HINDI -> " ($placeName के लिए)"
                AssistantLanguage.PUNJABI -> " ($placeName ਲਈ)"
                AssistantLanguage.HINGLISH -> " ($placeName ke liye)"
                AssistantLanguage.ENGLISH, AssistantLanguage.AUTO -> " for $placeName"
            }
        } else ""

        val formattedItems = formatItemList(itemNames, language)
        return when (language) {
            AssistantLanguage.HINDI -> "$formattedItems$placeSuffix आपकी चेकलिस्ट में जोड़ दिए गए हैं।"
            AssistantLanguage.PUNJABI -> "$formattedItems$placeSuffix ਤੁਹਾਡੀ ਚੈਕਲਿਸਟ ਵਿੱਚ ਜੋੜ ਦਿੱਤੇ ਗਏ ਹਨ।"
            AssistantLanguage.HINGLISH -> "$formattedItems$placeSuffix aapki checklist me add kar diye gaye hain."
            AssistantLanguage.ENGLISH, AssistantLanguage.AUTO -> "Added $formattedItems$placeSuffix to your checklist."
        }
    }

    fun formatCreateReminderConfirmation(
        itemName: String,
        placeName: String?,
        language: AssistantLanguage
    ): String {
        val place = placeName ?: "departure"
        return when (language) {
            AssistantLanguage.HINDI -> "$place से निकलते समय '$itemName' का रिमाइंडर सेट कर दिया गया है।"
            AssistantLanguage.PUNJABI -> "$place ਤੋਂ ਨਿਕਲਦੇ ਸਮੇਂ '$itemName' ਦਾ ਰੀਮਾਈਂਡਰ ਸੈੱਟ ਕੀਤਾ ਗਿਆ ਹੈ।"
            AssistantLanguage.HINGLISH -> "$place se nikalte waqt '$itemName' ka reminder set kar diya gaya hai."
            AssistantLanguage.ENGLISH, AssistantLanguage.AUTO -> "Reminder set for '$itemName' when leaving $place."
        }
    }

    fun formatSafetyStatus(
        result: com.rajsv.exitsense.data.model.safety.SafetyScoreResult?,
        language: AssistantLanguage
    ): String {
        if (result == null || !result.isBasedOnSafetyZone) {
            return when (language) {
                AssistantLanguage.HINDI -> "वर्तमान में आपके स्थान के लिए पर्याप्त सुरक्षा-ज़ोन जानकारी उपलब्ध नहीं है।"
                AssistantLanguage.PUNJABI -> "ਇਸ ਸਮੇਂ ਤੁਹਾਡੇ ਸਥਾਨ ਲਈ ਲੋੜੀਂਦੀ ਸੁਰੱਖਿਆ-ਜ਼ੋਨ ਜਾਣਕਾਰੀ ਉਪਲਬਧ ਨਹੀਂ ਹੈ।"
                AssistantLanguage.HINGLISH -> "Filhaal aapki location ke liye sufficient configured safety-zone information available nahi hai."
                AssistantLanguage.ENGLISH, AssistantLanguage.AUTO -> "I don't have sufficient configured safety-zone information for your location right now."
            }
        }

        val score = result.score
        val riskName = result.riskLevel?.displayName ?: "Unknown"
        val zoneName = result.zoneName ?: "Configured Zone"
        val advisory = result.advisory

        return when (language) {
            AssistantLanguage.HINDI -> "वर्तमान ExitSense सुरक्षा सूचक $score/100 है ($riskName, $zoneName)। सलाह: $advisory"
            AssistantLanguage.PUNJABI -> "ਮੌਜੂਦਾ ExitSense ਸੁਰੱਖਿਆ ਸੂਚਕ $score/100 ਹੈ ($riskName, $zoneName)। ਸਲਾਹ: $advisory"
            AssistantLanguage.HINGLISH -> "Aapka current ExitSense safety indicator $score/100 hai ($riskName, $zoneName). Advisory: $advisory"
            AssistantLanguage.ENGLISH, AssistantLanguage.AUTO -> "Your current ExitSense safety indicator is $score/100 ($riskName in $zoneName). Advisory: $advisory"
        }
    }

    fun formatSafetyZonesList(
        zones: List<com.rajsv.exitsense.data.model.safety.SafetyZone>,
        language: AssistantLanguage
    ): String {
        if (zones.isEmpty()) {
            return when (language) {
                AssistantLanguage.HINDI -> "कोई सुरक्षा ज़ोन कॉन्फ़िगर नहीं किया गया है।"
                AssistantLanguage.PUNJABI -> "ਕੋਈ ਸੁਰੱਖਿਆ ਜ਼ੋਨ ਕੌਂਫਿਗਰ ਨਹੀਂ ਕੀਤਾ ਗਿਆ ਹੈ।"
                AssistantLanguage.HINGLISH -> "Koi safety zones configured nahi hain."
                AssistantLanguage.ENGLISH, AssistantLanguage.AUTO -> "You don't have any configured safety zones."
            }
        }

        val formattedList = zones.joinToString("\n") { "• ${it.name} (${it.zoneType.displayName})" }
        val count = zones.size

        return when (language) {
            AssistantLanguage.HINDI -> "आपके $count कॉन्फ़िगर किए गए सुरक्षा ज़ोन हैं:\n$formattedList"
            AssistantLanguage.PUNJABI -> "ਤੁਹਾਡੇ $count ਕੌਂਫਿਗਰ ਕੀਤੇ ਸੁਰੱਖਿਆ ਜ਼ੋਨ ਹਨ:\n$formattedList"
            AssistantLanguage.HINGLISH -> "Aapke $count configured safety zones hain:\n$formattedList"
            AssistantLanguage.ENGLISH, AssistantLanguage.AUTO -> "You have $count configured safety zone${if (count > 1) "s" else ""}:\n$formattedList"
        }
    }

    fun formatSafetyScoreExplanation(language: AssistantLanguage): String {
        return when (language) {
            AssistantLanguage.HINDI -> "ExitSense सुरक्षा स्कोर एक स्थानीय संकेतक है जो कॉन्फ़िगर किए गए सुरक्षा ज़ोन पर आधारित है। यह कोई आधिकारिक सरकारी रेटिंग, अपराध आंकड़े या व्यक्तिगत हानि का पूर्वानुमान नहीं है।"
            AssistantLanguage.PUNJABI -> "ExitSense ਸੁਰੱਖਿਆ ਸਕੋਰ ਇੱਕ ਸਥਾਨਕ ਸੂਚਕ ਹੈ ਜੋ ਕੌਂਫਿਗਰ ਕੀਤੇ ਸੁਰੱਖਿਆ ਜ਼ੋਨਾਂ 'ਤੇ ਅਧਾਰਤ ਹੈ। ਇਹ ਕੋਈ ਅਧਿਕਾਰਤ ਸਰਕਾਰੀ ਰੇਟਿੰਗ, ਅਪਰਾਧ ਅੰਕੜੇ ਜਾਂ ਨਿੱਜੀ ਨੁਕਸਾਨ ਦੀ ਭਵਿੱਖਬਾਣੀ ਨਹੀਂ ਹੈ।"
            AssistantLanguage.HINGLISH -> "ExitSense safety score ek local indicator hai jo configured SafetyZone information par based hai. Ye koi official government rating, crime statistic, ya personal harm ka prediction nahi hai."
            AssistantLanguage.ENGLISH, AssistantLanguage.AUTO -> "Your ExitSense safety indicator is derived from locally configured SafetyZone information. It is not an official government safety rating, verified crime statistic, or prediction of personal harm."
        }
    }

    private fun formatItemList(items: List<String>, language: AssistantLanguage): String {
        if (items.isEmpty()) return ""
        if (items.size == 1) return items[0]

        val conjunction = when (language) {
            AssistantLanguage.HINDI -> "और"
            AssistantLanguage.PUNJABI -> "ਅਤੇ"
            AssistantLanguage.HINGLISH -> "aur"
            AssistantLanguage.ENGLISH, AssistantLanguage.AUTO -> "and"
        }

        if (items.size == 2) {
            return "${items[0]} $conjunction ${items[1]}"
        }

        val allButLast = items.dropLast(1).joinToString(", ")
        return "$allButLast, $conjunction ${items.last()}"
    }
}

