package com.opentune.data

import android.app.DownloadManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.Settings
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.core.content.edit
import androidx.core.net.toUri
import com.opentune.core.BuildConfig
import com.opentune.data.DebugLog as Log
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import okhttp3.Request

/**
 * Sonix V2 update checker and installer.
 *
 * Checks sources in strict order:
 * 1. Firebase RTDB `/sonix_app_update` (`sonix-862d8`)
 * 2. Fallback: `https://sonixapp.web.app/version.json`
 * 3. Fallback: GitHub Releases `s15547659-boop/Opentune`
 *
 * Supports compact Home card -> Later -> persistent Settings card (under Search settings).
 * Mandatory updates hide the Later button and stay visible until updated.
 */
object SonixUpdate {
    private const val TAG = "SonixUpdate"

    const val RTDB_UPDATE_URL = "https://sonix-862d8-default-rtdb.firebaseio.com/sonix_app_update.json"
    const val WEB_VERSION_URL = "https://sonixapp.web.app/version.json"
    const val GITHUB_LATEST_URL = "https://api.github.com/repos/s15547659-boop/Opentune/releases/latest"
    const val GITHUB_RELEASES_PAGE = "https://github.com/s15547659-boop/Opentune/releases"
    const val DEVELOPER_EMAIL = "shanmusic816@gmail.com"
    const val MAILTO_URL = "mailto:$DEVELOPER_EMAIL"

    private const val PREFS = "sonix_updates"
    private const val KEY_CACHED_JSON = "cached_release_json"
    private const val KEY_DISMISSED_CODE = "dismissed_version_code"
    private const val KEY_CHECKED_AT = "checked_at"
    private const val KEY_ACTIVE_DOWNLOAD_ID = "active_download_id"
    private const val MIN_CHECK_GAP_MS = 10L * 60 * 1000 // 10 min

    data class SonixRelease(
        val versionName: String,
        val versionCode: Int,
        val apkUrl: String,
        val sha256: String = "",
        val releaseNotes: String = "",
        val mandatory: Boolean = false,
        val publishedAt: Long = 0L,
        val source: String = "firebase",
    ) {
        val isNewerThanCurrent: Boolean get() = versionCode > BuildConfig.VERSION_CODE
    }

    sealed interface CheckResult {
        data class Available(val release: SonixRelease) : CheckResult
        data object UpToDate : CheckResult
        data class Failed(val reason: String) : CheckResult
    }

    private val _latest = MutableStateFlow<SonixRelease?>(null)
    /** Available update whose versionCode > BuildConfig.VERSION_CODE, or null if up to date. */
    val latest: StateFlow<SonixRelease?> = _latest.asStateFlow()

    private val _dismissedFromHome = MutableStateFlow(false)
    /** True after the user taps Later on Home (only possible when mandatory == false). */
    val dismissedFromHome: StateFlow<Boolean> = _dismissedFromHome.asStateFlow()

    private val _downloading = MutableStateFlow(false)
    val downloading: StateFlow<Boolean> = _downloading.asStateFlow()

    private val _statusMessage = MutableStateFlow<String?>(null)
    val statusMessage: StateFlow<String?> = _statusMessage.asStateFlow()

    private var downloadReceiverRegistered = false
    private var appContext: Context? = null

    fun init(context: Context) {
        appContext = context.applicationContext
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val cached = prefs.getString(KEY_CACHED_JSON, null)?.let { runCatching { parseJson(it, "cache") }.getOrNull() }
        if (cached != null && cached.isNewerThanCurrent) {
            _latest.value = cached
            val dismissedCode = prefs.getInt(KEY_DISMISSED_CODE, -1)
            _dismissedFromHome.value = !cached.mandatory && dismissedCode == cached.versionCode
        } else {
            prefs.edit { remove(KEY_CACHED_JSON) }
            _latest.value = null
            _dismissedFromHome.value = false
        }
    }

    /** Dismiss the compact Home card (keeps it persisted under Search settings in Settings). */
    fun dismissFromHome(context: Context, versionCode: Int) {
        val current = _latest.value ?: return
        if (current.mandatory) return
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit {
            putInt(KEY_DISMISSED_CODE, versionCode)
        }
        _dismissedFromHome.value = true
    }

    /** Automatic check on launch (rate-limited to avoid unnecessary calls on rapid resume). */
    suspend fun checkIfDue(context: Context, force: Boolean = false): CheckResult {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val now = System.currentTimeMillis()
        if (!force && now - prefs.getLong(KEY_CHECKED_AT, 0L) < MIN_CHECK_GAP_MS) {
            val cached = _latest.value
            return if (cached != null && cached.isNewerThanCurrent) CheckResult.Available(cached) else CheckResult.UpToDate
        }
        return checkNow(context)
    }

    /** Manual or forced check against Firebase RTDB -> web version.json -> GitHub Releases. */
    suspend fun checkNow(context: Context): CheckResult = withContext(Dispatchers.IO) {
        var lastError = "No connection"
        val sources = listOf(
            RTDB_UPDATE_URL to "firebase",
            WEB_VERSION_URL to "web",
            GITHUB_LATEST_URL to "github",
        )
        for ((url, source) in sources) {
            val attempt = runCatching {
                val req = Request.Builder().url(url).apply {
                    if (source == "github") header("Accept", "application/vnd.github+json")
                }.build()
                Http.client.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) {
                        if (source == "github" && resp.code == 404) return@use null
                        throw IllegalStateException("$source HTTP ${resp.code}")
                    }
                    val body = resp.body?.string()?.trim().orEmpty()
                    if (body.isEmpty() || body == "null") return@use null
                    if (source == "github") parseGitHubRelease(body) else parseJson(body, source)
                }
            }
            attempt.onFailure {
                lastError = it.message ?: "Request failed"
                Log.w(TAG, "Update check failed for $source: $lastError")
            }
            if (attempt.isSuccess) {
                val release = attempt.getOrNull()
                val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                prefs.edit { putLong(KEY_CHECKED_AT, System.currentTimeMillis()) }
                if (release != null && release.isNewerThanCurrent) {
                    prefs.edit { putString(KEY_CACHED_JSON, release.toJsonString()) }
                    val dismissedCode = prefs.getInt(KEY_DISMISSED_CODE, -1)
                    _latest.value = release
                    _dismissedFromHome.value = !release.mandatory && dismissedCode == release.versionCode
                    return@withContext CheckResult.Available(release)
                } else {
                    prefs.edit { remove(KEY_CACHED_JSON) }
                    _latest.value = null
                    _dismissedFromHome.value = false
                    return@withContext CheckResult.UpToDate
                }
            }
        }
        CheckResult.Failed(lastError)
    }

    /** Download APK using DownloadManager and launch installer via FileProvider (browser fallback). */
    fun downloadAndInstall(context: Context, release: SonixRelease) {
        val url = release.apkUrl.trim()
        if (url.isEmpty()) {
            openBrowserFallback(context, GITHUB_RELEASES_PAGE)
            return
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && !context.packageManager.canRequestPackageInstalls()) {
            runCatching {
                context.startActivity(
                    Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, "package:${context.packageName}".toUri())
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                )
            }
            _statusMessage.value = "Allow Sonix to install apps, then tap Update Now again."
            return
        }
        try {
            val dm = context.getSystemService(Context.DOWNLOAD_SERVICE) as? DownloadManager
                ?: throw IllegalStateException("DownloadManager unavailable")
            val safeName = "Sonix-${release.versionName.replace(Regex("[^A-Za-z0-9._-]"), "_")}.apk"
            val targetDir = context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS)
                ?: throw IllegalStateException("Downloads directory unavailable")
            val existing = File(targetDir, safeName)
            if (existing.exists()) existing.delete()

            val request = DownloadManager.Request(url.toUri())
                .setTitle("Sonix ${release.versionName}")
                .setDescription("Downloading update…")
                .setMimeType("application/vnd.android.package-archive")
                .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
                .setDestinationInExternalFilesDir(context, Environment.DIRECTORY_DOWNLOADS, safeName)
                .setAllowedOverMetered(true)
                .setAllowedOverRoaming(true)

            val id = dm.enqueue(request)
            _downloading.value = true
            _statusMessage.value = "Downloading Sonix ${release.versionName}…"
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit {
                putLong(KEY_ACTIVE_DOWNLOAD_ID, id)
            }
            ensureReceiver(context.applicationContext, safeName)
        } catch (e: Exception) {
            Log.w(TAG, "DownloadManager failed; falling back to browser", e)
            _downloading.value = false
            _statusMessage.value = "Opening download in browser…"
            openBrowserFallback(context, url)
        }
    }

    private fun ensureReceiver(appCtx: Context, fileName: String) {
        if (downloadReceiverRegistered) return
        val filter = IntentFilter(DownloadManager.ACTION_DOWNLOAD_COMPLETE)
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(ctx: Context, intent: Intent) {
                val completedId = intent.getLongExtra(DownloadManager.EXTRA_DOWNLOAD_ID, -1L)
                val prefs = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                val activeId = prefs.getLong(KEY_ACTIVE_DOWNLOAD_ID, -1L)
                if (completedId <= 0L || completedId != activeId) return
                _downloading.value = false
                prefs.edit { remove(KEY_ACTIVE_DOWNLOAD_ID) }
                val targetDir = ctx.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS)
                val file = targetDir?.let { File(it, fileName) }
                if (file != null && file.isFile && file.length() > 0L) {
                    launchApkInstaller(ctx, file)
                } else {
                    val releaseUrl = _latest.value?.apkUrl ?: GITHUB_RELEASES_PAGE
                    _statusMessage.value = "Download incomplete. Opening in browser…"
                    openBrowserFallback(ctx, releaseUrl)
                }
            }
        }
        ContextCompat.registerReceiver(appCtx, receiver, filter, ContextCompat.RECEIVER_EXPORTED)
        downloadReceiverRegistered = true
    }

    private fun launchApkInstaller(context: Context, file: File) {
        try {
            val uri: Uri = FileProvider.getUriForFile(context, "${context.packageName}.share", file)
            val installIntent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, "application/vnd.android.package-archive")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            context.startActivity(installIntent)
            _statusMessage.value = null
        } catch (e: Exception) {
            Log.w(TAG, "FileProvider install failed; falling back to browser", e)
            val releaseUrl = _latest.value?.apkUrl ?: GITHUB_RELEASES_PAGE
            openBrowserFallback(context, releaseUrl)
        }
    }

    fun openBrowserFallback(context: Context, url: String) {
        runCatching {
            context.startActivity(Intent(Intent.ACTION_VIEW, url.toUri()).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
    }

    fun openMailDeveloper(context: Context) {
        runCatching {
            context.startActivity(Intent(Intent.ACTION_SENDTO, MAILTO_URL.toUri()).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
    }

    fun clearStatusMessage() { _statusMessage.value = null }

    internal fun parseJson(raw: String, source: String): SonixRelease? {
        val obj = Json.parseToJsonElement(raw).jsonObject
        val versionName = obj.str("versionName")?.takeIf { it.isNotBlank() } ?: return null
        val versionCode = obj.int("versionCode") ?: return null
        val apkUrl = obj.str("apkUrl")?.trim().orEmpty()
        return SonixRelease(
            versionName = versionName,
            versionCode = versionCode,
            apkUrl = apkUrl.ifEmpty { GITHUB_RELEASES_PAGE },
            sha256 = obj.str("sha256")?.trim().orEmpty(),
            releaseNotes = obj.str("releaseNotes")?.trim().orEmpty(),
            mandatory = obj.bool("mandatory") ?: false,
            publishedAt = obj.long("publishedAt") ?: 0L,
            source = source,
        )
    }

    private fun parseGitHubRelease(raw: String): SonixRelease? {
        val obj = Json.parseToJsonElement(raw).jsonObject
        val tag = obj.str("tag_name")?.removePrefix("v")?.takeIf { it.isNotBlank() } ?: return null
        val body = obj.str("body").orEmpty()
        val assets = (obj["assets"] as? JsonArray).orEmpty().mapNotNull { it as? JsonObject }
        val abis = Build.SUPPORTED_ABIS.toList()
        val matched = abis.firstNotNullOfOrNull { abi ->
            assets.firstOrNull { (it.str("name") ?: "").let { n -> n.endsWith(".apk") && abi in n } }
        } ?: assets.firstOrNull { (it.str("name") ?: "").let { n -> n.endsWith(".apk") && "universal" in n } }
            ?: assets.firstOrNull { (it.str("name") ?: "").endsWith(".apk") }
        val apkUrl = matched?.str("browser_download_url") ?: obj.str("html_url") ?: GITHUB_RELEASES_PAGE
        // Extract versionCode if annotated in release notes, otherwise synthesize higher code when versionName is newer.
        val explicitCode = Regex("""versionCode\s*[:=]\s*(\d+)""", RegexOption.IGNORE_CASE).find(body)?.groupValues?.get(1)?.toIntOrNull()
        val versionCode = explicitCode ?: if (UpdateCheck.isNewer(tag, BuildConfig.VERSION_NAME)) BuildConfig.VERSION_CODE + 1 else BuildConfig.VERSION_CODE
        val sha = Regex("""sha256\s*[:=]\s*([0-9a-fA-F]{16,64})""", RegexOption.IGNORE_CASE).find(body)?.groupValues?.get(1).orEmpty()
        val summary = body.lineSequence().map { it.trim().removePrefix("- ").removePrefix("#").trim() }.filter { it.isNotBlank() }.take(2).joinToString(" · ")
        return SonixRelease(
            versionName = tag,
            versionCode = versionCode,
            apkUrl = apkUrl,
            sha256 = sha,
            releaseNotes = summary,
            mandatory = false,
            publishedAt = 0L,
            source = "github",
        )
    }

    private fun SonixRelease.toJsonString(): String = buildJsonObject {
        put("versionName", versionName)
        put("versionCode", versionCode)
        put("apkUrl", apkUrl)
        put("sha256", sha256)
        put("releaseNotes", releaseNotes)
        put("mandatory", mandatory)
        put("publishedAt", publishedAt)
    }.toString()

    private fun JsonObject.str(key: String): String? =
        (this[key] as? kotlinx.serialization.json.JsonPrimitive)?.takeIf { it.isString }?.contentOrNull

    private fun JsonObject.int(key: String): Int? =
        (this[key] as? kotlinx.serialization.json.JsonPrimitive)?.intOrNull

    private fun JsonObject.long(key: String): Long? =
        (this[key] as? kotlinx.serialization.json.JsonPrimitive)?.longOrNull

    private fun JsonObject.bool(key: String): Boolean? =
        (this[key] as? kotlinx.serialization.json.JsonPrimitive)?.booleanOrNull
}
