package com.kishan.adshield.util

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import android.provider.Settings
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.content.FileProvider
import com.kishan.adshield.BuildConfig
import com.kishan.adshield.MainActivity
import com.kishan.adshield.R
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Request
import org.json.JSONObject
import java.io.File
import java.security.MessageDigest

/**
 * Private-repo-capable GitHub Releases updater with:
 *  - Optional fine-grained GitHub PAT (`Contents: Read-only`) for private repositories
 *  - DoH DNS fallback (via `Http.feeds` + `SmartDns`)
 *  - Push notification when a newer release is detected (deduped per release tag)
 *  - Direct APK download using GitHub's Asset API URL (`Accept: application/octet-stream`)
 *    with progress reporting, SHA-256 verification, and `FileProvider` install launch.
 */
object UpdateChecker {
    const val RELEASES_LATEST_API =
        "https://api.github.com/repos/Kishan-Shathavara/AdShieldPrivate/releases/latest"
    const val RELEASES_LATEST_PAGE =
        "https://github.com/Kishan-Shathavara/AdShieldPrivate/releases/latest"

    private const val TAG = "UpdateChecker"
    private const val MAX_APK_BYTES = 150L * 1024 * 1024
    private const val CHANNEL_UPDATES = "adshield_updates_channel"
    private const val NOTIFICATION_ID_UPDATE = 2029

    fun hasToken(): Boolean = BuildConfig.GITHUB_UPDATE_TOKEN.isNotBlank()

    sealed class CheckResult {
        data class UpdateAvailable(
            val tagName: String,
            val title: String,
            val htmlUrl: String,
            val apkName: String?,
            val apkApiUrl: String?,
            val apkSizeBytes: Long,
            val expectedSha256: String?
        ) : CheckResult()

        data class UpToDate(val tagName: String, val title: String) : CheckResult()
        data class Error(val message: String) : CheckResult()
    }

    sealed class DownloadResult {
        data class Success(val apkFile: File) : DownloadResult()
        data class Error(val message: String) : DownloadResult()
    }

    sealed class InstallResult {
        data object Launched : InstallResult()
        data object NeedsPermission : InstallResult()
        data class Error(val message: String) : InstallResult()
    }

    fun getCurrentVersionCode(context: Context): Int = try {
        val info = context.packageManager.getPackageInfo(context.packageName, 0)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) info.longVersionCode.toInt()
        else @Suppress("DEPRECATION") info.versionCode
    } catch (_: Exception) {
        0
    }

    /**
     * Compares current app versionCode against the latest GitHub release tag
     * (CI tags look like `build-42`, where app versionCode = runNumber + 100).
     */
    fun isNewerRelease(latestTag: String, currentVersionCode: Int): Boolean {
        val buildNum = parseBuildNumber(latestTag) ?: return false
        return (buildNum + 100) > currentVersionCode
    }

    internal fun parseBuildNumber(tag: String): Int? {
        val m = Regex("""build-(\d+)""").find(tag.lowercase()) ?: return null
        return m.groupValues[1].toIntOrNull()
    }

    /** Extracts a 64-char hex SHA-256 checksum from our CI-generated release notes, if present. */
    internal fun parseSha256FromNotes(body: String?): String? {
        if (body.isNullOrBlank()) return null
        val m = Regex("""SHA-256:\**\s*`?([0-9a-fA-F]{64})`?""").find(body) ?: return null
        return m.groupValues[1].lowercase()
    }

    internal fun sanitizeApkFileName(name: String): String {
        val base = name.substringAfterLast('/').substringAfterLast('\\')
            .replace(Regex("""[^A-Za-z0-9._-]"""), "_")
            .ifBlank { "AdShield-update.apk" }
        return if (base.lowercase().endsWith(".apk")) base else "$base.apk"
    }

    internal fun parseReleaseJson(jsonBody: String, currentVersionCode: Int): CheckResult {
        val json = JSONObject(jsonBody)
        val tag = json.optString("tag_name").ifBlank { return CheckResult.Error("No release tag found") }
        val title = json.optString("name", tag).ifBlank { tag }
        val htmlUrl = json.optString("html_url", RELEASES_LATEST_PAGE).ifBlank { RELEASES_LATEST_PAGE }
        val bodyText = json.optString("body", "")

        if (!isNewerRelease(tag, currentVersionCode)) {
            return CheckResult.UpToDate(tag, title)
        }

        var apkName: String? = null
        var apkApiUrl: String? = null
        var apkSize = 0L
        val assets = json.optJSONArray("assets")
        if (assets != null) {
            for (i in 0 until assets.length()) {
                val a = assets.optJSONObject(i) ?: continue
                val n = a.optString("name")
                if (n.lowercase().endsWith(".apk")) {
                    apkName = n
                    apkApiUrl = a.optString("url").ifBlank { a.optString("browser_download_url") }
                    apkSize = a.optLong("size", 0L)
                    break
                }
            }
        }
        return CheckResult.UpdateAvailable(
            tagName = tag,
            title = title,
            htmlUrl = htmlUrl,
            apkName = apkName,
            apkApiUrl = apkApiUrl,
            apkSizeBytes = apkSize,
            expectedSha256 = parseSha256FromNotes(bodyText)
        )
    }

    suspend fun checkLatestRelease(
        context: Context,
        currentVersionCode: Int = getCurrentVersionCode(context),
        notifyIfNew: Boolean = false
    ): CheckResult = withContext(Dispatchers.IO) {
        val app = context.applicationContext ?: context
        val token = BuildConfig.GITHUB_UPDATE_TOKEN.trim()
        try {
            val reqBuilder = Request.Builder()
                .url(RELEASES_LATEST_API)
                .header("Accept", "application/vnd.github+json")
                .header("User-Agent", "AdShield-Private-UpdateChecker")
            if (token.isNotEmpty()) {
                reqBuilder.header("Authorization", "Bearer $token")
            }
            Http.feeds.newCall(reqBuilder.build()).execute().use { resp ->
                when (resp.code) {
                    401 -> return@withContext CheckResult.Error("Invalid or expired GitHub token (HTTP 401).")
                    403 -> return@withContext CheckResult.Error("GitHub access denied or rate-limited (HTTP 403). Check token permission: Contents (Read-only).")
                    404 -> return@withContext CheckResult.Error(
                        if (token.isEmpty()) {
                            "Update token not configured in this build (set UPDATE_TOKEN secret in GitHub Actions)."
                        } else {
                            "Release not found (HTTP 404). Verify UPDATE_TOKEN has Contents: Read-only access to AdShieldPrivate."
                        }
                    )
                }
                if (!resp.isSuccessful) {
                    return@withContext CheckResult.Error("GitHub returned HTTP ${resp.code}")
                }
                val result = parseReleaseJson(resp.body.string(), currentVersionCode)
                if (notifyIfNew && result is CheckResult.UpdateAvailable) {
                    if (AdShieldPreferences.getLastNotifiedUpdateTag(app) != result.tagName) {
                        AdShieldPreferences.setLastNotifiedUpdateTag(app, result.tagName)
                        showUpdateNotification(app, result)
                    }
                }
                result
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "checkLatestRelease failed: ${e.message}")
            CheckResult.Error(e.message ?: "Network error")
        }
    }

    /** Downloads the APK directly from GitHub's Asset API URL (works for private repos with PAT). */
    suspend fun downloadApk(
        context: Context,
        update: CheckResult.UpdateAvailable,
        onProgress: (percent: Int) -> Unit
    ): DownloadResult = withContext(Dispatchers.IO) {
        val app = context.applicationContext ?: context
        val url = update.apkApiUrl
        if (url.isNullOrBlank() || !AdShieldPreferences.isValidHttpsUrl(url)) {
            return@withContext DownloadResult.Error("No valid APK asset found in this release.")
        }
        val token = BuildConfig.GITHUB_UPDATE_TOKEN.trim()
        val updatesDir = File(app.cacheDir, "updates").apply { mkdirs() }
        // Clean up stale APKs before downloading a new one.
        updatesDir.listFiles()?.forEach { old ->
            try { if (old.isFile) old.delete() } catch (_: Exception) {}
        }
        val fileName = sanitizeApkFileName(update.apkName ?: "AdShield-${update.tagName}.apk")
        val target = File(updatesDir, fileName)
        val tmp = File(updatesDir, "$fileName.part")

        try {
            val reqBuilder = Request.Builder()
                .url(url)
                .header("Accept", "application/octet-stream")
                .header("User-Agent", "AdShield-Private-UpdateChecker")
            if (token.isNotEmpty()) {
                reqBuilder.header("Authorization", "Bearer $token")
            }
            Http.feeds.newCall(reqBuilder.build()).execute().use { resp ->
                if (!resp.isSuccessful) {
                    return@withContext DownloadResult.Error("Download failed (HTTP ${resp.code}).")
                }
                val body = resp.body
                val totalExpected = if (body.contentLength() > 0) body.contentLength() else update.apkSizeBytes
                if (totalExpected > MAX_APK_BYTES) {
                    return@withContext DownloadResult.Error("APK exceeds maximum allowed size.")
                }

                val digest = MessageDigest.getInstance("SHA-256")
                var downloaded = 0L
                var lastPct = -1
                body.byteStream().use { input ->
                    tmp.outputStream().use { output ->
                        val buf = ByteArray(16 * 1024)
                        while (true) {
                            val read = input.read(buf)
                            if (read == -1) break
                            downloaded += read
                            if (downloaded > MAX_APK_BYTES) {
                                tmp.delete()
                                return@withContext DownloadResult.Error("APK exceeds maximum allowed size.")
                            }
                            digest.update(buf, 0, read)
                            output.write(buf, 0, read)
                            if (totalExpected > 0) {
                                val pct = ((downloaded * 100L) / totalExpected).toInt().coerceIn(0, 100)
                                if (pct != lastPct) {
                                    lastPct = pct
                                    onProgress(pct)
                                }
                            } else if (lastPct != -1) {
                                lastPct = -1
                                onProgress(-1)
                            }
                        }
                    }
                }

                val expectedHash = update.expectedSha256
                if (!expectedHash.isNullOrBlank()) {
                    val actualHash = digest.digest().joinToString("") { "%02x".format(it) }
                    if (!actualHash.equals(expectedHash, ignoreCase = true)) {
                        tmp.delete()
                        return@withContext DownloadResult.Error("SHA-256 verification failed! File discarded.")
                    }
                }

                if (!tmp.renameTo(target)) {
                    tmp.copyTo(target, overwrite = true)
                    tmp.delete()
                }
                onProgress(100)
                DownloadResult.Success(target)
            }
        } catch (e: CancellationException) {
            tmp.delete()
            throw e
        } catch (e: Exception) {
            tmp.delete()
            Log.w(TAG, "downloadApk failed: ${e.message}")
            DownloadResult.Error(e.message ?: "Download failed")
        }
    }

    fun installApk(context: Context, apkFile: File): InstallResult {
        if (!apkFile.exists()) return InstallResult.Error("Downloaded APK file not found.")
        return try {
            if (!context.packageManager.canRequestPackageInstalls()) {
                return InstallResult.NeedsPermission
            }
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", apkFile)
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, "application/vnd.android.package-archive")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            InstallResult.Launched
        } catch (e: Exception) {
            Log.w(TAG, "installApk failed: ${e.message}")
            InstallResult.Error(e.message ?: "Could not launch installer")
        }
    }

    fun openInstallPermissionSettings(context: Context) {
        try {
            val intent = Intent(
                Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                android.net.Uri.parse("package:${context.packageName}")
            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(intent)
        } catch (e: Exception) {
            Log.w(TAG, "Could not open unknown app sources settings: ${e.message}")
        }
    }

    fun showUpdateNotification(context: Context, update: CheckResult.UpdateAvailable) {
        try {
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
            nm.createNotificationChannel(
                NotificationChannel(CHANNEL_UPDATES, "App Updates", NotificationManager.IMPORTANCE_DEFAULT).apply {
                    description = "Notifies when a new AdShield Private release is available"
                    setShowBadge(true)
                }
            )
            val openIntent = Intent(context, MainActivity::class.java).apply {
                putExtra(MainActivity.EXTRA_OPEN_TAB, 3) // ENGINE tab
                addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            }
            val pi = PendingIntent.getActivity(
                context,
                NOTIFICATION_ID_UPDATE,
                openIntent,
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            )
            val sizeLabel = if (update.apkSizeBytes > 0) {
                " (${formatSizeMb(update.apkSizeBytes)})"
            } else ""
            val n = NotificationCompat.Builder(context, CHANNEL_UPDATES)
                .setSmallIcon(R.drawable.ic_stat_adshield)
                .setContentTitle("AdShield Update Available")
                .setContentText("${update.title}$sizeLabel — tap to download")
                .setContentIntent(pi)
                .setAutoCancel(true)
                .setPriority(NotificationCompat.PRIORITY_DEFAULT)
                .build()
            nm.notify(NOTIFICATION_ID_UPDATE, n)
        } catch (e: Exception) {
            Log.w(TAG, "showUpdateNotification failed: ${e.message}")
        }
    }

    fun formatSizeMb(bytes: Long): String {
        val mb = bytes / (1024.0 * 1024.0)
        return String.format(java.util.Locale.US, "%.1f MB", mb)
    }
}
