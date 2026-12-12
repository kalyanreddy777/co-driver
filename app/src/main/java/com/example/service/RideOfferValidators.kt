package com.example.service

import com.example.data.GigPlatform

data class OfferValidationResult(
    val isGenuineOffer: Boolean,
    val parsedCard: ParsedRideCard?,
    val rejectionReason: String = ""
)

enum class PostAcceptOutcome {
    CONFIRMED,
    EXPIRED,
    FAILED,
    STILL_ON_OFFER,
    INCONCLUSIVE
}

/**
 * Platform-specific ride-offer validators and booking confirmation detectors
 * strictly scoped to Rapido, Uber, and Ola.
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
    private val DROP_LINE = Regex("""^(drop[- ]?off|drop|destination|డ్రాప్)\b""", RegexOption.IGNORE_CASE)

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
        "earnings activity", "trip history", "ride history", "completed rides", "past trips",
        "my rides", "account settings", "help & support", "rate card", "ola money"
    )
    private val NON_OFFER_DIALOG_PHRASES = listOf(
        "go offline", "go off duty", "end duty", "log out", "logout", "sign out",
        "switch vehicle", "verify identity", "community guidelines", "update app"
    )

    // Always non-fare amounts
    private val STRICT_NON_FARE_WORDS = listOf(
        "referral", "refer", "invite", "more to earn", "for each",
        "wallet", "balance", "withdraw", "today", "weekly", "target",
        "cashback", "reward", "penalty", "fine", "due", "earnings"
    )
    // Surge/boost words are ignored unless paired with an explicit primary ride-fare cue
    private val CONDITIONAL_PROMO_WORDS = listOf(
        "bonus", "incentive", "boost", "quest", "surge"
    )
    private val EXPLICIT_RIDE_FARE_WORDS = listOf(
        "ride fare", "trip fare", "estimated fare", "est. fare", "est fare",
        "upfront", "net", "fare", "cash", "payout", "collect", "incl"
    )

    private val COMMON_EXPIRED_PHRASES = listOf(
        "offer expired", "ride expired", "booking expired", "request expired",
        "no longer available", "already accepted", "taken by another",
        "another driver", "trip taken", "too late", "offer ended", "order missed",
        "గడువు ముగిసింది", "ఇతర డ్రైవర్ తీసుకున్నారు"
    )
    private val COMMON_FAILED_PHRASES = listOf(
        "unable to accept", "accept failed", "could not accept", "failed to accept",
        "something went wrong", "network error", "connection error", "try again"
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
        }
    }

    fun detectPostAcceptOutcome(
        platform: GigPlatform?,
        pkg: String,
        lines: List<String>,
        hasAcceptButton: Boolean,
        expectedFareRupees: Int?
    ): PostAcceptOutcome {
        if (platform == null || pkg !in SUPPORTED_RIDE_PACKAGES || platform.packageName != pkg) {
            return PostAcceptOutcome.INCONCLUSIVE
        }
        val cleanLines = lines.map { it.trim() }.filter { it.isNotBlank() }
        if (cleanLines.isEmpty()) return PostAcceptOutcome.INCONCLUSIVE
        val normalized = cleanLines.map { RideCardParser.normalizeLabel(it) }

        if (normalized.any { line -> COMMON_EXPIRED_PHRASES.any { line.contains(it) } }) {
            return PostAcceptOutcome.EXPIRED
        }
        if (normalized.any { line -> COMMON_FAILED_PHRASES.any { line.contains(it) } }) {
            return PostAcceptOutcome.FAILED
        }
        if (nonRideScreenReason(normalized, hasAcceptButton) != null) {
            return PostAcceptOutcome.INCONCLUSIVE
        }

        // If the Accept CTA and incoming offer are still on screen, the offer hasn't transitioned yet.
        val currentOfferCheck = validateAndParse(platform, pkg, cleanLines, hasAcceptButton, swipe = false)
        if (hasAcceptButton && currentOfferCheck.isGenuineOffer &&
            (expectedFareRupees == null || currentOfferCheck.parsedCard?.fareRupees == expectedFareRupees)
        ) {
            return PostAcceptOutcome.STILL_ON_OFFER
        }

        // If Accept button is gone and platform returned to idle/searching screen, the offer expired or was missed.
        if (!hasAcceptButton && isPlatformIdleScreen(platform, normalized)) {
            return PostAcceptOutcome.EXPIRED
        }

        if (hasAcceptButton) {
            return PostAcceptOutcome.INCONCLUSIVE
        }

        return when (platform) {
            GigPlatform.RAPIDO -> {
                val confirmedMarkers = listOf(
                    "navigate to pickup", "go to pickup", "reached pickup", "arrived at pickup",
                    "start ride", "start order", "enter otp", "enter pin", "call customer",
                    "on the way to pickup", "రైడ్ ప్రారంభించండి", "పికప్‌కు వెళ్లండి",
                    "పికప్‌కు చేరుకున్నాను", "కస్టమర్‌కు కాల్", "ఓటీపీ"
                )
                if (normalized.any { line -> confirmedMarkers.any { line.contains(it) } }) {
                    PostAcceptOutcome.CONFIRMED
                } else {
                    PostAcceptOutcome.INCONCLUSIVE
                }
            }
            GigPlatform.UBER -> {
                val confirmedMarkers = listOf(
                    "picking up", "pick up", "start trip", "navigate", "waybill",
                    "contact rider", "message rider", "call rider", "wait time",
                    "arrived", "heading to", "verify pin", "pin required", "trip in progress"
                )
                if (normalized.any { line -> confirmedMarkers.any { line.contains(it) } }) {
                    PostAcceptOutcome.CONFIRMED
                } else {
                    PostAcceptOutcome.INCONCLUSIVE
                }
            }
            GigPlatform.OLA -> {
                val confirmedMarkers = listOf(
                    "reach pickup", "navigate to pickup", "arrived", "start trip", "start ride",
                    "enter otp", "verify otp", "call customer", "call rider", "on trip",
                    "booking confirmed", "customer pickup", "heading to pickup"
                )
                if (normalized.any { line -> confirmedMarkers.any { line.contains(it) } }) {
                    PostAcceptOutcome.CONFIRMED
                } else {
                    PostAcceptOutcome.INCONCLUSIVE
                }
            }
        }
    }

    private fun isPlatformIdleScreen(platform: GigPlatform, normalizedLines: List<String>): Boolean {
        return when (platform) {
            GigPlatform.RAPIDO -> normalizedLines.any {
                it == "go online" || it == "you are offline" || it == "you're offline" ||
                    it.contains("searching for orders") || it.contains("waiting for orders") ||
                    it.contains("demand area")
            }
            GigPlatform.UBER -> normalizedLines.any {
                it == "go" || it == "offline" || it == "online" ||
                    it.contains("you're online") || it.contains("you are online") ||
                    it.contains("you're offline") || it.contains("you are offline") ||
                    it.contains("finding trips") || it.contains("looking for trips") ||
                    it.contains("see driving time")
            }
            GigPlatform.OLA -> normalizedLines.any {
                it == "on duty" || it == "off duty" || it == "duty off" ||
                    it.contains("you are online") || it.contains("searching for bookings") ||
                    it.contains("bookings will appear") || it.contains("go online")
            }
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

        if (isPlatformIdleScreen(GigPlatform.RAPIDO, normalizedLines) && !hasAcceptButton) {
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
                line.contains("incoming") || line.contains("ఎక్స్ట్రా డ్యూటీ")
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

        if (isPlatformIdleScreen(GigPlatform.UBER, normalizedLines) && !hasAcceptButton) {
            return OfferValidationResult(false, null, "Uber home/searching screen — Not a ride offer.")
        }

        val hasTripStructure = normalizedLines.any { line ->
            DISTANCE_OR_TIME.containsMatchIn(line) ||
                line.contains("ubergo") || line.contains("uber go") ||
                line.contains("uberauto") || line.contains("uber auto") ||
                line.contains("uberx") || line.contains("uber moto") ||
                line.contains("moto") || line.contains("premier") ||
                line.contains("uberxl") || line.contains("intercity") ||
                line.contains("exclusive") || line.contains("pickup") ||
                line.contains("pick-up") || line.contains("drop") ||
                line.contains("away")
        }

        if (!hasAcceptButton && !swipe && !hasTripStructure) {
            return OfferValidationResult(
                isGenuineOffer = false,
                parsedCard = null,
                rejectionReason = "Not an Uber ride-offer screen."
            )
        }
        if (!hasTripStructure) {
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

        if (isPlatformIdleScreen(GigPlatform.OLA, normalizedLines) && !hasAcceptButton) {
            return OfferValidationResult(false, null, "Ola home/idle screen — Not a ride offer.")
        }

        val hasOfferStructure = normalizedLines.any { line ->
            DISTANCE_OR_TIME.containsMatchIn(line) ||
                line.contains("pickup") || line.contains("drop") ||
                line.contains("new booking") || line.contains("booking request") ||
                line.contains("mini") || line.contains("micro") ||
                line.contains("prime") || line.contains("sedan") ||
                line.contains("auto") || line.contains("bike") ||
                line.contains("rentals") || line.contains("outstation")
        }

        if (!hasAcceptButton && !swipe && !hasOfferStructure) {
            return OfferValidationResult(
                isGenuineOffer = false,
                parsedCard = null,
                rejectionReason = "Not an Ola ride-offer screen."
            )
        }
        if (!hasOfferStructure) {
            return OfferValidationResult(false, null, "Ola screen lacks booking-offer structure.")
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
        if (normalizedLines.any { line -> NON_OFFER_DIALOG_PHRASES.any { line.contains(it) } }) {
            return "Settings/confirmation dialog ignored — Not a ride offer."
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
            if (STRICT_NON_FARE_WORDS.any { lower.contains(it) }) continue
            val hasExplicitFareWord = EXPLICIT_RIDE_FARE_WORDS.any { lower.contains(it) }
            if (CONDITIONAL_PROMO_WORDS.any { lower.contains(it) } && !hasExplicitFareWord) continue

            val matches = FARE_PREFIX.findAll(raw).map { it.groupValues[1] } +
                FARE_SUFFIX.findAll(raw).map { it.groupValues[1] }
            for (token in matches) {
                val amount = token.replace(",", "").toDoubleOrNull()?.toInt() ?: continue
                if (amount in 10..15000) {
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
