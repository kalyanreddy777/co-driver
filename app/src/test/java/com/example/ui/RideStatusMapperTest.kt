package com.example.ui

import com.example.data.RideLogEntity
import com.example.ui.components.RideStatusKind
import com.example.ui.components.RideStatusMapper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Test

class RideStatusMapperTest {

    private fun sampleLog(accepted: Boolean, statusCode: String) = RideLogEntity(
        id = 1L,
        platformId = "rapido",
        fareRupees = 150,
        pickupKm = 0f,
        dropKm = 0f,
        trueRatePerKm = 0f,
        dropZoneName = "Madhapur",
        accepted = accepted,
        statusCode = statusCode,
        fuelSavedRupees = 0,
        timestampMillis = 1000L
    )

    @Test
    fun `maps all six required ride status labels accurately`() {
        assertEquals(
            "BELOW MINIMUM",
            RideStatusMapper.resolve(sampleLog(accepted = false, statusCode = "SKIPPED_LOW_PAYOUT")).kind.label
        )
        assertEquals(
            "WOULD ACCEPT",
            RideStatusMapper.resolve(sampleLog(accepted = false, statusCode = "DIAGNOSTIC_ELIGIBLE")).kind.label
        )
        assertEquals(
            "WOULD ACCEPT",
            RideStatusMapper.resolve(sampleLog(accepted = false, statusCode = "SAFE_ALERT_MATCH")).kind.label
        )
        assertEquals(
            "TAP ATTEMPTED",
            RideStatusMapper.resolve(sampleLog(accepted = false, statusCode = "TAP_ATTEMPTED")).kind.label
        )
        assertEquals(
            "ACCEPTED",
            RideStatusMapper.resolve(sampleLog(accepted = true, statusCode = "AUTO_ACCEPTED")).kind.label
        )
        assertEquals(
            "FAILED",
            RideStatusMapper.resolve(sampleLog(accepted = false, statusCode = "TAP_FAILED")).kind.label
        )
        assertEquals(
            "EXPIRED",
            RideStatusMapper.resolve(sampleLog(accepted = false, statusCode = "OFFER_EXPIRED")).kind.label
        )
    }

    @Test
    fun `eligible DEBUG ride is never shown as SKIPPED and tap attempt is not counted accepted`() {
        val debugEligible = sampleLog(accepted = false, statusCode = "DIAGNOSTIC_ELIGIBLE")
        val resolvedDebug = RideStatusMapper.resolve(debugEligible)
        assertNotEquals("SKIPPED", resolvedDebug.kind.label)
        assertEquals(RideStatusKind.WOULD_ACCEPT, resolvedDebug.kind)

        val tapAttempt = sampleLog(accepted = false, statusCode = "TAP_ATTEMPTED")
        assertFalse(tapAttempt.accepted)
        assertEquals(RideStatusKind.TAP_ATTEMPTED, RideStatusMapper.resolve(tapAttempt).kind)
    }
}
