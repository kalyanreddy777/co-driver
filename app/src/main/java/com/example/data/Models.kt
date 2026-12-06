package com.example.data

import androidx.room.Entity
import androidx.room.PrimaryKey

enum class AppLanguage(val code: String, val displayName: String) {
    ENGLISH("en", "English"),
    TELUGU("te", "తెలుగు")
}

enum class EngineMode {
    TURBO_AUTO_ACCEPT, // Primary Default: Smart Auto-Accept (180-240ms delay, inner 60% rect ±16px jitter, 4-9px micro-slide, 45-95ms stroke)
    SAFE_COPILOT       // Secondary Optional: Alert-Only Mode (Floating pill + Telugu voice alert only, zero auto-tap)
}

enum class VehiclePreset(
    val id: String,
    val emoji: String,
    val titleEn: String,
    val titleTe: String,
    val subtitleEn: String,
    val subtitleTe: String,
    val minPayout: Int,
    val minRatePerKm: Int,
    val maxPickupKm: Float,
    val defaultPlatforms: Set<String>
) {
    AUTO_DRIVER(
        id = "AUTO",
        emoji = "🛺",
        titleEn = "Auto Driver",
        titleTe = "ఆటో డ్రైవర్",
        subtitleEn = "₹100+ Fare • ₹15/km",
        subtitleTe = "₹100+ చార్జీ • ₹15/కి.మీ",
        minPayout = 100,
        minRatePerKm = 15,
        maxPickupKm = 1.5f,
        defaultPlatforms = setOf("uber", "ola", "rapido", "porter")
    ),
    BIKE_DELIVERY(
        id = "BIKE",
        emoji = "🛵",
        titleEn = "Bike / Delivery",
        titleTe = "బైక్ / డెలివరీ",
        subtitleEn = "₹50+ Fare • ₹10/km",
        subtitleTe = "₹50+ చార్జీ • ₹10/కి.మీ",
        minPayout = 50,
        minRatePerKm = 10,
        maxPickupKm = 1.0f,
        defaultPlatforms = setOf("rapido", "swiggy", "zomato", "blinkit", "zepto")
    ),
    CAB_PORTER(
        id = "CAB",
        emoji = "🚕",
        titleEn = "Cab / Porter",
        titleTe = "క్యాబ్ / పోర్టర్",
        subtitleEn = "₹180+ Fare • ₹18/km",
        subtitleTe = "₹180+ చార్జీ • ₹18/కి.మీ",
        minPayout = 180,
        minRatePerKm = 18,
        maxPickupKm = 2.0f,
        defaultPlatforms = setOf("uber", "ola", "porter")
    )
}

enum class GigPlatform(
    val id: String,
    val displayName: String,
    val teluguName: String,
    val packageName: String,
    val accentHex: Long,
    val category: String
) {
    // Ride Apps
    UBER("uber", "Uber", "ఉబర్", "com.ubercab.driver", 0xFFFFFFFF, "Ride"),
    OLA("ola", "Ola", "ఓలా", "com.olacabs.oladriver", 0xFFFFFFFF, "Ride"),
    RAPIDO("rapido", "Rapido", "రాపిడో", "com.rapido.rider", 0xFFFFFFFF, "Ride"),
    PORTER("porter", "Porter", "పోర్టర్", "com.theporter.android.driverpartner", 0xFFFFFFFF, "Ride"),

    // Delivery Apps
    SWIGGY("swiggy", "Swiggy", "స్విగ్గీ", "in.swiggy.deliveryapp", 0xFFFFFFFF, "Delivery"),
    ZOMATO("zomato", "Zomato", "జొమాటో", "com.application.zomato.partner", 0xFFFFFFFF, "Delivery"),
    BLINKIT("blinkit", "Blinkit", "బ్లింకిట్", "com.grofers.partner", 0xFFFFFFFF, "Delivery"),
    ZEPTO("zepto", "Zepto", "జెప్టో", "com.zeptoconsumer.rider", 0xFFFFFFFF, "Delivery");

    companion object {
        fun fromPackageName(pkg: String): GigPlatform? {
            return entries.firstOrNull { it.packageName.equals(pkg, ignoreCase = true) }
        }

        fun fromId(id: String): GigPlatform? {
            return entries.firstOrNull { it.id.equals(id, ignoreCase = true) }
        }
    }
}

enum class ZoneType {
    PREFERRED,
    BLOCKED
}

@Entity(tableName = "zone_tags")
data class ZoneTagEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val zoneType: String // "PREFERRED" or "BLOCKED"
)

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
    val statusCode: String, // "AUTO_ACCEPTED", "SAFE_ALERT_MATCH", "SKIPPED_LOW_RATE", "SKIPPED_LOW_PAYOUT", "SKIPPED_FAR_PICKUP", "SKIPPED_DEAD_ZONE"
    val fuelSavedRupees: Int,
    val timestampMillis: Long
)

data class ProfitRulesConfig(
    val minPayoutRupees: Int = 100,
    val minTrueRatePerKm: Int = 15,
    val maxPickupDistanceKm: Float = 1.5f,
    val dailyAutoAcceptLimit: Int = 25,
    val ttsVoiceEnabled: Boolean = true,
    val fakeUpiVerifierEnabled: Boolean = true
)

data class AntiBanShieldState(
    val todayAutoAcceptCount: Int = 0,
    val consecutiveSkipsCount: Int = 0,
    val isCooldownPaused: Boolean = false,
    val cooldownReason: String? = null,
    val activeTripPlatformId: String? = null, // Populated when "Auto-Pause Other Apps on Accept" triggers
    val lastHumanizedDelayMs: Long = 0L,
    val lastStrokeDurationMs: Long = 0L
)

data class UserProfileState(
    val phoneNumber: String = "+91 98480 32910",
    val isPhoneVerified: Boolean = true,
    val deviceId: String = "AP-VJA-9482-X1",
    val activePlanName: String = "3-Day Free Trial",
    val activePlanNameTelugu: String = "3 రోజులు ఫ్రీ పాస్",
    val subscriptionExpiryMillis: Long = System.currentTimeMillis() + 3L * 24L * 60L * 60L * 1000L,
    val referralCode: String = "AUTO-3291",
    val referralsCount: Int = 2,
    val bonusDaysEarned: Int = 6
)
