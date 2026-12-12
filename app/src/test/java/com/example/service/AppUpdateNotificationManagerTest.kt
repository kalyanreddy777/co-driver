package com.example.service

import android.Manifest
import android.app.Application
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class AppUpdateNotificationManagerTest {

    private lateinit var context: Context

    @Before
    fun setup() {
        context = ApplicationProvider.getApplicationContext()
    }

    @Test
    fun `notification channel for app updates is created with high importance`() {
        AppUpdateNotificationManager.ensureNotificationChannel(context)
        val nm = context.getSystemService(NotificationManager::class.java)
        val channel = nm.getNotificationChannel(AppUpdateNotificationManager.CHANNEL_ID_APP_UPDATES)
        assertNotNull(channel)
        assertEquals(NotificationManager.IMPORTANCE_HIGH, channel?.importance)
        assertEquals(AppUpdateNotificationManager.CHANNEL_NAME_APP_UPDATES, channel?.name?.toString())
    }

    @Test
    fun `FCM topic subscription subscribes when configured and skips safely when unconfigured`() {
        var subscribedTopic: String? = null
        val okConfigured = AppUpdateNotificationManager.syncTopicSubscriptionWith(
            isConfigured = { true },
            subscribe = { topic -> subscribedTopic = topic }
        )
        assertTrue(okConfigured)
        assertEquals(AppUpdateNotificationManager.TOPIC_ALL_USERS, subscribedTopic)

        var unconfiguredSubscribed = false
        val okUnconfigured = AppUpdateNotificationManager.syncTopicSubscriptionWith(
            isConfigured = { false },
            subscribe = { unconfiguredSubscribed = true }
        )
        assertFalse(okUnconfigured)
        assertFalse(unconfiguredSubscribed)
    }

    @Test
    fun `notification permission prompt checks Android 13+ grant state and once-per-prompt flag`() {
        val app = context as Application
        shadowOf(app).denyPermissions(Manifest.permission.POST_NOTIFICATIONS)
        assertTrue(AppUpdateNotificationManager.shouldRequestNotificationPermission(context, sdkInt = 33))
        assertFalse(AppUpdateNotificationManager.shouldRequestNotificationPermission(context, sdkInt = 32))

        AppUpdateNotificationManager.markNotificationPermissionPrompted(context)
        assertFalse(AppUpdateNotificationManager.shouldRequestNotificationPermission(context, sdkInt = 33))

        shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        assertFalse(AppUpdateNotificationManager.shouldRequestNotificationPermission(context, sdkInt = 33))
    }

    @Test
    fun `duplicate notifications for the same release version are prevented`() {
        assertFalse(
            AppUpdateNotificationManager.shouldNotifyForVersion(
                context = context,
                remoteVersion = "1.0.26",
                installedVersion = "1.0.26"
            )
        )
        assertTrue(
            AppUpdateNotificationManager.shouldNotifyForVersion(
                context = context,
                remoteVersion = "1.0.27",
                installedVersion = "1.0.26"
            )
        )

        val app = context as Application
        shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)

        val firstPosted = AppUpdateNotificationManager.handleIncomingUpdatePush(
            context = context,
            data = mapOf(
                AppUpdateNotificationManager.EXTRA_VERSION_NAME to "99.0.1",
                AppUpdateNotificationManager.EXTRA_RELEASE_TAG to "v99.0.1"
            ),
            remoteTitle = "New SIdeRIde Update Available!",
            remoteBody = "SIdeRIde v99.0.1 is now available. Update to enjoy the latest improvements."
        )
        assertTrue(firstPosted)

        val secondDuplicatePosted = AppUpdateNotificationManager.handleIncomingUpdatePush(
            context = context,
            data = mapOf(
                AppUpdateNotificationManager.EXTRA_VERSION_NAME to "99.0.1",
                AppUpdateNotificationManager.EXTRA_RELEASE_TAG to "v99.0.1"
            ),
            remoteTitle = "New SIdeRIde Update Available!",
            remoteBody = "SIdeRIde v99.0.1 is now available. Update to enjoy the latest improvements."
        )
        assertFalse(secondDuplicatePosted)

        val nm = context.getSystemService(NotificationManager::class.java)
        val posted = shadowOf(nm).allNotifications
        assertEquals(1, posted.size)
        assertEquals("New SIdeRIde Update Available!", posted.first().extras.getString("android.title"))
    }

    @Test
    fun `update notification tap intent parses background string extras and clears cleanly`() {
        val bgIntent = Intent().apply {
            putExtra(AppUpdateNotificationManager.EXTRA_OPEN_UPDATE, "true")
            putExtra(AppUpdateNotificationManager.EXTRA_VERSION_NAME, "1.0.27")
            putExtra(AppUpdateNotificationManager.EXTRA_RELEASE_TAG, "v1.0.27")
            putExtra(AppUpdateNotificationManager.EXTRA_RELEASE_URL, "https://github.com/kalyanreddy777/co-driver/releases/tag/v1.0.27")
        }
        val parsed = AppUpdateNotificationManager.parseUpdateIntent(bgIntent)
        assertNotNull(parsed)
        assertEquals("1.0.27", parsed?.versionName)
        assertEquals("v1.0.27", parsed?.releaseTag)

        AppUpdateNotificationManager.consumeUpdateExtras(bgIntent)
        assertNull(AppUpdateNotificationManager.parseUpdateIntent(bgIntent))

        val plainLauncherIntent = Intent(Intent.ACTION_MAIN)
        assertNull(AppUpdateNotificationManager.parseUpdateIntent(plainLauncherIntent))
    }

    @Test
    fun `semantic versionCode progression strictly increases across patch minor and major releases`() {
        fun computeCode(versionName: String): Int {
            val parts = versionName.split('.').map { it.toInt() }
            return parts[0] * 1_000_000 + parts[1] * 1_000 + parts[2]
        }
        val v25Legacy = 25
        val v26 = computeCode("1.0.26")
        val v27 = computeCode("1.0.27")
        val v1099 = computeCode("1.0.99")
        val v1100 = computeCode("1.1.0")
        val v2000 = computeCode("2.0.0")

        assertTrue(v26 > v25Legacy)
        assertTrue(v27 > v26)
        assertTrue(v1099 > v27)
        assertTrue(v1100 > v1099)
        assertTrue(v2000 > v1100)
    }
}
