package com.opentune.data

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.edit
import androidx.core.net.toUri
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.opentune.data.DebugLog as Log
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import okhttp3.Request

/**
 * Push notice receiver & RTDB fallback (`/sonix_notices/activeId` + `/sonix_notices/items`).
 *
 * Uses notification channel [CHANNEL_ID] (`sonix_updates`), FCM topic [FCM_TOPIC] (`sonix_all`),
 * and strict deduplication via [KEY_LAST_SEEN_ID] (`lastSeenNoticeId`).
 */
object SonixNotices {
    private const val TAG = "SonixNotices"

    const val CHANNEL_ID = "sonix_updates"
    const val CHANNEL_NAME = "Sonix Updates & Notices"
    const val FCM_TOPIC = "sonix_all"
    const val RTDB_NOTICES_URL = "https://sonix-862d8-default-rtdb.firebaseio.com/sonix_notices.json"

    private const val PREFS = "sonix_notices"
    private const val KEY_LAST_SEEN_ID = "lastSeenNoticeId"
    private const val WORK_NAME = "sonix-notices-poll"

    fun init(context: Context) {
        ensureChannel(context)
    }

    fun ensureChannel(context: Context) {
        val nm = context.getSystemService(NotificationManager::class.java) ?: return
        if (nm.getNotificationChannel(CHANNEL_ID) == null) {
            val channel = NotificationChannel(CHANNEL_ID, CHANNEL_NAME, NotificationManager.IMPORTANCE_HIGH).apply {
                description = "Updates and announcements from Sonix"
            }
            nm.createNotificationChannel(channel)
        }
    }

    /** Schedule periodic fallback polling for `/sonix_notices/activeId` (every 6 hours). */
    fun schedule(context: Context) {
        val wm = runCatching { WorkManager.getInstance(context) }.getOrNull() ?: return
        val req = PeriodicWorkRequestBuilder<PollWorker>(6, TimeUnit.HOURS)
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .setInitialDelay(15, TimeUnit.MINUTES)
            .build()
        wm.enqueueUniquePeriodicWork(WORK_NAME, ExistingPeriodicWorkPolicy.KEEP, req)
    }

    /** Check Firebase RTDB `/sonix_notices` once and show a notification if `activeId` is new. */
    suspend fun checkFallback(context: Context) = withContext(Dispatchers.IO) {
        runCatching {
            Http.client.newCall(Request.Builder().url(RTDB_NOTICES_URL).build()).execute().use { resp ->
                if (!resp.isSuccessful) return@use
                val raw = resp.body?.string()?.trim().orEmpty()
                if (raw.isEmpty() || raw == "null") return@use
                val root = Json.parseToJsonElement(raw).jsonObject
                val activeId = root.str("activeId")?.takeIf { it.isNotBlank() } ?: return@use
                val items = root["items"] as? JsonObject ?: return@use
                val item = items[activeId] as? JsonObject ?: return@use
                val title = item.str("title")?.takeIf { it.isNotBlank() } ?: "Sonix"
                val body = item.str("body").orEmpty()
                val url = item.str("url")?.takeIf { it.isNotBlank() }
                handleIncomingNotice(context, activeId, title, body, url)
            }
        }.onFailure {
            Log.w(TAG, "RTDB notice poll failed: ${it.message}")
        }
    }

    /** Shared entry point for both FCM messages and RTDB fallback, deduplicated via `lastSeenNoticeId`. */
    fun handleIncomingNotice(
        context: Context,
        noticeId: String,
        title: String,
        body: String,
        url: String? = null,
    ) {
        if (noticeId.isBlank()) return
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val lastSeen = prefs.getString(KEY_LAST_SEEN_ID, null)
        if (lastSeen == noticeId) return

        prefs.edit { putString(KEY_LAST_SEEN_ID, noticeId) }
        ensureChannel(context)
        if (!com.opentune.data.releases.NewReleases.canNotify(context)) return

        val clickIntent = if (!url.isNullOrBlank()) {
            Intent(Intent.ACTION_VIEW, url.toUri()).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        } else {
            AppHooks.openApp(context)
        }
        val pi = PendingIntent.getActivity(
            context,
            noticeId.hashCode(),
            clickIntent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(com.opentune.core.R.drawable.ic_stat_opentune)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setContentIntent(pi)
            .build()

        try {
            NotificationManagerCompat.from(context).notify(noticeId.hashCode(), notification)
        } catch (e: SecurityException) {
            Log.w(TAG, "POST_NOTIFICATIONS not granted", e)
        }
    }

    class PollWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
        override suspend fun doWork(): Result {
            checkFallback(applicationContext)
            return Result.success()
        }
    }

    private fun JsonObject.str(key: String): String? =
        (this[key] as? JsonPrimitive)?.takeIf { it.isString }?.contentOrNull
}
