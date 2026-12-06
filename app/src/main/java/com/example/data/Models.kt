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
    // Ride Apps
    UBER("uber", "Uber", "com.ubercab.driver", "Ride"),
    OLA("ola", "Ola", "com.olacabs.oladriver", "Ride"),
    RAPIDO("rapido", "Rapido", "com.rapido.rider", "Ride"),
    PORTER("porter", "Porter", "com.theporter.android.driverpartner", "Ride"),

    // Delivery Apps
    SWIGGY("swiggy", "Swiggy", "in.swiggy.deliveryapp", "Delivery"),
    ZOMATO("zomato", "Zomato", "com.application.zomato.partner", "Delivery"),
    BLINKIT("blinkit", "Blinkit", "com.grofers.partner", "Delivery"),
    ZEPTO("zepto", "Zepto", "com.zeptoconsumer.rider", "Delivery");

    companion object {
        fun fromPackageName(pkg: String): GigPlatform? {
            return entries.firstOrNull { it.packageName.equals(pkg, ignoreCase = true) }
        }

        fun fromId(id: String): GigPlatform? {
            return entries.firstOrNull { it.id.equals(id, ignoreCase = true) }
        }
    }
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
