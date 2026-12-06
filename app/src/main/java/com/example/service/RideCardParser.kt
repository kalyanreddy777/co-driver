package com.example.service

import com.example.data.GigPlatform

enum class ReadConfidence { FULL, GUESSED, UNREADABLE }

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
    val totalDistanceKm: Float get() = ((pickupKm ?: 0f) + (dropKm ?: 0f)).coerceAtLeast(0.5f)
    val trueRatePerKm: Float get() = fareRupees.toFloat() / totalDistanceKm
}

object RideCardParser {

    private enum class Label { PICKUP, DROP }
    private class Dist(val index: Int, val km: Float, var label: Label?)

    private val FARE_PREFIX = Regex("""(?:₹|rs\.?|inr)\s*(\d+(?:,\d{2,3})*(?:\.\d{1,2})?)""", RegexOption.IGNORE_CASE)
    private val FARE_SUFFIX = Regex("""(\d+(?:\.\d{1,2})?)\s*₹""")
    private val DISTANCE = Regex(
        """(\d+(?:\.\d+)?)\s*(km|kms|kilometers?|kilometres?|m|meters?|metres?)\b""",
        RegexOption.IGNORE_CASE
    )
    private val DROP_LINE = Regex("""^(drop[- ]?off|drop|destination)\b""", RegexOption.IGNORE_CASE)

    private val PICKUP_WORDS = listOf("pickup", "pick up", "pick-up", "away", "from you")
    private val DROP_WORDS = listOf("drop", "trip", "destination", "ride distance")
    private val FARE_WORDS = listOf("fare", "earn", "payout", "you get", "cash")
    private val NOT_FARE_WORDS = listOf("bonus", "incentive", "boost", "wallet", "balance", "today", "weekly", "target")

    val ACCEPT_WORDS = listOf("accept", "confirm")
    private val REJECT_WORDS = listOf("decline", "reject", "skip", "cancel", "ignore")

    fun isSwipeLabel(text: String): Boolean {
        val t = text.lowercase()
        return t.contains("swipe") || t.contains("slide to")
    }

    fun isAcceptLabel(text: String): Boolean {
        if (text.length > 30 || isSwipeLabel(text)) return false
        val t = text.lowercase()
        return ACCEPT_WORDS.any { t.contains(it) } && REJECT_WORDS.none { t.contains(it) }
    }

    fun parse(platform: GigPlatform, pkg: String, lines: List<String>, swipe: Boolean): ParsedRideCard? {
        val fare = pickFare(lines) ?: return null
        val dists = extractDistances(lines)
        if (dists.isEmpty()) return null

        var pickup = dists.firstOrNull { it.label == Label.PICKUP }?.km
        var drop = dists.firstOrNull { it.label == Label.DROP }?.km
        var confidence = ReadConfidence.FULL

        if (pickup == null || drop == null) {
            val free = dists.filter { it.label == null }
            confidence = when {
                pickup == null && drop == null && dists.size == 2 -> {
                    pickup = dists[0].km; drop = dists[1].km; ReadConfidence.GUESSED
                }
                pickup != null && drop == null && free.size == 1 -> {
                    drop = free[0].km; ReadConfidence.GUESSED
                }
                drop != null && pickup == null && free.size == 1 -> {
                    pickup = free[0].km; ReadConfidence.GUESSED
                }
                else -> ReadConfidence.UNREADABLE
            }
        }
        val p = pickup
        val d = drop
        if (p == null || d == null || p > 40f || d < 0.1f) confidence = ReadConfidence.UNREADABLE

        return ParsedRideCard(pkg, platform, fare, p, d, extractDropText(lines), swipe, confidence)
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
        val distinct = found.map { it.first }.distinct()
        return if (distinct.size == 1) distinct[0] else null   // several different amounts = ambiguous
    }

    private fun labelOf(lower: String): Label? {
        val p = PICKUP_WORDS.any { lower.contains(it) }
        val d = DROP_WORDS.any { lower.contains(it) }
        return when {
            p && !d -> Label.PICKUP
            d && !p -> Label.DROP
            else -> null
        }
    }

    private fun labelAround(before: String, after: String): Label? {
        val b = before.takeLast(28).lowercase()
        val bp = PICKUP_WORDS.maxOf { b.lastIndexOf(it) }
        val bd = DROP_WORDS.maxOf { b.lastIndexOf(it) }
        if (bp >= 0 || bd >= 0) return if (bp > bd) Label.PICKUP else Label.DROP
        return labelOf(after.take(14).lowercase())
    }

    private fun extractDistances(lines: List<String>): List<Dist> {
        val out = mutableListOf<Dist>()
        for ((i, line) in lines.withIndex()) {
            for (m in DISTANCE.findAll(line)) {
                val value = m.groupValues[1].toFloatOrNull() ?: continue
                val km = if (m.groupValues[2].lowercase().startsWith("k")) value else value / 1000f
                if (km > 150f) continue
                val label = labelAround(line.substring(0, m.range.first), line.substring(m.range.last + 1))
                out += Dist(i, km, label)
            }
        }
        // Separate short label nodes ("Pickup", "Drop"): pair each with the adjacent unlabeled value.
        val labelLines = lines.mapIndexedNotNull { j, l ->
            if (l.length <= 22 && l.none { it.isDigit() }) labelOf(l.lowercase())?.let { j to it } else null
        }
        val free = out.filter { it.label == null }
        if (labelLines.isNotEmpty() && free.isNotEmpty()) {
            val labelFirst = labelLines.first().first < free.first().index
            val used = mutableSetOf<Dist>()
            for ((j, lbl) in labelLines) {
                val target = if (labelFirst) {
                    free.firstOrNull { it !in used && it.index > j && it.index - j <= 2 }
                } else {
                    free.lastOrNull { it !in used && it.index < j && j - it.index <= 2 }
                }
                if (target != null) { target.label = lbl; used += target }
            }
        }
        return out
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
