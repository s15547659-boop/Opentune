package com.opentune.notifications

import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage
import com.opentune.data.SonixNotices

/**
 * Receives push notifications on FCM topic `sonix_all` and forwards them to [SonixNotices],
 * sharing channel `sonix_updates` and deduplication via `lastSeenNoticeId` with the RTDB fallback.
 */
class SonixMessagingService : FirebaseMessagingService() {
    override fun onMessageReceived(message: RemoteMessage) {
        val data = message.data
        val noticeId = data["id"]
            ?: data["noticeId"]
            ?: message.messageId
            ?: System.currentTimeMillis().toString()
        val title = message.notification?.title ?: data["title"] ?: "Sonix"
        val body = message.notification?.body ?: data["body"].orEmpty()
        val url = data["url"]
        SonixNotices.handleIncomingNotice(applicationContext, noticeId, title, body, url)
    }

    override fun onNewToken(token: String) {
        // Token refresh handled automatically for topic subscriptions (`sonix_all`).
    }
}
