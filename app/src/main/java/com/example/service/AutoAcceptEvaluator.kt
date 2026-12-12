package com.example.service

import com.example.data.RideResultState

enum class FareEligibility(val label: String) {
    ELIGIBLE("Eligible"),
    BELOW_MINIMUM("Below Minimum"),
    UNREADABLE("Unreadable")
}

enum class OfferActionResult(val label: String) {
    ACCEPT_ACTION_SENT("Accept Action Sent"),
    RIDE_CONFIRMED("Ride Confirmed"),
    ACCEPT_FAILED("Accept Failed"),
    OFFER_EXPIRED("Offer Expired"),
    WOULD_ACCEPT("Would Accept"),
    NO_ACTION("No Action")
}

data class OfferEvaluation(
    val isDuplicate: Boolean,
    val eligibility: FareEligibility,
    val resultState: RideResultState,
    val shouldTap: Boolean,
    val actionResult: OfferActionResult,
    val reason: String
)

object AutoAcceptEvaluator {
    private val COUNTDOWN_ONLY_REGEX = Regex(
        """^(?:\d{1,2}\s*(?:s|sec|secs|seconds?)|0?\d:\d{2}|\d{1,2})$""",
        RegexOption.IGNORE_CASE
    )
    private val INLINE_COUNTDOWN_REGEX = Regex(
        """\(?\b(?:\d{1,2}\s*(?:s|sec|secs|seconds?)|0?\d:\d{2})\b\)?""",
        RegexOption.IGNORE_CASE
    )

    private fun stripVolatileCountdown(text: String): String {
        val stripped = INLINE_COUNTDOWN_REGEX.replace(text, " ")
        return RideCardParser.normalizeLabel(stripped)
    }

    fun buildOfferFingerprint(
        packageName: String,
        fareRupees: Int,
        dropText: String,
        acceptLabel: String,
        lines: List<String>
    ): String {
        val stableLines = lines
            .map { stripVolatileCountdown(it) }
            .filter { it.isNotBlank() && !COUNTDOWN_ONLY_REGEX.matches(it) }
            .distinct()
            .take(8)
            .joinToString("|")
        val normalizedDrop = stripVolatileCountdown(dropText)
        val normalizedAccept = stripVolatileCountdown(acceptLabel)
        return "$packageName:$fareRupees:$normalizedDrop:$normalizedAccept:$stableLines"
    }

    fun evaluate(
        fareRupees: Int?,
        minFare: Int,
        confidence: ReadConfidence?,
        acceptButtonFound: Boolean,
        isSwipeToAccept: Boolean,
        autoAcceptEnabled: Boolean,
        isDebugBuild: Boolean,
        offerFingerprint: String,
        lastProcessedFingerprint: String?
    ): OfferEvaluation {
        if (offerFingerprint.isNotBlank() && offerFingerprint == lastProcessedFingerprint) {
            val (existingEligibility, existingState) = when {
                fareRupees == null || fareRupees <= 0 || confidence == ReadConfidence.UNREADABLE ->
                    FareEligibility.UNREADABLE to RideResultState.BELOW_MINIMUM
                fareRupees < minFare ->
                    FareEligibility.BELOW_MINIMUM to RideResultState.BELOW_MINIMUM
                else ->
                    FareEligibility.ELIGIBLE to RideResultState.ELIGIBLE
            }
            return OfferEvaluation(
                isDuplicate = true,
                eligibility = existingEligibility,
                resultState = existingState,
                shouldTap = false,
                actionResult = OfferActionResult.NO_ACTION,
                reason = "Duplicate offer already processed — No action taken."
            )
        }

        if (fareRupees == null || fareRupees <= 0 || confidence == null || confidence == ReadConfidence.UNREADABLE) {
            return OfferEvaluation(
                isDuplicate = false,
                eligibility = FareEligibility.UNREADABLE,
                resultState = RideResultState.BELOW_MINIMUM,
                shouldTap = false,
                actionResult = OfferActionResult.NO_ACTION,
                reason = "Fare unreadable — No action taken."
            )
        }

        if (fareRupees < minFare) {
            return OfferEvaluation(
                isDuplicate = false,
                eligibility = FareEligibility.BELOW_MINIMUM,
                resultState = RideResultState.BELOW_MINIMUM,
                shouldTap = false,
                actionResult = OfferActionResult.NO_ACTION,
                reason = "Below minimum fare — No action taken."
            )
        }

        if (!acceptButtonFound) {
            return OfferEvaluation(
                isDuplicate = false,
                eligibility = FareEligibility.ELIGIBLE,
                resultState = RideResultState.ELIGIBLE,
                shouldTap = false,
                actionResult = OfferActionResult.NO_ACTION,
                reason = "Accept button not found — No action taken."
            )
        }

        if (isSwipeToAccept) {
            return OfferEvaluation(
                isDuplicate = false,
                eligibility = FareEligibility.ELIGIBLE,
                resultState = RideResultState.ELIGIBLE,
                shouldTap = false,
                actionResult = OfferActionResult.NO_ACTION,
                reason = "Swipe-to-accept offer — No tap action taken."
            )
        }

        if (isDebugBuild) {
            val debugReason = if (autoAcceptEnabled) {
                "DEBUG build — Would accept ₹$fareRupees (physical tap disabled)."
            } else {
                "DEBUG build — Would accept ₹$fareRupees if enabled (auto-accept OFF)."
            }
            return OfferEvaluation(
                isDuplicate = false,
                eligibility = FareEligibility.ELIGIBLE,
                resultState = RideResultState.ELIGIBLE,
                shouldTap = false,
                actionResult = OfferActionResult.WOULD_ACCEPT,
                reason = debugReason
            )
        }

        if (!autoAcceptEnabled) {
            return OfferEvaluation(
                isDuplicate = false,
                eligibility = FareEligibility.ELIGIBLE,
                resultState = RideResultState.ELIGIBLE,
                shouldTap = false,
                actionResult = OfferActionResult.NO_ACTION,
                reason = "Auto-accept is OFF — No action taken."
            )
        }

        return OfferEvaluation(
            isDuplicate = false,
            eligibility = FareEligibility.ELIGIBLE,
            resultState = RideResultState.ACCEPT_ACTION_SENT,
            shouldTap = true,
            actionResult = OfferActionResult.ACCEPT_ACTION_SENT,
            reason = "Eligible offer (₹$fareRupees >= ₹$minFare) — Sending Accept click."
        )
    }
}
