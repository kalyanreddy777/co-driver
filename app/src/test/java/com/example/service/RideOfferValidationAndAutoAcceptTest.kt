package com.example.service

import com.example.data.GigPlatform
import com.example.data.RideResultState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RideOfferValidationAndAutoAcceptTest {

    @Test
    fun `1 Rapido referral text containing 200 is NOT a ride`() {
        val result = RideOfferValidators.validateAndParse(
            platform = GigPlatform.RAPIDO,
            pkg = GigPlatform.RAPIDO.packageName,
            lines = listOf("₹200 More to Earn", "You get ₹200 for each referral", "Share Invite Code"),
            hasAcceptButton = false,
            swipe = false
        )
        assertFalse(result.isGenuineOffer)
        assertNull(result.parsedCard)
        assertTrue(result.rejectionReason.contains("Referral", ignoreCase = true))
    }

    @Test
    fun `2 referral message even with ambiguous button never produces ride card or log`() {
        val result = RideOfferValidators.validateAndParse(
            platform = GigPlatform.RAPIDO,
            pkg = GigPlatform.RAPIDO.packageName,
            lines = listOf("Refer & Earn", "₹200 More to Earn", "You get ₹200 for each referral", "Accept"),
            hasAcceptButton = true,
            swipe = false
        )
        assertFalse(result.isGenuineOffer)
        assertNull(result.parsedCard)
    }

    @Test
    fun `3 Rapido notification history screen is NOT a ride`() {
        val result = RideOfferValidators.validateAndParse(
            platform = GigPlatform.RAPIDO,
            pkg = GigPlatform.RAPIDO.packageName,
            lines = listOf("Notifications", "Bonus credited ₹200", "2 hours ago"),
            hasAcceptButton = false,
            swipe = false
        )
        assertFalse(result.isGenuineOffer)
        assertNull(result.parsedCard)
        assertTrue(result.rejectionReason.contains("Notification", ignoreCase = true))
    }

    @Test
    fun `4 Uber normal home or map screen produces no ride offer`() {
        val result = RideOfferValidators.validateAndParse(
            platform = GigPlatform.UBER,
            pkg = GigPlatform.UBER.packageName,
            lines = listOf("You're offline", "Go", "Opportunities", "₹180 surge nearby"),
            hasAcceptButton = false,
            swipe = false
        )
        assertFalse(result.isGenuineOffer)
        assertNull(result.parsedCard)
    }

    @Test
    fun `5 Uber online searching screen produces no ride offer`() {
        val result = RideOfferValidators.validateAndParse(
            platform = GigPlatform.UBER,
            pkg = GigPlatform.UBER.packageName,
            lines = listOf("You're online", "Finding trips", "₹50 surge", "See driving time"),
            hasAcceptButton = false,
            swipe = false
        )
        assertFalse(result.isGenuineOffer)
        assertNull(result.parsedCard)
    }

    @Test
    fun `6 unrelated app containing 200 is ignored`() {
        assertFalse("com.whatsapp" in RideOfferValidators.SUPPORTED_RIDE_PACKAGES)
        val platform = GigPlatform.fromPackageName("com.whatsapp")
        assertNull(platform)
        val result = RideOfferValidators.validateAndParse(
            platform = platform,
            pkg = "com.whatsapp",
            lines = listOf("Friend sent ₹200", "Pickup 2 km", "Accept"),
            hasAcceptButton = true,
            swipe = false
        )
        assertFalse(result.isGenuineOffer)
        assertNull(result.parsedCard)
    }

    @Test
    fun `7 genuine offer with fare below minimum is left untouched`() {
        val validation = RideOfferValidators.validateAndParse(
            platform = GigPlatform.RAPIDO,
            pkg = GigPlatform.RAPIDO.packageName,
            lines = listOf("New Order", "Pickup 1.2 km", "Drop: Madhapur (4.5 km)", "₹89", "అంగీకరించండి"),
            hasAcceptButton = true,
            swipe = false
        )
        assertTrue(validation.isGenuineOffer)
        val card = validation.parsedCard
        assertNotNull(card)
        assertEquals(89, card?.fareRupees)

        val eval = AutoAcceptEvaluator.evaluate(
            fareRupees = card?.fareRupees,
            minFare = 100,
            confidence = card?.confidence,
            acceptButtonFound = true,
            isSwipeToAccept = false,
            autoAcceptEnabled = true,
            isDebugBuild = false,
            offerFingerprint = "rapido-89-madhapur",
            lastProcessedFingerprint = null
        )
        assertEquals(FareEligibility.BELOW_MINIMUM, eval.eligibility)
        assertFalse(eval.shouldTap)
        assertEquals(OfferActionResult.NO_ACTION, eval.actionResult)
    }

    @Test
    fun `8 genuine offer at or above minimum is eligible`() {
        val validation = RideOfferValidators.validateAndParse(
            platform = GigPlatform.UBER,
            pkg = GigPlatform.UBER.packageName,
            lines = listOf("Uber Auto", "Pickup 3 mins (0.8 km)", "Drop-off: Jubilee Hills", "₹150", "Accept"),
            hasAcceptButton = true,
            swipe = false
        )
        assertTrue(validation.isGenuineOffer)
        val card = validation.parsedCard
        assertNotNull(card)
        assertEquals(150, card?.fareRupees)

        val eval = AutoAcceptEvaluator.evaluate(
            fareRupees = card?.fareRupees,
            minFare = 120,
            confidence = card?.confidence,
            acceptButtonFound = true,
            isSwipeToAccept = false,
            autoAcceptEnabled = true,
            isDebugBuild = false,
            offerFingerprint = "uber-150-jubilee",
            lastProcessedFingerprint = null
        )
        assertEquals(FareEligibility.ELIGIBLE, eval.eligibility)
        assertEquals(RideResultState.ACCEPT_ACTION_SENT, eval.resultState)
        assertTrue(eval.shouldTap)
        assertEquals(OfferActionResult.ACCEPT_ACTION_SENT, eval.actionResult)
    }

    @Test
    fun `9 missing Accept button produces no action`() {
        val eval = AutoAcceptEvaluator.evaluate(
            fareRupees = 160,
            minFare = 100,
            confidence = ReadConfidence.FARE_ONLY,
            acceptButtonFound = false,
            isSwipeToAccept = false,
            autoAcceptEnabled = true,
            isDebugBuild = false,
            offerFingerprint = "rapido-160-no-btn",
            lastProcessedFingerprint = null
        )
        assertEquals(FareEligibility.ELIGIBLE, eval.eligibility)
        assertFalse(eval.shouldTap)
        assertEquals(OfferActionResult.NO_ACTION, eval.actionResult)
    }

    @Test
    fun `10 repeated accessibility events do not create duplicate entries or TTS`() {
        val fp1 = AutoAcceptEvaluator.buildOfferFingerprint(
            packageName = GigPlatform.RAPIDO.packageName,
            fareRupees = 140,
            dropText = "Gachibowli",
            acceptLabel = "Accept",
            lines = listOf("14s", "Drop Gachibowli", "₹140", "Accept")
        )
        val fp2 = AutoAcceptEvaluator.buildOfferFingerprint(
            packageName = GigPlatform.RAPIDO.packageName,
            fareRupees = 140,
            dropText = "Gachibowli",
            acceptLabel = "Accept",
            lines = listOf("13s", "Drop Gachibowli", "₹140", "Accept")
        )
        assertEquals(fp1, fp2)

        val secondEval = AutoAcceptEvaluator.evaluate(
            fareRupees = 140,
            minFare = 100,
            confidence = ReadConfidence.FARE_ONLY,
            acceptButtonFound = true,
            isSwipeToAccept = false,
            autoAcceptEnabled = true,
            isDebugBuild = false,
            offerFingerprint = fp2,
            lastProcessedFingerprint = fp1
        )
        assertTrue(secondEval.isDuplicate)
        assertFalse(secondEval.shouldTap)
        assertEquals(OfferActionResult.NO_ACTION, secondEval.actionResult)
    }

    @Test
    fun `11 new genuine offer with the same fare can still be processed after offer disappears`() {
        val eval = AutoAcceptEvaluator.evaluate(
            fareRupees = 140,
            minFare = 100,
            confidence = ReadConfidence.FARE_ONLY,
            acceptButtonFound = true,
            isSwipeToAccept = false,
            autoAcceptEnabled = true,
            isDebugBuild = false,
            offerFingerprint = "fp-same-fare-new-offer",
            lastProcessedFingerprint = null
        )
        assertFalse(eval.isDuplicate)
        assertEquals(FareEligibility.ELIGIBLE, eval.eligibility)
        assertEquals(RideResultState.ACCEPT_ACTION_SENT, eval.resultState)
        assertTrue(eval.shouldTap)
        assertEquals(OfferActionResult.ACCEPT_ACTION_SENT, eval.actionResult)
    }

    @Test
    fun `12 DEBUG build never taps`() {
        val eval = AutoAcceptEvaluator.evaluate(
            fareRupees = 220,
            minFare = 100,
            confidence = ReadConfidence.FARE_ONLY,
            acceptButtonFound = true,
            isSwipeToAccept = false,
            autoAcceptEnabled = true,
            isDebugBuild = true,
            offerFingerprint = "fp-debug-safe",
            lastProcessedFingerprint = null
        )
        assertEquals(FareEligibility.ELIGIBLE, eval.eligibility)
        assertFalse(eval.shouldTap)
        assertEquals(OfferActionResult.WOULD_ACCEPT, eval.actionResult)
    }

    @Test
    fun `13 RELEASE build never taps when Auto Accept is OFF`() {
        val eval = AutoAcceptEvaluator.evaluate(
            fareRupees = 220,
            minFare = 100,
            confidence = ReadConfidence.FARE_ONLY,
            acceptButtonFound = true,
            isSwipeToAccept = false,
            autoAcceptEnabled = false,
            isDebugBuild = false,
            offerFingerprint = "fp-release-off",
            lastProcessedFingerprint = null
        )
        assertEquals(FareEligibility.ELIGIBLE, eval.eligibility)
        assertFalse(eval.shouldTap)
        assertEquals(OfferActionResult.NO_ACTION, eval.actionResult)
    }

    @Test
    fun `Ola validator accepts genuine offer and rejects On Duty idle screen`() {
        val idle = RideOfferValidators.validateAndParse(
            platform = GigPlatform.OLA,
            pkg = GigPlatform.OLA.packageName,
            lines = listOf("On Duty", "Searching for bookings", "₹500 wallet balance"),
            hasAcceptButton = false,
            swipe = false
        )
        assertFalse(idle.isGenuineOffer)
        assertNull(idle.parsedCard)

        val genuine = RideOfferValidators.validateAndParse(
            platform = GigPlatform.OLA,
            pkg = GigPlatform.OLA.packageName,
            lines = listOf("Ola Mini", "Pickup 1.5 km", "Drop: Secunderabad", "Rs. 135", "Accept"),
            hasAcceptButton = true,
            swipe = false
        )
        assertTrue(genuine.isGenuineOffer)
        assertEquals(135, genuine.parsedCard?.fareRupees)
    }

    @Test
    fun `excluded delivery apps Swiggy Zomato Blinkit are never treated as supported ride apps`() {
        val excluded = listOf("in.swiggy.deliveryapp", "com.application.zomato.partner", "com.grofers.partner")
        for (pkg in excluded) {
            assertFalse(pkg in RideOfferValidators.SUPPORTED_RIDE_PACKAGES)
            assertNull(GigPlatform.fromPackageName(pkg))
        }
    }

    @Test
    fun `Rapido parsing handles extra duty base fare and post-accept confirmation and expiry`() {
        val offer = RideOfferValidators.validateAndParse(
            platform = GigPlatform.RAPIDO,
            pkg = GigPlatform.RAPIDO.packageName,
            lines = listOf("ఆటో ఎక్స్ట్రా డ్యూటీ", "₹226 + ₹6", "0.8 km", "15.4 km", "అంగీకరించండి"),
            hasAcceptButton = true,
            swipe = false
        )
        assertTrue(offer.isGenuineOffer)
        assertEquals(226, offer.parsedCard?.fareRupees)

        assertEquals(
            PostAcceptOutcome.STILL_ON_OFFER,
            RideOfferValidators.detectPostAcceptOutcome(
                platform = GigPlatform.RAPIDO,
                pkg = GigPlatform.RAPIDO.packageName,
                lines = listOf("₹226 + ₹6", "0.8 km", "అంగీకరించండి"),
                hasAcceptButton = true,
                expectedFareRupees = 226
            )
        )
        assertEquals(
            PostAcceptOutcome.CONFIRMED,
            RideOfferValidators.detectPostAcceptOutcome(
                platform = GigPlatform.RAPIDO,
                pkg = GigPlatform.RAPIDO.packageName,
                lines = listOf("Navigate to pickup", "Enter OTP 4821", "Call Customer"),
                hasAcceptButton = false,
                expectedFareRupees = 226
            )
        )
        assertEquals(
            PostAcceptOutcome.EXPIRED,
            RideOfferValidators.detectPostAcceptOutcome(
                platform = GigPlatform.RAPIDO,
                pkg = GigPlatform.RAPIDO.packageName,
                lines = listOf("Order taken by another captain", "Searching for orders"),
                hasAcceptButton = false,
                expectedFareRupees = 226
            )
        )
    }

    @Test
    fun `Uber parsing handles UberGo surge upfront fare modal rejection and post-accept states`() {
        val offer = RideOfferValidators.validateAndParse(
            platform = GigPlatform.UBER,
            pkg = GigPlatform.UBER.packageName,
            lines = listOf("UberGo", "₹185 • Includes ₹20 surge", "4 mins (1.2 km) away", "15 mins (5.4 km)", "Tap to accept"),
            hasAcceptButton = true,
            swipe = false
        )
        assertTrue(offer.isGenuineOffer)
        assertEquals(185, offer.parsedCard?.fareRupees)

        val goOfflineModal = RideOfferValidators.validateAndParse(
            platform = GigPlatform.UBER,
            pkg = GigPlatform.UBER.packageName,
            lines = listOf("Go offline?", "You won't receive new requests", "Confirm", "₹450"),
            hasAcceptButton = true,
            swipe = false
        )
        assertFalse(goOfflineModal.isGenuineOffer)

        assertEquals(
            PostAcceptOutcome.CONFIRMED,
            RideOfferValidators.detectPostAcceptOutcome(
                platform = GigPlatform.UBER,
                pkg = GigPlatform.UBER.packageName,
                lines = listOf("Picking up Rahul", "4 mins away", "Navigate", "Waybill"),
                hasAcceptButton = false,
                expectedFareRupees = 185
            )
        )
        assertEquals(
            PostAcceptOutcome.EXPIRED,
            RideOfferValidators.detectPostAcceptOutcome(
                platform = GigPlatform.UBER,
                pkg = GigPlatform.UBER.packageName,
                lines = listOf("Request no longer available", "Finding trips"),
                hasAcceptButton = false,
                expectedFareRupees = 185
            )
        )
        assertEquals(
            PostAcceptOutcome.FAILED,
            RideOfferValidators.detectPostAcceptOutcome(
                platform = GigPlatform.UBER,
                pkg = GigPlatform.UBER.packageName,
                lines = listOf("Unable to accept trip", "Try again"),
                hasAcceptButton = false,
                expectedFareRupees = 185
            )
        )
    }

    @Test
    fun `Ola post-accept confirmation and expiry are detected distinctly`() {
        assertEquals(
            PostAcceptOutcome.CONFIRMED,
            RideOfferValidators.detectPostAcceptOutcome(
                platform = GigPlatform.OLA,
                pkg = GigPlatform.OLA.packageName,
                lines = listOf("Reach pickup in 5 mins", "Call customer", "Enter OTP"),
                hasAcceptButton = false,
                expectedFareRupees = 135
            )
        )
        assertEquals(
            PostAcceptOutcome.EXPIRED,
            RideOfferValidators.detectPostAcceptOutcome(
                platform = GigPlatform.OLA,
                pkg = GigPlatform.OLA.packageName,
                lines = listOf("On Duty", "Searching for bookings"),
                hasAcceptButton = false,
                expectedFareRupees = 135
            )
        )
    }
}
