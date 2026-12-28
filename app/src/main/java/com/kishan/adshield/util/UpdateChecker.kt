package com.kishan.adshield.util

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Request
import org.json.JSONObject

/**
 * Strictly opt-in update checker — only contacts GitHub when the user explicitly taps
 * "Check for updates". Zero background requests or telemetry.
 */
object UpdateChecker {
    const val RELEASES_LATEST_API =
        "https://api.github.com/repos/Kishan-Shathavara/AdShieldPrivate/releases/latest"
    const val RELEASES_LATEST_PAGE =
        "https://github.com/Kishan-Shathavara/AdShieldPrivate/releases/latest"

    sealed class CheckResult {
        data class UpdateAvailable(
            val tagName: String,
            val title: String,
            val htmlUrl: String
        ) : CheckResult()

        data class UpToDate(val tagName: String) : CheckResult()
        data class Error(val message: String) : CheckResult()
    }

    /**
     * Compares current app versionCode/build number against the latest GitHub release tag
     * (tags created by CI look like `build-42`, where app versionCode = runNumber + 100).
     */
    fun isNewerRelease(latestTag: String, currentVersionCode: Int): Boolean {
        val buildNum = parseBuildNumber(latestTag) ?: return false
        return (buildNum + 100) > currentVersionCode
    }

    internal fun parseBuildNumber(tag: String): Int? {
        val m = Regex("""build-(\d+)""").find(tag.lowercase()) ?: return null
        return m.groupValues[1].toIntOrNull()
    }

    suspend fun checkLatestRelease(currentVersionCode: Int): CheckResult = withContext(Dispatchers.IO) {
        try {
            val req = Request.Builder()
                .url(RELEASES_LATEST_API)
                .header("Accept", "application/vnd.github+json")
                .header("User-Agent", "AdShield-Private-UpdateChecker")
                .build()
            Http.feeds.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) {
                    return@withContext CheckResult.Error("GitHub returned HTTP ${resp.code}")
                }
                val body = resp.body.string()
                val json = JSONObject(body)
                val tag = json.optString("tag_name").ifBlank { return@withContext CheckResult.Error("No release tag found") }
                val title = json.optString("name", tag).ifBlank { tag }
                val url = json.optString("html_url", RELEASES_LATEST_PAGE).ifBlank { RELEASES_LATEST_PAGE }
                if (isNewerRelease(tag, currentVersionCode)) {
                    CheckResult.UpdateAvailable(tag, title, url)
                } else {
                    CheckResult.UpToDate(tag)
                }
            }
        } catch (e: Exception) {
            CheckResult.Error(e.message ?: "Network error")
        }
    }
}
