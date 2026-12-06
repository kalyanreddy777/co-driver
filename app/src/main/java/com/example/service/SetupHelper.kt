package com.example.service

import android.app.Activity
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.core.app.NotificationManagerCompat

data class SetupState(
    val accessibilityOn: Boolean = false,
    val batteryUnrestricted: Boolean = false,
    val notificationsOn: Boolean = false,
    val needsRestrictedSettingsHint: Boolean = Build.VERSION.SDK_INT >= 33
)

object SetupHelper {

    fun read(ctx: Context): SetupState {
        val pm = ctx.getSystemService(PowerManager::class.java)
        return SetupState(
            accessibilityOn = isAccessibilityEnabled(ctx),
            batteryUnrestricted = pm?.isIgnoringBatteryOptimizations(ctx.packageName) == true,
            notificationsOn = NotificationManagerCompat.from(ctx).areNotificationsEnabled()
        )
    }

    fun isAccessibilityEnabled(ctx: Context): Boolean {
        val expected = ComponentName(ctx, RideAccessibilityService::class.java)
        val enabled = Settings.Secure.getString(
            ctx.contentResolver,
            Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
        ) ?: return false
        return enabled.split(':').any { ComponentName.unflattenFromString(it) == expected }
    }

    fun openAccessibilitySettings(a: Activity) =
        launch(a, Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))

    /** Android 13+: ⋮ menu here → "Allow restricted settings" before the accessibility toggle works. */
    fun openAppInfo(a: Activity) = launch(
        a,
        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${a.packageName}"))
    )

    fun openNotificationSettings(a: Activity) = launch(
        a,
        Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
            .putExtra(Settings.EXTRA_APP_PACKAGE, a.packageName)
    )

    /** Android 11+ "Pause app activity if unused" page. Must be OFF or the system can revoke permissions. */
    fun openUnusedAppSettings(a: Activity) {
        val i = Intent(Intent.ACTION_AUTO_REVOKE_PERMISSIONS).apply {
            data = Uri.fromParts("package", a.packageName, null)
        }
        if (!launch(a, i)) openAppInfo(a)
    }

    fun requestBatteryUnrestricted(a: Activity) {
        val direct = Intent(
            Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
            Uri.parse("package:${a.packageName}")
        )
        if (!launch(a, direct)) {
            if (!launch(a, Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))) {
                openAppInfo(a)
            }
        }
    }

    /** Opens the brand's Autostart / background-run screen. Falls back to App info. */
    fun openAutostart(a: Activity) {
        val maker = (Build.MANUFACTURER + " " + Build.BRAND).lowercase()
        val candidates: List<Pair<String, String>> = when {
            "xiaomi" in maker || "redmi" in maker || "poco" in maker -> listOf(
                "com.miui.securitycenter" to "com.miui.permcenter.autostart.AutoStartManagementActivity"
            )
            "oppo" in maker || "realme" in maker || "oneplus" in maker -> listOf(
                "com.coloros.safecenter" to "com.coloros.safecenter.permission.startup.StartupAppListActivity",
                "com.oppo.safe" to "com.oppo.safe.permission.startup.StartupAppListActivity",
                "com.oneplus.security" to "com.oneplus.security.chainlaunch.view.ChainLaunchAppListActivity"
            )
            "vivo" in maker || "iqoo" in maker -> listOf(
                "com.vivo.permissionmanager" to "com.vivo.permissionmanager.activity.BgStartUpManagerActivity",
                "com.iqoo.secure" to "com.iqoo.secure.ui.phoneoptimize.AddWhiteListActivity"
            )
            "huawei" in maker || "honor" in maker -> listOf(
                "com.huawei.systemmanager" to "com.huawei.systemmanager.startupmgr.ui.StartupNormalAppListActivity",
                "com.huawei.systemmanager" to "com.huawei.systemmanager.optimize.process.ProtectActivity"
            )
            "samsung" in maker -> listOf(
                "com.samsung.android.lool" to "com.samsung.android.sm.ui.battery.BatteryActivity"
            )
            "asus" in maker -> listOf(
                "com.asus.mobilemanager" to "com.asus.mobilemanager.powersaver.PowerSaverSettings"
            )
            "tecno" in maker || "infinix" in maker || "itel" in maker -> listOf(
                "com.transsion.phonemaster" to "com.cyin.himgr.autostart.AutoStartActivity"
            )
            "nokia" in maker || "hmd" in maker -> listOf(
                "com.evenwell.powersaving.g3" to "com.evenwell.powersaving.g3.exception.PowerSaverExceptionActivity"
            )
            else -> emptyList()
        }
        for ((pkg, cls) in candidates) {
            if (launch(a, Intent().setComponent(ComponentName(pkg, cls)))) return
        }
        openAppInfo(a)
    }

    // Package visibility on Android 11+ makes resolveActivity() unreliable for other apps, so just try it.
    private fun launch(a: Activity, intent: Intent): Boolean = try {
        a.startActivity(intent)
        true
    } catch (_: Exception) {
        false
    }
}
