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

    private val FARE_PREFIX = Regex("""(?:₹|rs\.?|inr)\s*(\d+(?:,\d{2,3})*(?:\.\d{1,2})?)""", RegexOption.IGNORE_CASE)
    private val FARE_SUFFIX = Regex("""(\d+(?:,\d{2,3})*(?:\.\d{1,2})?)\s*(?:₹|rs\.?|inr)\b""", RegexOption.IGNORE_CASE)
    private val DISTANCE = Regex(
        """(\d+(?:\.\d+)?)\s*(km|kms|kilometers?|kilometres?|m|meters?|metres?)\b""",
        RegexOption.IGNORE_CASE
    )
    private val DROP_LINE = Regex("""^(drop[- ]?off|drop|destination)\b""", RegexOption.IGNORE_CASE)

    private val FARE_WORDS = listOf("fare", "earn", "payout", "you get", "cash")
    private val NOT_FARE_WORDS = listOf("bonus", "incentive", "boost", "wallet", "balance", "today", "weekly", "target")

    val ACCEPT_WORDS = listOf("accept", "confirm", "అంగీకరించండి")
    private val NON_ACCEPT_WORDS = listOf(
        "decline", "reject", "skip", "cancel", "ignore", "close", "dismiss",
        "accepted", "accepting", "confirmed", "confirming",
        "auto accept", "auto-accept", "terms", "policy", "privacy", "condition",
        "తిరస్కరించండి"
    )
    private val ENGLISH_ACCEPT_START = Regex("""^(?:tap\s+to\s+)?(?:accept|confirm)\b.*""")

    fun normalizeLabel(text: String): String {
        return text.trim().replace(Regex("""\s+"""), " ").lowercase()
    }

    fun isSwipeLabel(text: String): Boolean {
        if (text.length > 40) return false
        val t = normalizeLabel(text)
        return t.contains("swipe to accept") ||
            t.contains("slide to accept") ||
            t.contains("swipe to confirm") ||
            t.contains("slide to confirm") ||
            t.contains("swipe right")
    }

    fun isAcceptLabel(text: String): Boolean {
        val normalized = normalizeLabel(text)
        if (normalized.isEmpty() || normalized.length > 36 || isSwipeLabel(normalized)) return false
        if (NON_ACCEPT_WORDS.any { normalized.contains(it) }) return false

        if (normalized.startsWith("అంగీకరించండి") ||
            normalized == "రైడ్ అంగీకరించండి" ||
            normalized == "ఆర్డర్ అంగీకరించండి"
        ) {
            return true
        }
        return ENGLISH_ACCEPT_START.matches(normalized)
    }

    fun parse(platform: GigPlatform, pkg: String, lines: List<String>, swipe: Boolean): ParsedRideCard? {
        val fare = pickFare(lines) ?: return null
        return ParsedRideCard(
            pkg, platform, fare,
            pickupKm = null, dropKm = null,
            dropLocationText = extractDropText(lines),
            isSwipeToAccept = swipe,
            confidence = ReadConfidence.FARE_ONLY
        )
    }

    private fun pickFare(lines: List<String>): Int? {
        val found = mutableListOf<Pair<Int, Boolean>>()
        for (line in lines) {
            val lower = line.lowercase()
            if (NOT_FARE_WORDS.any { lower.contains(it) }) continue
            val hasFareWord = FARE_WORDS.any { lower.contains(it) }
            val raws = FARE_PREFIX.findAll(line).map { it.groupValues[1] } +
                FARE_SUFFIX.findAll(line).map { it.groupValues[1] }
            for (raw in raws) {
                val v = raw.replace(",", "").toDoubleOrNull()?.toInt() ?: continue
                if (v in 10..10000) found += v to hasFareWord
            }
        }
        if (found.isEmpty()) return null
        found.firstOrNull { it.second }?.let { return it.first }
        // Swayam takes the first fare it finds. Lines with bonus/incentive/wallet words are already skipped above.
        return found.first().first
    }

    private fun extractDropText(lines: List<String>): String {
        for ((i, raw) in lines.withIndex()) {
            val line = raw.trim()
            val m = DROP_LINE.find(line) ?: continue
            val rest = line.drop(m.value.length).trimStart(':', '-', '–', ' ')
            if (rest.length >= 3 && !DISTANCE.containsMatchIn(rest) && !FARE_PREFIX.containsMatchIn(rest)) return rest
            val next = lines.getOrNull(i + 1)?.trim().orEmpty()
            if (next.length >= 3 && !DISTANCE.containsMatchIn(next) && !FARE_PREFIX.containsMatchIn(next) && !isAcceptLabel(next)) return next
        }
        return ""
    }
}
