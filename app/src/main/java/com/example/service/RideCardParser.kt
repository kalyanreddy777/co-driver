package com.example.service

import com.example.data.GigPlatform

enum class ReadConfidence { FULL, GUESSED, FARE_ONLY, UNREADABLE }

data class ParsedRideCard(
    val packageName: String,
    val platform: GigPlatform,
    val fareRupees: Int,
    val pickupKm: Float?,
    val dropKm: Float?,
    val dropLocationText: String,
    val isSwipeToAccept: Boolean,
    val confidence: ReadConfidence
) {
    val totalDistanceKm: Float get() = (pickupKm ?: 0f) + (dropKm ?: 0f)
    val trueRatePerKm: Float get() = if (totalDistanceKm > 0f) fareRupees.toFloat() / totalDistanceKm else 0f
}

object RideCardParser {

    val ACCEPT_WORDS = listOf("accept", "confirm", "అంగీకరించండి")
    private val WHITESPACE_REGEX = Regex("""\s+""")
    private val TRAILING_PAREN_OR_SEPARATOR_TIMER = Regex(
        """(?:\s*[•\-|:]?\s*\(?\s*(?:\d{1,2}\s*(?:s|sec|secs|seconds?)|0?\d:\d{2})\s*\)?)+\s*$""",
        RegexOption.IGNORE_CASE
    )
    private val NON_ACCEPT_WORDS = listOf(
        "decline", "reject", "skip", "cancel", "ignore", "close", "dismiss",
        "accepted", "accepting", "accepts", "confirmed", "confirming",
        "auto accept", "auto-accept", "terms", "policy", "privacy", "condition",
        "offline", "go offline", "off duty", "logout", "log out", "sign out",
        "తిరస్కరించండి"
    )
    private val ENGLISH_ACCEPT_START = Regex(
        """^(?:tap\s+to\s+)?(?:accept(?:\s+(?:ride|trip|order|booking|request|now))?|confirm(?:\s+(?:ride|trip|order|booking))?)(?:\s*(?:₹|rs\.?|inr)\s*\d+(?:,\d{2,3})*(?:\.\d{1,2})?)?$"""
    )
    private val TELUGU_ACCEPT_LABELS = setOf(
        "అంగీకరించండి",
        "రైడ్ అంగీకరించండి",
        "ఆర్డర్ అంగీకరించండి",
        "ట్రిప్ అంగీకరించండి",
        "బుకింగ్ అంగీకరించండి"
    )

    fun normalizeLabel(text: String): String {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return ""
        return WHITESPACE_REGEX.replace(trimmed, " ").lowercase()
    }

    fun isSwipeLabel(text: String): Boolean {
        if (text.length > 44) return false
        val t = normalizeLabel(text)
        return t.contains("swipe to accept") ||
            t.contains("slide to accept") ||
            t.contains("swipe to confirm") ||
            t.contains("slide to confirm") ||
            t.contains("swipe right")
    }

    fun isAcceptLabel(text: String): Boolean {
        val normalized = normalizeLabel(text)
        if (normalized.isEmpty() || normalized.length > 44 || isSwipeLabel(normalized)) return false
        if (NON_ACCEPT_WORDS.any { normalized.contains(it) }) return false

        val cleaned = TRAILING_PAREN_OR_SEPARATOR_TIMER.replace(normalized, "").trim()
        if (cleaned.isEmpty()) return false
        if (cleaned in TELUGU_ACCEPT_LABELS || cleaned.startsWith("అంగీకరించండి")) {
            return true
        }
        return ENGLISH_ACCEPT_START.matches(cleaned)
    }

    fun parse(
        platform: GigPlatform,
        pkg: String,
        lines: List<String>,
        swipe: Boolean,
        hasAcceptButton: Boolean = true
    ): ParsedRideCard? {
        return RideOfferValidators.validateAndParse(
            platform = platform,
            pkg = pkg,
            lines = lines,
            hasAcceptButton = hasAcceptButton,
            swipe = swipe
        ).parsedCard
    }
}
