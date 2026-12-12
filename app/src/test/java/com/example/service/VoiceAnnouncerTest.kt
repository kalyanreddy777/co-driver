package com.example.service

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.data.RideLogEntity
import com.example.data.RideResultState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class VoiceAnnouncerTest {

    @Test
    fun `Telugu TTS announcer returns expected phrases and never announces eligible or failed as accepted`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val announcer = VoiceAnnouncer(context)
        try {
            val acceptedPhrase = announcer.announceRideDecision(
                log = RideLogEntity(
                    id = 1L,
                    platformId = "rapido",
                    fareRupees = 180,
                    pickupKm = 0f,
                    dropKm = 0f,
                    trueRatePerKm = 0f,
                    dropZoneName = "Madhapur",
                    accepted = true,
                    statusCode = "DIAGNOSTIC_ELIGIBLE",
                    fuelSavedRupees = 0,
                    timestampMillis = 1000L
                ),
                enabled = true
            )
            assertEquals("రూపాయలు 180, ఓకే చేశాను", acceptedPhrase)

            val skippedPhrase = announcer.announceRideDecision(
                log = RideLogEntity(
                    id = 2L,
                    platformId = "uber",
                    fareRupees = 75,
                    pickupKm = 0f,
                    dropKm = 0f,
                    trueRatePerKm = 0f,
                    dropZoneName = "Gachibowli",
                    accepted = false,
                    statusCode = "SKIPPED_LOW_PAYOUT",
                    fuelSavedRupees = 0,
                    timestampMillis = 2000L
                ),
                enabled = true
            )
            assertEquals("తక్కువ రేటు, స్కిప్", skippedPhrase)

            val eligibleOnlyPhrase = announcer.announceRideState(
                state = RideResultState.ELIGIBLE,
                fareRupees = 180,
                enabled = false
            )
            assertEquals("రూపాయలు 180, అర్హమైన రైడ్", eligibleOnlyPhrase)

            val sentPhrase = announcer.announceRideState(
                state = RideResultState.ACCEPT_ACTION_SENT,
                fareRupees = 180,
                enabled = false
            )
            val confirmedPhrase = announcer.announceRideState(
                state = RideResultState.RIDE_CONFIRMED,
                fareRupees = 180,
                enabled = false
            )
            val failedPhrase = announcer.announceRideState(
                state = RideResultState.ACCEPT_FAILED,
                fareRupees = 180,
                enabled = false
            )
            val expiredPhrase = announcer.announceRideState(
                state = RideResultState.OFFER_EXPIRED,
                fareRupees = 180,
                enabled = false
            )

            assertEquals("రూపాయలు 180, యాక్సెప్ట్ పంపించాను", sentPhrase)
            assertEquals("రూపాయలు 180, రైడ్ కన్ఫర్మ్ అయ్యింది", confirmedPhrase)
            assertEquals("యాక్సెప్ట్ ఫెయిల్ అయ్యింది", failedPhrase)
            assertEquals("ఆఫర్ ముగిసింది", expiredPhrase)
            assertNotEquals(confirmedPhrase, sentPhrase)
            assertNotEquals(confirmedPhrase, eligibleOnlyPhrase)
        } finally {
            announcer.shutdown()
        }
    }
}
