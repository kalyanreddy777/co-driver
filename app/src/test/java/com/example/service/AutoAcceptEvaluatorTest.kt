package com.example.service

import com.example.data.GigPlatform
import com.example.data.RideResultState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AutoAcceptEvaluatorTest {

    @Test
    fun `1 fare below min fare takes no action`() {
        val result = AutoAcceptEvaluator.evaluate(
            fareRupees = 99,
            minFare = 100,
            confidence = ReadConfidence.FARE_ONLY,
            acceptButtonFound = true,
            isSwipeToAccept = false,
            autoAcceptEnabled = true,
            isDebugBuild = false,
            offerFingerprint = "fp1",
            lastProcessedFingerprint = null
        )
        assertEquals(FareEligibility.BELOW_MINIMUM, result.eligibility)
        assertFalse(result.shouldTap)
        assertEquals(OfferActionResult.NO_ACTION, result.actionResult)
        assertEquals("Below minimum fare — No action taken.", result.reason)
    }

    @Test
    fun `2 fare equal to min fare is eligible and taps in release when enabled`() {
        val result = AutoAcceptEvaluator.evaluate(
            fareRupees = 100,
            minFare = 100,
            confidence = ReadConfidence.FARE_ONLY,
            acceptButtonFound = true,
            isSwipeToAccept = false,
            autoAcceptEnabled = true,
            isDebugBuild = false,
            offerFingerprint = "fp2",
            lastProcessedFingerprint = null
        )
        assertEquals(FareEligibility.ELIGIBLE, result.eligibility)
        assertEquals(RideResultState.ACCEPT_ACTION_SENT, result.resultState)
        assertTrue(result.shouldTap)
        assertEquals(OfferActionResult.ACCEPT_ACTION_SENT, result.actionResult)
    }

    @Test
    fun `3 fare above min fare is eligible and taps in release when enabled`() {
        val result = AutoAcceptEvaluator.evaluate(
            fareRupees = 200,
            minFare = 100,
            confidence = ReadConfidence.FARE_ONLY,
            acceptButtonFound = true,
            isSwipeToAccept = false,
            autoAcceptEnabled = true,
            isDebugBuild = false,
            offerFingerprint = "fp3",
            lastProcessedFingerprint = null
        )
        assertEquals(FareEligibility.ELIGIBLE, result.eligibility)
        assertEquals(RideResultState.ACCEPT_ACTION_SENT, result.resultState)
        assertTrue(result.shouldTap)
        assertEquals(OfferActionResult.ACCEPT_ACTION_SENT, result.actionResult)
    }

    @Test
    fun `4 unreadable fare takes no action`() {
        val result = AutoAcceptEvaluator.evaluate(
            fareRupees = null,
            minFare = 100,
            confidence = ReadConfidence.UNREADABLE,
            acceptButtonFound = true,
            isSwipeToAccept = false,
            autoAcceptEnabled = true,
            isDebugBuild = false,
            offerFingerprint = "fp4",
            lastProcessedFingerprint = null
        )
        assertEquals(FareEligibility.UNREADABLE, result.eligibility)
        assertFalse(result.shouldTap)
        assertEquals(OfferActionResult.NO_ACTION, result.actionResult)
    }

    @Test
    fun `5 missing accept button takes no action`() {
        val result = AutoAcceptEvaluator.evaluate(
            fareRupees = 150,
            minFare = 100,
            confidence = ReadConfidence.FARE_ONLY,
            acceptButtonFound = false,
            isSwipeToAccept = false,
            autoAcceptEnabled = true,
            isDebugBuild = false,
            offerFingerprint = "fp5",
            lastProcessedFingerprint = null
        )
        assertEquals(FareEligibility.ELIGIBLE, result.eligibility)
        assertFalse(result.shouldTap)
        assertEquals(OfferActionResult.NO_ACTION, result.actionResult)
    }

    @Test
    fun `6 duplicate fingerprint prevents repeated taps and disappearing offer allows identical fare later`() {
        val lines1 = listOf("₹120", "Drop: Madhapur", "Accept", "14s")
        val lines2SameOfferTimerTick = listOf("₹120", "Drop: Madhapur", "Accept", "13s")
        val fp1 = AutoAcceptEvaluator.buildOfferFingerprint(
            packageName = "com.rapido.rider",
            fareRupees = 120,
            dropText = "Madhapur",
            acceptLabel = "Accept",
            lines = lines1
        )
        val fp2 = AutoAcceptEvaluator.buildOfferFingerprint(
            packageName = "com.rapido.rider",
            fareRupees = 120,
            dropText = "Madhapur",
            acceptLabel = "Accept",
            lines = lines2SameOfferTimerTick
        )
        assertEquals(fp1, fp2)

        val duplicateResult = AutoAcceptEvaluator.evaluate(
            fareRupees = 120,
            minFare = 100,
            confidence = ReadConfidence.FARE_ONLY,
            acceptButtonFound = true,
            isSwipeToAccept = false,
            autoAcceptEnabled = true,
            isDebugBuild = false,
            offerFingerprint = fp2,
            lastProcessedFingerprint = fp1
        )
        assertTrue(duplicateResult.isDuplicate)
        assertFalse(duplicateResult.shouldTap)

        // When previous offer disappears, lastProcessedFingerprint resets to null.
        val newOfferResult = AutoAcceptEvaluator.evaluate(
            fareRupees = 120,
            minFare = 100,
            confidence = ReadConfidence.FARE_ONLY,
            acceptButtonFound = true,
            isSwipeToAccept = false,
            autoAcceptEnabled = true,
            isDebugBuild = false,
            offerFingerprint = fp1,
            lastProcessedFingerprint = null
        )
        assertFalse(newOfferResult.isDuplicate)
        assertTrue(newOfferResult.shouldTap)
    }

    @Test
    fun `7 auto accept OFF in release build never physically taps`() {
        val result = AutoAcceptEvaluator.evaluate(
            fareRupees = 160,
            minFare = 100,
            confidence = ReadConfidence.FARE_ONLY,
            acceptButtonFound = true,
            isSwipeToAccept = false,
            autoAcceptEnabled = false,
            isDebugBuild = false,
            offerFingerprint = "fp7",
            lastProcessedFingerprint = null
        )
        assertEquals(FareEligibility.ELIGIBLE, result.eligibility)
        assertFalse(result.shouldTap)
        assertEquals(OfferActionResult.NO_ACTION, result.actionResult)
    }

    @Test
    fun `8 debug build reports would accept and never taps`() {
        val result = AutoAcceptEvaluator.evaluate(
            fareRupees = 160,
            minFare = 100,
            confidence = ReadConfidence.FARE_ONLY,
            acceptButtonFound = true,
            isSwipeToAccept = false,
            autoAcceptEnabled = true,
            isDebugBuild = true,
            offerFingerprint = "fp8",
            lastProcessedFingerprint = null
        )
        assertEquals(FareEligibility.ELIGIBLE, result.eligibility)
        assertFalse(result.shouldTap)
        assertEquals(OfferActionResult.WOULD_ACCEPT, result.actionResult)
    }

    @Test
    fun `parser supports telugu and english accept labels including countdown suffixes`() {
        assertTrue(RideCardParser.isAcceptLabel("  Accept  "))
        assertTrue(RideCardParser.isAcceptLabel("ACCEPT RIDE"))
        assertTrue(RideCardParser.isAcceptLabel("Tap to accept"))
        assertTrue(RideCardParser.isAcceptLabel("Accept (14s)"))
        assertTrue(RideCardParser.isAcceptLabel("Accept Trip • 12s"))
        assertTrue(RideCardParser.isAcceptLabel("Confirm"))
        assertTrue(RideCardParser.isAcceptLabel("  అంగీకరించండి  "))
        assertTrue(RideCardParser.isAcceptLabel("ట్రిప్ అంగీకరించండి"))
        assertFalse(RideCardParser.isAcceptLabel("Terms accepted"))
        assertFalse(RideCardParser.isAcceptLabel("Accepts cash"))
        assertFalse(RideCardParser.isAcceptLabel("Auto-accept active"))
        assertFalse(RideCardParser.isAcceptLabel("Decline"))

        val fp1 = AutoAcceptEvaluator.buildOfferFingerprint(
            packageName = GigPlatform.OLA.packageName,
            fareRupees = 140,
            dropText = "Gachibowli",
            acceptLabel = "Accept (14s)",
            lines = listOf("Ola Mini", "₹140", "Accept (14s)", "Drop: Gachibowli")
        )
        val fp2 = AutoAcceptEvaluator.buildOfferFingerprint(
            packageName = GigPlatform.OLA.packageName,
            fareRupees = 140,
            dropText = "Gachibowli",
            acceptLabel = "Accept (13s)",
            lines = listOf("Ola Mini", "₹140", "Accept (13s)", "Drop: Gachibowli")
        )
        assertEquals(fp1, fp2)

        val parsed = RideCardParser.parse(
            platform = GigPlatform.RAPIDO,
            pkg = GigPlatform.RAPIDO.packageName,
            lines = listOf("Wallet ₹500", "₹125", "అంగీకరించండి"),
            swipe = false
        )
        assertNotNull(parsed)
        assertEquals(125, parsed?.fareRupees)
    }
}
