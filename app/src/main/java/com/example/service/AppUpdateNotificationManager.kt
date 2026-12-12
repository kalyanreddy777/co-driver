package com.example.service

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.util.Log
import androidx.core.app.ActivityCompat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import com.example.data.CoPilotRepository
import com.google.firebase.FirebaseApp
import com.google.firebase.messaging.FirebaseMessaging

data class UpdateNotificationPayload(
    val versionName: String,
    val releaseTag: String,
    val releaseUrl: String,
    val message: String
)

object AppUpdateNotificationManager {

    private const val TAG = "UpdateNotificationMgr"

    const val TOPIC_ALL_USERS = "sideride_all_users"
    const val CHANNEL_ID_APP_UPDATES = "sideride_app_updates"
    const val CHANNEL_NAME_APP_UPDATES = "App Updates"
    const val CHANNEL_DESC_APP_UPDATES = "Push alerts when a new SIdeRIde release is published"

    const val EXTRA_OPEN_UPDATE = "open_update"
    const val EXTRA_VERSION_NAME = "version_name"
    const val EXTRA_RELEASE_TAG = "release_tag"
    const val EXTRA_RELEASE_URL = "release_url"
    const val EXTRA_MESSAGE = "message"

    private const val UPDATE_NOTIFICATION_ID = 4201
    private const val KEY_LAST_NOTIFIED_VERSION = "fcm_last_notified_update_version"
    private const val KEY_PERMISSION_PROMPTED = "fcm_post_notifications_prompted"

    fun ensureNotificationChannel(context: Context) {
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        val existing = manager.getNotificationChannel(CHANNEL_ID_APP_UPDATES)
        if (existing != null) return

        val channel = NotificationChannel(
            CHANNEL_ID_APP_UPDATES,
            CHANNEL_NAME_APP_UPDATES,
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = CHANNEL_DESC_APP_UPDATES
            enableVibration(true)
        }
        manager.createNotificationChannel(channel)
    }

    fun isFirebaseConfigured(context: Context): Boolean {
        return try {
            if (FirebaseApp.getApps(context).isNotEmpty()) {
                true
            } else {
                FirebaseApp.initializeApp(context) != null
            }
        } catch (_: Exception) {
            false
        }
    }

    fun syncTopicSubscription(context: Context): Boolean {
        return syncTopicSubscriptionWith(
            isConfigured = { isFirebaseConfigured(context) },
            subscribe = { topic ->
                FirebaseMessaging.getInstance().subscribeToTopic(topic)
                    .addOnCompleteListener { task ->
                        if (task.isSuccessful) {
                            Log.i(TAG, "Subscribed to FCM topic: $topic")
                        } else {
                            Log.w(TAG, "FCM topic subscription failed: ${task.exception?.message}")
                        }
                    }
            }
        )
    }

    internal fun syncTopicSubscriptionWith(
        isConfigured: () -> Boolean,
        subscribe: (String) -> Unit
    ): Boolean {
        if (!isConfigured()) {
            Log.d(TAG, "Firebase not configured yet; skipping topic subscription.")
            return false
        }
        return try {
            subscribe(TOPIC_ALL_USERS)
            true
        } catch (e: Exception) {
            Log.w(TAG, "Unable to subscribe to $TOPIC_ALL_USERS: ${e.message}")
            false
        }
    }

    fun shouldRequestNotificationPermission(context: Context, sdkInt: Int = Build.VERSION.SDK_INT): Boolean {
        if (sdkInt < 33) return false
        val granted = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.POST_NOTIFICATIONS
        ) == PackageManager.PERMISSION_GRANTED
        if (granted) return false
        val prefs = context.applicationContext.getSharedPreferences(
            CoPilotRepository.PREFS_NAME,
            Context.MODE_PRIVATE
        )
        return !prefs.getBoolean(KEY_PERMISSION_PROMPTED, false)
    }

    fun markNotificationPermissionPrompted(context: Context) {
        context.applicationContext
            .getSharedPreferences(CoPilotRepository.PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_PERMISSION_PROMPTED, true)
            .apply()
    }

    fun shouldNotifyForVersion(
        context: Context,
        remoteVersion: String,
        installedVersion: String = AppUpdateManager.getInstalledVersionName(context)
    ): Boolean {
        val cleanedRemote = remoteVersion.trim().removePrefix("v").removePrefix("V")
        if (cleanedRemote.isBlank()) return false
        if (!AppUpdateManager.isNewerVersion(cleanedRemote, installedVersion)) return false

        val prefs = context.applicationContext.getSharedPreferences(
            CoPilotRepository.PREFS_NAME,
            Context.MODE_PRIVATE
        )
        val lastNotified = prefs.getString(KEY_LAST_NOTIFIED_VERSION, null).orEmpty()
        return !lastNotified.equals(cleanedRemote, ignoreCase = true)
    }

    fun recordVersionNotified(context: Context, remoteVersion: String) {
        val cleanedRemote = remoteVersion.trim().removePrefix("v").removePrefix("V")
        if (cleanedRemote.isBlank()) return
        context.applicationContext
            .getSharedPreferences(CoPilotRepository.PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_LAST_NOTIFIED_VERSION, cleanedRemote)
            .apply()
    }

    fun handleIncomingUpdatePush(
        context: Context,
        data: Map<String, String>,
        remoteTitle: String?,
        remoteBody: String?
    ): Boolean {
        val rawVersion = data[EXTRA_VERSION_NAME]
            ?.takeIf { it.isNotBlank() }
            ?: data[EXTRA_RELEASE_TAG].orEmpty()
        val cleanVersion = rawVersion.trim().removePrefix("v").removePrefix("V")
        if (!shouldNotifyForVersion(context, cleanVersion)) {
            return false
        }

        ensureNotificationChannel(context)
        if (Build.VERSION.SDK_INT >= 33 &&
            ActivityCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            return false
        }

        val tag = data[EXTRA_RELEASE_TAG]?.takeIf { it.isNotBlank() } ?: "v$cleanVersion"
        val title = remoteTitle?.takeIf { it.isNotBlank() } ?: "New SIdeRIde Update Available!"
        val body = remoteBody?.takeIf { it.isNotBlank() }
            ?: data[EXTRA_MESSAGE]?.takeIf { it.isNotBlank() }
            ?: "SIdeRIde $tag is now available. Update to enjoy the latest improvements."

        val launchIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(EXTRA_OPEN_UPDATE, true)
            putExtra(EXTRA_VERSION_NAME, cleanVersion)
            putExtra(EXTRA_RELEASE_TAG, tag)
            putExtra(EXTRA_RELEASE_URL, data[EXTRA_RELEASE_URL].orEmpty())
            putExtra(EXTRA_MESSAGE, body)
        }

        val pendingFlags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        val pendingIntent = PendingIntent.getActivity(
            context,
            UPDATE_NOTIFICATION_ID,
            launchIntent,
            pendingFlags
        )

        val notification = NotificationCompat.Builder(context, CHANNEL_ID_APP_UPDATES)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setContentIntent(pendingIntent)
            .build()

        NotificationManagerCompat.from(context)
            .notify("sideride_update_$cleanVersion", UPDATE_NOTIFICATION_ID, notification)
        recordVersionNotified(context, cleanVersion)
        return true
    }

    fun parseUpdateIntent(intent: Intent?): UpdateNotificationPayload? {
        if (intent == null) return null
        val extras = intent.extras ?: return null
        val rawOpenFlag = extras.get(EXTRA_OPEN_UPDATE)
        val openUpdate = when (rawOpenFlag) {
            is Boolean -> rawOpenFlag
            is String -> rawOpenFlag.equals("true", ignoreCase = true)
            else -> false
        }
        val versionName = extras.getString(EXTRA_VERSION_NAME).orEmpty().trim()
        val releaseTag = extras.getString(EXTRA_RELEASE_TAG).orEmpty().trim()
        val hasVersionMetadata = versionName.isNotBlank() || releaseTag.isNotBlank()
        if (!openUpdate && !hasVersionMetadata) return null

        val cleanVersion = (versionName.ifBlank { releaseTag }).removePrefix("v").removePrefix("V").trim()
        val cleanTag = releaseTag.ifBlank { if (cleanVersion.isNotBlank()) "v$cleanVersion" else "" }
        return UpdateNotificationPayload(
            versionName = cleanVersion,
            releaseTag = cleanTag,
            releaseUrl = extras.getString(EXTRA_RELEASE_URL).orEmpty().trim(),
            message = extras.getString(EXTRA_MESSAGE).orEmpty().trim()
        )
    }

    fun consumeUpdateExtras(intent: Intent?) {
        intent ?: return
        intent.removeExtra(EXTRA_OPEN_UPDATE)
        intent.removeExtra(EXTRA_VERSION_NAME)
        intent.removeExtra(EXTRA_RELEASE_TAG)
        intent.removeExtra(EXTRA_RELEASE_URL)
        intent.removeExtra(EXTRA_MESSAGE)
    }
}
