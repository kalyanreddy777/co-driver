package com.example.service

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.data.RideLogEntity
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class VoiceAnnouncerTest {

    @Test
    fun `Telugu TTS announcer returns expected phrases for accepted and skipped rides`() {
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
        } finally {
            announcer.shutdown()
        }
    }
}
