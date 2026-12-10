package com.example.service

import com.example.data.CoPilotRepository
import com.example.data.GigPlatform
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PaymentSafetyAndPolicyTest {

    @Test
    fun `unrelated application events are ignored`() {
        val unrelated = listOf(
            "com.whatsapp",
            "com.android.chrome",
            "com.android.settings",
            "com.android.systemui",
            "com.aistudio.gigcopilot.rvkxmp"
        )
        for (pkg in unrelated) {
            assertFalse(
                "Unrelated app $pkg must never verify as supported driver app",
                AccessibilitySafetyPolicy.isVerifiedSupportedDriverApp(
                    activeWindowPkg = pkg,
                    eventPkg = pkg,
                    selfPackage = "com.aistudio.gigcopilot.rvkxmp"
                )
            )
            assertNull(
                AccessibilitySafetyPolicy.resolveSafeActivePackage(
                    activeRootPkg = pkg,
                    eventPkg = pkg,
                    selfPackage = "com.aistudio.gigcopilot.rvkxmp"
                )
            )
        }
    }

    @Test
    fun `payment and banking app events never trigger ride scans or clicks`() {
        val paymentPackages = listOf(
            "com.google.android.apps.nbu.paisa.user",
            "com.phonepe.app",
            "net.one97.paytm",
            "in.org.npci.upiapp",
            "com.dreamplug.androidapp",
            "com.csam.icici.bank.imobile",
            "com.snapwork.hdfc",
            "com.example.customwallet"
        )
        for (paymentPkg in paymentPackages) {
            assertTrue(AccessibilitySafetyPolicy.isPaymentOrSensitivePackage(paymentPkg))
            assertNull(
                AccessibilitySafetyPolicy.resolveSafeActivePackage(
                    activeRootPkg = paymentPkg,
                    eventPkg = paymentPkg,
                    selfPackage = "com.aistudio.gigcopilot.rvkxmp"
                )
            )
            assertNull(
                "Cross-window payment event while driver app active must be blocked",
                AccessibilitySafetyPolicy.resolveSafeActivePackage(
                    activeRootPkg = GigPlatform.RAPIDO.packageName,
                    eventPkg = paymentPkg,
                    selfPackage = "com.aistudio.gigcopilot.rvkxmp"
                )
            )
            assertFalse(
                AccessibilitySafetyPolicy.canExecuteAcceptAction(
                    activeWindowPkg = paymentPkg,
                    nodePkg = paymentPkg,
                    engineRunning = true,
                    isDebugBuild = false,
                    autoAcceptEnabled = true
                )
            )
        }
    }

    @Test
    fun `unknown or mismatched foreground package blocks scanning and acceptance`() {
        assertNull(
            AccessibilitySafetyPolicy.resolveSafeActivePackage(
                activeRootPkg = null,
                eventPkg = GigPlatform.RAPIDO.packageName,
                selfPackage = "com.aistudio.gigcopilot.rvkxmp"
            )
        )
        assertNull(
            AccessibilitySafetyPolicy.resolveSafeActivePackage(
                activeRootPkg = "   ",
                eventPkg = GigPlatform.UBER.packageName,
                selfPackage = "com.aistudio.gigcopilot.rvkxmp"
            )
        )
        assertNull(
            AccessibilitySafetyPolicy.resolveSafeActivePackage(
                activeRootPkg = GigPlatform.RAPIDO.packageName,
                eventPkg = GigPlatform.UBER.packageName,
                selfPackage = "com.aistudio.gigcopilot.rvkxmp"
            )
        )
        assertFalse(
            AccessibilitySafetyPolicy.canExecuteAcceptAction(
                activeWindowPkg = "",
                nodePkg = GigPlatform.OLA.packageName,
                engineRunning = true,
                isDebugBuild = false,
                autoAcceptEnabled = true
            )
        )
        assertFalse(
            AccessibilitySafetyPolicy.canExecuteAcceptAction(
                activeWindowPkg = GigPlatform.RAPIDO.packageName,
                nodePkg = "com.google.android.apps.nbu.paisa.user",
                engineRunning = true,
                isDebugBuild = false,
                autoAcceptEnabled = true
            )
        )
    }

    @Test
    fun `supported driver apps verify strictly and DEBUG builds never perform actual acceptance`() {
        for (driverPkg in AccessibilitySafetyPolicy.SUPPORTED_DRIVER_PACKAGES) {
            assertEquals(
                driverPkg,
                AccessibilitySafetyPolicy.resolveSafeActivePackage(
                    activeRootPkg = driverPkg,
                    eventPkg = driverPkg,
                    selfPackage = "com.aistudio.gigcopilot.rvkxmp"
                )
            )
            assertFalse(
                "DEBUG build must never allow physical click execution",
                AccessibilitySafetyPolicy.canExecuteAcceptAction(
                    activeWindowPkg = driverPkg,
                    nodePkg = driverPkg,
                    engineRunning = true,
                    isDebugBuild = true,
                    autoAcceptEnabled = true
                )
            )
            assertTrue(
                AccessibilitySafetyPolicy.canExecuteAcceptAction(
                    activeWindowPkg = driverPkg,
                    nodePkg = driverPkg,
                    engineRunning = true,
                    isDebugBuild = false,
                    autoAcceptEnabled = true
                )
            )
        }
    }

    @Test
    fun `minimum fare evaluation and Telugu TTS phrasing remain unchanged`() {
        val below = AutoAcceptEvaluator.evaluate(
            fareRupees = 95,
            minFare = 100,
            confidence = ReadConfidence.FARE_ONLY,
            acceptButtonFound = true,
            isSwipeToAccept = false,
            autoAcceptEnabled = true,
            isDebugBuild = false,
            offerFingerprint = "fp-below",
            lastProcessedFingerprint = null
        )
        assertEquals(FareEligibility.BELOW_MINIMUM, below.eligibility)
        assertFalse(below.shouldTap)

        val above = AutoAcceptEvaluator.evaluate(
            fareRupees = 140,
            minFare = 100,
            confidence = ReadConfidence.FARE_ONLY,
            acceptButtonFound = true,
            isSwipeToAccept = false,
            autoAcceptEnabled = true,
            isDebugBuild = false,
            offerFingerprint = "fp-above",
            lastProcessedFingerprint = null
        )
        assertEquals(FareEligibility.ELIGIBLE, above.eligibility)
        assertTrue(above.shouldTap)

        assertEquals("రూపాయలు 140, ఓకే చేశాను", VoiceAnnouncer.formatRideAcceptedPhrase(140))
        assertEquals("తక్కువ రేటు, స్కిప్", VoiceAnnouncer.formatRideSkippedPhrase())
        assertEquals(1.18f, VoiceAnnouncer.SPEECH_RATE, 0.001f)
        assertEquals(0.95f, VoiceAnnouncer.MALE_VOICE_PITCH, 0.001f)
        assertTrue(CoPilotRepository.DEFAULT_AUTO_ACCEPT_ENABLED)
    }
}
