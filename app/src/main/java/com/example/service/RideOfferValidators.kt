package com.example.service

import com.example.data.GigPlatform

data class OfferValidationResult(
    val isGenuineOffer: Boolean,
    val parsedCard: ParsedRideCard?,
    val rejectionReason: String = ""
)

/**
 * Platform-specific ride-offer validators for Rapido, Uber, and Ola.
 * Prevents non-ride screens (referrals, notifications, wallets, earnings, home/map screens)
 * from ever being misclassified as incoming ride offers.
 */
object RideOfferValidators {

    val SUPPORTED_RIDE_PACKAGES: Set<String> = setOf(
        GigPlatform.RAPIDO.packageName,
        GigPlatform.UBER.packageName,
        GigPlatform.OLA.packageName
    )

    private val FARE_PREFIX = Regex(
        """(?:₹|rs\.?|inr)\s*(\d+(?:,\d{2,3})*(?:\.\d{1,2})?)""",
        RegexOption.IGNORE_CASE
    )
    private val FARE_SUFFIX = Regex(
        """(\d+(?:,\d{2,3})*(?:\.\d{1,2})?)\s*(?:₹|rs\.?|inr)\b""",
        RegexOption.IGNORE_CASE
    )
    private val DISTANCE_OR_TIME = Regex(
        """\b\d+(?:\.\d+)?\s*(?:km|kms|m|min|mins|minute|minutes)\b""",
        RegexOption.IGNORE_CASE
    )
    private val DROP_LINE = Regex("""^(drop[- ]?off|drop|destination)\b""", RegexOption.IGNORE_CASE)

    // Non-ride screen markers shared across driver apps
    private val REFERRAL_OR_PROMO_PHRASES = listOf(
        "referral", "for each referral", "refer & earn", "refer and earn",
        "more to earn", "invite friends", "invite & earn", "invite code",
        "share code", "bonus offer", "scratch card", "cashback"
    )
    private val NOTIFICATION_OR_INBOX_PHRASES = listOf(
        "notification", "notifications", "inbox", "announcements",
        "no new messages", "all caught up", "unread messages"
    )
    private val WALLET_OR_EARNINGS_OR_HISTORY_PHRASES = listOf(
        "my wallet", "wallet balance", "wallet history", "available balance", "withdraw",
        "payout history", "today's earnings", "todays earnings", "weekly earnings",
        "trip history", "ride history", "completed rides", "past trips",
        "my rides", "account settings", "help & support", "rate card"
    )

    // Lines excluded from fare extraction even on a valid screen
    private val NON_FARE_LINE_WORDS = listOf(
        "referral", "refer", "invite", "more to earn", "for each",
        "bonus", "incentive", "boost", "quest", "surge",
        "wallet", "balance", "withdraw", "today", "weekly", "target",
        "cashback", "reward", "penalty", "fine", "due", "earnings"
    )

    private val EXPLICIT_RIDE_FARE_WORDS = listOf(
        "ride fare", "trip fare", "estimated fare", "est. fare",
        "fare", "cash", "payout", "collect"
    )

    fun validateAndParse(
        platform: GigPlatform?,
        pkg: String,
        lines: List<String>,
        hasAcceptButton: Boolean,
        swipe: Boolean
    ): OfferValidationResult {
        if (platform == null || pkg !in SUPPORTED_RIDE_PACKAGES || platform.packageName != pkg) {
            return OfferValidationResult(
                isGenuineOffer = false,
                parsedCard = null,
                rejectionReason = "Unsupported package: $pkg"
            )
        }
        val cleanLines = lines.map { it.trim() }.filter { it.isNotBlank() }
        if (cleanLines.isEmpty()) {
            return OfferValidationResult(
                isGenuineOffer = false,
                parsedCard = null,
                rejectionReason = "No visible text on screen"
            )
        }

        val normalizedLines = cleanLines.map { RideCardParser.normalizeLabel(it) }

        return when (platform) {
            GigPlatform.RAPIDO -> validateRapido(pkg, cleanLines, normalizedLines, hasAcceptButton, swipe)
            GigPlatform.UBER -> validateUber(pkg, cleanLines, normalizedLines, hasAcceptButton, swipe)
            GigPlatform.OLA -> validateOla(pkg, cleanLines, normalizedLines, hasAcceptButton, swipe)
            else -> OfferValidationResult(
                isGenuineOffer = false,
                parsedCard = null,
                rejectionReason = "No ride-offer validator for ${platform.displayName}"
            )
        }
    }

    private fun validateRapido(
        pkg: String,
        rawLines: List<String>,
        normalizedLines: List<String>,
        hasAcceptButton: Boolean,
        swipe: Boolean
    ): OfferValidationResult {
        nonRideScreenReason(normalizedLines, hasAcceptButton)?.let { reason ->
            return OfferValidationResult(false, null, reason)
        }

        val isIdleHome = normalizedLines.any {
            it == "go online" || it == "you are offline" || it == "you're offline" ||
                it.contains("searching for orders") || it.contains("waiting for orders") ||
                it.contains("demand area")
        }
        if (isIdleHome && !hasAcceptButton) {
            return OfferValidationResult(false, null, "Rapido home/idle screen — Not a ride offer.")
        }

        val hasRouteOrDistance = normalizedLines.any { line ->
            DISTANCE_OR_TIME.containsMatchIn(line) ||
                line.contains("pickup") || line.contains("drop") ||
                line.contains("పికప్") || line.contains("డ్రాప్") ||
                line.contains("away")
        }
        val hasOfferHeader = normalizedLines.any { line ->
            line.contains("new order") || line.contains("new ride") ||
                line.contains("ride request") || line.contains("order request") ||
                line.contains("incoming")
        }

        if (!hasAcceptButton && !swipe && !(hasRouteOrDistance && hasOfferHeader)) {
            return OfferValidationResult(
                isGenuineOffer = false,
                parsedCard = null,
                rejectionReason = "Not a Rapido ride-offer screen."
            )
        }

        val fare = extractRideFare(rawLines, normalizedLines)
            ?: return OfferValidationResult(
                isGenuineOffer = true,
                parsedCard = null,
                rejectionReason = "Rapido offer missing readable ride fare."
            )

        val card = ParsedRideCard(
            packageName = pkg,
            platform = GigPlatform.RAPIDO,
            fareRupees = fare,
            pickupKm = null,
            dropKm = null,
            dropLocationText = extractDropText(rawLines),
            isSwipeToAccept = swipe,
            confidence = ReadConfidence.FARE_ONLY
        )
        return OfferValidationResult(isGenuineOffer = true, parsedCard = card)
    }

    private fun validateUber(
        pkg: String,
        rawLines: List<String>,
        normalizedLines: List<String>,
        hasAcceptButton: Boolean,
        swipe: Boolean
    ): OfferValidationResult {
        nonRideScreenReason(normalizedLines, hasAcceptButton)?.let { reason ->
            return OfferValidationResult(false, null, reason)
        }

        val isUberHomeOrSearching = normalizedLines.any { line ->
            line == "go" || line == "offline" || line == "online" ||
                line.contains("you're online") || line.contains("you are online") ||
                line.contains("you're offline") || line.contains("you are offline") ||
                line.contains("finding trips") || line.contains("looking for trips") ||
                line.contains("opportunities") || line.contains("waybill") ||
                line.contains("see driving time")
        }
        if (isUberHomeOrSearching && !hasAcceptButton) {
            return OfferValidationResult(false, null, "Uber home/searching screen — Not a ride offer.")
        }

        val hasTripStructure = normalizedLines.any { line ->
            DISTANCE_OR_TIME.containsMatchIn(line) ||
                line.contains("uberx") || line.contains("uber auto") ||
                line.contains("uber moto") || line.contains("premier") ||
                line.contains("pickup") || line.contains("drop")
        }

        if (!hasAcceptButton && !swipe && !hasTripStructure) {
            return OfferValidationResult(
                isGenuineOffer = false,
                parsedCard = null,
                rejectionReason = "Not an Uber ride-offer screen."
            )
        }
        // On Uber, an offer card must have trip structure alongside an Accept action (or explicit offer structure)
        if (!hasTripStructure && !hasAcceptButton) {
            return OfferValidationResult(false, null, "Uber screen lacks trip-offer structure.")
        }

        val fare = extractRideFare(rawLines, normalizedLines)
            ?: return OfferValidationResult(
                isGenuineOffer = true,
                parsedCard = null,
                rejectionReason = "Uber offer missing readable ride fare."
            )

        val card = ParsedRideCard(
            packageName = pkg,
            platform = GigPlatform.UBER,
            fareRupees = fare,
            pickupKm = null,
            dropKm = null,
            dropLocationText = extractDropText(rawLines),
            isSwipeToAccept = swipe,
            confidence = ReadConfidence.FARE_ONLY
        )
        return OfferValidationResult(isGenuineOffer = true, parsedCard = card)
    }

    private fun validateOla(
        pkg: String,
        rawLines: List<String>,
        normalizedLines: List<String>,
        hasAcceptButton: Boolean,
        swipe: Boolean
    ): OfferValidationResult {
        nonRideScreenReason(normalizedLines, hasAcceptButton)?.let { reason ->
            return OfferValidationResult(false, null, reason)
        }

        val isOlaIdleScreen = normalizedLines.any { line ->
            line == "on duty" || line == "off duty" ||
                line.contains("you are online") || line.contains("searching for bookings") ||
                line.contains("go online") || line.contains("duty off")
        }
        if (isOlaIdleScreen && !hasAcceptButton) {
            return OfferValidationResult(false, null, "Ola home/idle screen — Not a ride offer.")
        }

        val hasOfferStructure = normalizedLines.any { line ->
            DISTANCE_OR_TIME.containsMatchIn(line) ||
                line.contains("pickup") || line.contains("drop") ||
                line.contains("mini") || line.contains("prime") ||
                line.contains("auto") || line.contains("bike")
        }

        if (!hasAcceptButton && !swipe && !hasOfferStructure) {
            return OfferValidationResult(
                isGenuineOffer = false,
                parsedCard = null,
                rejectionReason = "Not an Ola ride-offer screen."
            )
        }

        val fare = extractRideFare(rawLines, normalizedLines)
            ?: return OfferValidationResult(
                isGenuineOffer = true,
                parsedCard = null,
                rejectionReason = "Ola offer missing readable ride fare."
            )

        val card = ParsedRideCard(
            packageName = pkg,
            platform = GigPlatform.OLA,
            fareRupees = fare,
            pickupKm = null,
            dropKm = null,
            dropLocationText = extractDropText(rawLines),
            isSwipeToAccept = swipe,
            confidence = ReadConfidence.FARE_ONLY
        )
        return OfferValidationResult(isGenuineOffer = true, parsedCard = card)
    }

    private fun nonRideScreenReason(normalizedLines: List<String>, hasAcceptButton: Boolean): String? {
        if (normalizedLines.any { line -> REFERRAL_OR_PROMO_PHRASES.any { line.contains(it) } }) {
            return "Referral/promo message ignored — Not a ride offer."
        }
        if (normalizedLines.any { line -> NOTIFICATION_OR_INBOX_PHRASES.any { line.contains(it) } }) {
            return "Notification/inbox screen ignored — Not a ride offer."
        }
        if (normalizedLines.any { line -> WALLET_OR_EARNINGS_OR_HISTORY_PHRASES.any { line.contains(it) } } ||
            (!hasAcceptButton && normalizedLines.any { it == "wallet" || it.startsWith("wallet ") || it == "earnings" })
        ) {
            return "Wallet/earnings/history screen ignored — Not a ride offer."
        }
        return null
    }

    private fun extractRideFare(rawLines: List<String>, normalizedLines: List<String>): Int? {
        val found = mutableListOf<Pair<Int, Boolean>>()
        for (i in rawLines.indices) {
            val raw = rawLines[i]
            val lower = normalizedLines[i]
            if (NON_FARE_LINE_WORDS.any { lower.contains(it) }) continue
            val hasExplicitFareWord = EXPLICIT_RIDE_FARE_WORDS.any { lower.contains(it) }
            val matches = FARE_PREFIX.findAll(raw).map { it.groupValues[1] } +
                FARE_SUFFIX.findAll(raw).map { it.groupValues[1] }
            for (token in matches) {
                val amount = token.replace(",", "").toDoubleOrNull()?.toInt() ?: continue
                if (amount in 10..10000) {
                    found += amount to hasExplicitFareWord
                }
            }
        }
        if (found.isEmpty()) return null
        return found.firstOrNull { it.second }?.first ?: found.first().first
    }

    private fun extractDropText(lines: List<String>): String {
        for ((i, raw) in lines.withIndex()) {
            val line = raw.trim()
            val m = DROP_LINE.find(line) ?: continue
            val rest = line.drop(m.value.length).trimStart(':', '-', '–', ' ')
            if (rest.length >= 3 && !DISTANCE_OR_TIME.containsMatchIn(rest) && !FARE_PREFIX.containsMatchIn(rest)) {
                return rest
            }
            val next = lines.getOrNull(i + 1)?.trim().orEmpty()
            if (next.length >= 3 &&
                !DISTANCE_OR_TIME.containsMatchIn(next) &&
                !FARE_PREFIX.containsMatchIn(next) &&
                !RideCardParser.isAcceptLabel(next)
            ) {
                return next
            }
        }
        return ""
    }
}
