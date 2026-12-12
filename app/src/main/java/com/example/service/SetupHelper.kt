package com.example.service

import android.app.Activity
import android.app.ActivityManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.core.app.NotificationManagerCompat
import com.example.data.CoPilotRepository

enum class BackgroundRunStatus {
    ENABLED,
    RESTRICTED,
    UNVERIFIABLE
}

enum class UnusedAppStatus {
    EXEMPTED,
    PAUSED_IF_UNUSED,
    UNVERIFIABLE
}

data class SetupState(
    val accessibilityOn: Boolean = false,
    val batteryUnrestricted: Boolean = false,
    val notificationsOn: Boolean = false,
    val backgroundRunStatus: BackgroundRunStatus = BackgroundRunStatus.UNVERIFIABLE,
    val autostartScreenOpened: Boolean = false,
    val autostartManuallyConfirmed: Boolean = false,
    val unusedAppStatus: UnusedAppStatus = UnusedAppStatus.UNVERIFIABLE,
    val unusedAppPermissionExempted: Boolean = false,
    val needsRestrictedSettingsHint: Boolean = Build.VERSION.SDK_INT >= 33
)

object SetupHelper {

    fun read(ctx: Context): SetupState {
        val pm = ctx.getSystemService(PowerManager::class.java)
        val batteryOk = pm?.isIgnoringBatteryOptimizations(ctx.packageName) == true
        val bgStatus = checkBackgroundRunStatus(ctx, batteryOk)
        val prefs = ctx.applicationContext.getSharedPreferences(
            CoPilotRepository.PREFS_NAME,
            Context.MODE_PRIVATE
        )
        val opened = prefs.getBoolean(CoPilotRepository.KEY_AUTOSTART_SCREEN_OPENED, false)
        var manualConfirmed = prefs.getBoolean(CoPilotRepository.KEY_AUTOSTART_MANUALLY_CONFIRMED, false)
        if (bgStatus == BackgroundRunStatus.RESTRICTED && manualConfirmed) {
            manualConfirmed = false
            prefs.edit().putBoolean(CoPilotRepository.KEY_AUTOSTART_MANUALLY_CONFIRMED, false).apply()
        }
        val unusedStatus = checkUnusedAppStatus(ctx)
        return buildSetupState(
            accessibilityOn = isAccessibilityEnabled(ctx),
            batteryUnrestricted = batteryOk,
            notificationsOn = NotificationManagerCompat.from(ctx).areNotificationsEnabled(),
            backgroundRunStatus = bgStatus,
            autostartScreenOpened = opened,
            manualAutostartConfirmed = manualConfirmed,
            unusedAppStatus = unusedStatus
        )
    }

    internal fun buildSetupState(
        accessibilityOn: Boolean,
        batteryUnrestricted: Boolean,
        notificationsOn: Boolean,
        backgroundRunStatus: BackgroundRunStatus,
        autostartScreenOpened: Boolean,
        manualAutostartConfirmed: Boolean,
        unusedAppStatus: UnusedAppStatus,
        needsRestrictedSettingsHint: Boolean = Build.VERSION.SDK_INT >= 33
    ): SetupState {
        return SetupState(
            accessibilityOn = accessibilityOn,
            batteryUnrestricted = batteryUnrestricted,
            notificationsOn = notificationsOn,
            backgroundRunStatus = backgroundRunStatus,
            autostartScreenOpened = autostartScreenOpened,
            autostartManuallyConfirmed = backgroundRunStatus == BackgroundRunStatus.UNVERIFIABLE &&
                manualAutostartConfirmed,
            unusedAppStatus = unusedAppStatus,
            unusedAppPermissionExempted = unusedAppStatus == UnusedAppStatus.EXEMPTED,
            needsRestrictedSettingsHint = needsRestrictedSettingsHint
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

    fun checkBackgroundRunStatus(ctx: Context, batteryUnrestricted: Boolean): BackgroundRunStatus {
        val am = ctx.getSystemService(ActivityManager::class.java)
        val isRestricted = try {
            am?.isBackgroundRestricted == true
        } catch (_: Exception) {
            false
        }
        return evaluateBackgroundRunStatus(
            isBackgroundRestricted = isRestricted,
            hasOemAutostartList = oemAutostartCandidates().isNotEmpty(),
            batteryUnrestricted = batteryUnrestricted
        )
    }

    internal fun evaluateBackgroundRunStatus(
        isBackgroundRestricted: Boolean,
        hasOemAutostartList: Boolean,
        batteryUnrestricted: Boolean
    ): BackgroundRunStatus {
        if (isBackgroundRestricted) return BackgroundRunStatus.RESTRICTED
        return if (!hasOemAutostartList) {
            if (batteryUnrestricted) BackgroundRunStatus.ENABLED else BackgroundRunStatus.RESTRICTED
        } else {
            BackgroundRunStatus.UNVERIFIABLE
        }
    }

    fun checkUnusedAppStatus(ctx: Context): UnusedAppStatus {
        return evaluateUnusedAppStatus(
            sdkInt = Build.VERSION.SDK_INT,
            readAutoRevokeWhitelisted = { ctx.packageManager.isAutoRevokeWhitelisted }
        )
    }

    internal fun evaluateUnusedAppStatus(
        sdkInt: Int,
        readAutoRevokeWhitelisted: () -> Boolean
    ): UnusedAppStatus {
        if (sdkInt < Build.VERSION_CODES.R) {
            return UnusedAppStatus.UNVERIFIABLE
        }
        return try {
            if (readAutoRevokeWhitelisted()) {
                UnusedAppStatus.EXEMPTED
            } else {
                UnusedAppStatus.PAUSED_IF_UNUSED
            }
        } catch (_: Exception) {
            UnusedAppStatus.UNVERIFIABLE
        }
    }

    fun setAutostartManualConfirmation(ctx: Context, confirmed: Boolean) {
        val prefs = ctx.applicationContext.getSharedPreferences(
            CoPilotRepository.PREFS_NAME,
            Context.MODE_PRIVATE
        )
        val pm = ctx.getSystemService(PowerManager::class.java)
        val batteryOk = pm?.isIgnoringBatteryOptimizations(ctx.packageName) == true
        val bgStatus = checkBackgroundRunStatus(ctx, batteryOk)
        val allowed = confirmed && bgStatus != BackgroundRunStatus.RESTRICTED
        prefs.edit().putBoolean(CoPilotRepository.KEY_AUTOSTART_MANUALLY_CONFIRMED, allowed).apply()
    }

    private fun markAutostartOpened(ctx: Context) {
        ctx.applicationContext
            .getSharedPreferences(CoPilotRepository.PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(CoPilotRepository.KEY_AUTOSTART_SCREEN_OPENED, true)
            .apply()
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
        markAutostartOpened(a)
        for ((pkg, cls) in oemAutostartCandidates()) {
            if (launch(a, Intent().setComponent(ComponentName(pkg, cls)))) return
        }
        openAppInfo(a)
    }

    private fun oemAutostartCandidates(): List<Pair<String, String>> {
        val maker = (Build.MANUFACTURER + " " + Build.BRAND).lowercase()
        return when {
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
    }

    // Package visibility on Android 11+ makes resolveActivity() unreliable for other apps, so just try it.
    private fun launch(a: Activity, intent: Intent): Boolean = try {
        a.startActivity(intent)
        true
    } catch (_: Exception) {
        false
    }
}
