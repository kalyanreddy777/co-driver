package com.example.service

import android.util.Log
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage

class SideRideMessagingService : FirebaseMessagingService() {

    override fun onNewToken(token: String) {
        super.onNewToken(token)
        Log.d(TAG, "FCM token refreshed; re-syncing topic subscription.")
        AppUpdateNotificationManager.syncTopicSubscription(applicationContext)
    }

    override fun onMessageReceived(message: RemoteMessage) {
        super.onMessageReceived(message)
        AppUpdateNotificationManager.handleIncomingUpdatePush(
            context = applicationContext,
            data = message.data,
            remoteTitle = message.notification?.title,
            remoteBody = message.notification?.body
        )
    }

    companion object {
        private const val TAG = "SideRideMsgService"
    }
}
