package com.example.data

import androidx.room.Entity
import androidx.room.PrimaryKey

enum class EngineMode {
    TURBO_AUTO_ACCEPT,
    SAFE_COPILOT
}

enum class GigPlatform(
    val id: String,
    val displayName: String,
    val packageName: String,
    val category: String
) {
    // Explicitly supported ride-hailing platforms only (delivery apps such as Swiggy/Zomato/Blinkit excluded)
    UBER("uber", "Uber", "com.ubercab.driver", "Ride"),
    OLA("ola", "Ola", "com.olacabs.oladriver", "Ride"),
    RAPIDO("rapido", "Rapido", "com.rapido.rider", "Ride");

    companion object {
        val EXCLUDED_PLATFORM_PACKAGES: Set<String> = setOf(
            "in.swiggy.deliveryapp",
            "com.application.zomato.partner",
            "com.grofers.partner",
            "com.theporter.android.driverpartner",
            "com.zeptoconsumer.rider"
        )

        fun fromPackageName(pkg: String): GigPlatform? {
            val trimmed = pkg.trim()
            if (trimmed in EXCLUDED_PLATFORM_PACKAGES) return null
            return entries.firstOrNull { it.packageName.equals(trimmed, ignoreCase = true) }
        }

        fun fromId(id: String): GigPlatform? {
            return entries.firstOrNull { it.id.equals(id.trim(), ignoreCase = true) }
        }
    }
}

enum class RideResultState(val label: String) {
    BELOW_MINIMUM("Below Minimum"),
    ELIGIBLE("Eligible"),
    ACCEPT_ACTION_SENT("Accept Action Sent"),
    RIDE_CONFIRMED("Ride Confirmed"),
    ACCEPT_FAILED("Accept Failed"),
    OFFER_EXPIRED("Offer Expired")
}

@Entity(tableName = "ride_logs")
data class RideLogEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val platformId: String,
    val fareRupees: Int,
    val pickupKm: Float,
    val dropKm: Float,
    val trueRatePerKm: Float,
    val dropZoneName: String,
    val accepted: Boolean,
    val statusCode: String,
    val fuelSavedRupees: Int,
    val timestampMillis: Long
)

data class UserProfileState(
    val activePlanName: String = "No Active Pass",
    val subscriptionExpiryMillis: Long = 0L
)
