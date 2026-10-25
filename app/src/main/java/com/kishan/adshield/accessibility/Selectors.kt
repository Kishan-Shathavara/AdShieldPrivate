package com.kishan.adshield.accessibility

import android.content.Context
import android.util.Log
import com.kishan.adshield.util.AdShieldPreferences
import com.kishan.adshield.util.Http
import okhttp3.Request
import org.json.JSONObject
import java.io.File

/**
 * Everything the ad-skipper matches on, in one place, so a UI change in YouTube/Spotify can be fixed by
 * publishing a small selectors.json (optional, https only, user-supplied URL) instead of rebuilding the APK.
 *
 * Security: the set of apps the service may act in is hard-coded ([MEDIA_PACKAGES]) and can NOT be changed
 * remotely, so a bad selectors file can never make the service click inside banking or other apps.
 */
object Selectors {
    private const val TAG = "Selectors"
    private const val FILE_NAME = "selectors.json"
    private const val MAX_BYTES = 64 * 1024

    const val YOUTUBE = "com.google.android.youtube"
    const val YOUTUBE_MUSIC = "com.google.android.apps.youtube.music"
    const val SPOTIFY = "com.spotify.music"
    const val TWITCH = "tv.twitch.android.app"
    const val SOUNDCLOUD = "com.soundcloud.android"

    const val FACEBOOK = "com.facebook.katana"
    const val FACEBOOK_LITE = "com.facebook.lite"
    const val INSTAGRAM = "com.instagram.android"

    val MEDIA_PACKAGES: Set<String> = setOf(YOUTUBE, YOUTUBE_MUSIC, SPOTIFY, TWITCH, SOUNDCLOUD)
    /** Only included in the accessibility scope while the (opt-in) Facebook/Instagram feature is on. */
    val META_PACKAGES: Set<String> = setOf(FACEBOOK, FACEBOOK_LITE, INSTAGRAM)

    fun isMeta(pkg: String) = META_PACKAGES.contains(pkg)
    fun isSupported(pkg: String?, metaEnabled: Boolean) =
        pkg != null && (MEDIA_PACKAGES.contains(pkg) || (metaEnabled && META_PACKAGES.contains(pkg)))

    fun isYouTube(pkg: String) = pkg == YOUTUBE || pkg == YOUTUBE_MUSIC

    fun appName(pkg: String) = when (pkg) {
        SPOTIFY -> "Spotify"
        TWITCH -> "Twitch"
        SOUNDCLOUD -> "SoundCloud"
        YOUTUBE_MUSIC -> "YouTube Music"
        YOUTUBE -> "YouTube"
        FACEBOOK -> "Facebook"
        FACEBOOK_LITE -> "Facebook Lite"
        INSTAGRAM -> "Instagram"
        else -> "Media Player"
    }

    data class Config(
        val skipIds: List<String>,
        val skipTexts: List<String>,
        val adIndicatorIds: List<String>,
        val adIndicatorTextsYoutube: List<String>,
        val adIndicatorTextsOther: List<String>,
        val adCenterMarkers: List<String>,
        val blockTexts: List<String>,
        val confirmMarkers: List<String>,
        val continueTexts: List<String>,
        val cancelTexts: List<String>,
        val infoButtonIds: List<String>,
        val infoButtonTexts: List<String>,
        val closeIds: List<String>,
        val closeTexts: List<String>,
        // Shorts: ads sit between Shorts; swipe past them. Container ids prove we're in the Shorts player.
        val shortsContainerIds: List<String>,
        val shortsAdIds: List<String>,
        val shortsAdTexts: List<String>,
        // Companion banners / cards under the player
        val companionCloseIds: List<String>,
        val companionCloseTexts: List<String>,
        // Facebook / Instagram: label that marks a sponsored post (matched on visible text or content description)
        val metaAdTexts: List<String>,
        val metaAdDescSuffixes: List<String>
    )

    val DEFAULT = Config(
        skipIds = listOf(
            "com.google.android.youtube:id/skip_ad_button",
            "com.google.android.youtube:id/modern_skip_ad_button",
            "com.google.android.youtube:id/countdown_skip_ad_button",
            "com.google.android.youtube:id/skip_ad_button_container"
        ),
        // Text matches are only acted on while an ad is detected - plain "Skip" exists in normal UI too.
        skipTexts = listOf("Skip", "Skip ad", "Skip ads", "Skip advertisement"),
        adIndicatorIds = listOf("com.google.android.youtube:id/ad_progress_text"),
        adIndicatorTextsYoutube = listOf("Visit advertiser", "Ad 1 of", "Ad 2 of", "Ad 3 of"),
        adIndicatorTextsOther = listOf("Advertisement", "Commercial Break"),
        adCenterMarkers = listOf(
            "My Ad Centre", "My Ad Center", "Customise more of your ads", "Customize more of your ads",
            "About this advertiser", "Why you're seeing this ad"
        ),
        blockTexts = listOf("Block"),
        confirmMarkers = listOf("Stop seeing this ad"),
        continueTexts = listOf("Continue"),
        cancelTexts = listOf("Cancel"),
        infoButtonIds = listOf(
            "com.google.android.youtube:id/ad_info_button",
            "com.google.android.youtube:id/info_button",
            "com.google.android.youtube:id/about_this_ad_button",
            "com.google.android.youtube:id/ad_choices_button"
        ),
        infoButtonTexts = listOf("Why this ad", "About this ad", "Ad choices"),
        closeIds = listOf(
            "com.google.android.youtube:id/close_button",
            "com.google.android.youtube:id/dismiss_button",
            "com.google.android.youtube:id/cancel_button"
        ),
        closeTexts = listOf("Close", "Dismiss", "Done"),
        // BEST-EFFORT defaults - YouTube renames view ids between releases. Turn on "Selector discovery"
        // in Settings and publish a selectors.json if these stop matching.
        shortsContainerIds = listOf(
            "com.google.android.youtube:id/reel_recycler",
            "com.google.android.youtube:id/reel_player_page_container"
        ),
        shortsAdIds = listOf("com.google.android.youtube:id/reel_ad_badge"),
        shortsAdTexts = listOf("Sponsored"),
        companionCloseIds = listOf("com.google.android.youtube:id/companion_ad_close_button"),
        companionCloseTexts = listOf("Close ad", "Dismiss ad", "Hide this ad", "Close advertisement"),
        // BEST-EFFORT and unverified against current Meta app builds (their UI is heavily obfuscated).
        metaAdTexts = listOf("Sponsored"),
        metaAdDescSuffixes = listOf(", Sponsored", " · Sponsored", " - Sponsored")
    )

    @Volatile
    var current: Config = DEFAULT
        private set

    /** Parses a selectors.json; any missing key keeps the built-in default. Returns null if it is not valid JSON. */
    fun parse(json: String, base: Config = DEFAULT): Config? = try {
        val o = JSONObject(json)
        fun list(key: String, fallback: List<String>): List<String> {
            val arr = o.optJSONArray(key) ?: return fallback
            val out = ArrayList<String>(arr.length())
            for (i in 0 until arr.length()) {
                val s = arr.optString(i, "").trim()
                if (s.isNotEmpty() && s.length <= 120 && out.size < 50) out.add(s) // cap: a bad file can't bloat the match lists
            }
            return if (out.isEmpty()) fallback else out
        }
        Config(
            skipIds = list("skipIds", base.skipIds),
            // Guard: a skip label must actually say "skip", so a bad file can't make the service click "Subscribe"/"Buy".
            skipTexts = list("skipTexts", base.skipTexts).filter { it.contains("skip", ignoreCase = true) }.ifEmpty { base.skipTexts },
            adIndicatorIds = list("adIndicatorIds", base.adIndicatorIds),
            adIndicatorTextsYoutube = list("adIndicatorTextsYoutube", base.adIndicatorTextsYoutube),
            adIndicatorTextsOther = list("adIndicatorTextsOther", base.adIndicatorTextsOther),
            adCenterMarkers = list("adCenterMarkers", base.adCenterMarkers),
            blockTexts = list("blockTexts", base.blockTexts),
            confirmMarkers = list("confirmMarkers", base.confirmMarkers),
            continueTexts = list("continueTexts", base.continueTexts),
            cancelTexts = list("cancelTexts", base.cancelTexts),
            infoButtonIds = list("infoButtonIds", base.infoButtonIds),
            infoButtonTexts = list("infoButtonTexts", base.infoButtonTexts),
            closeIds = list("closeIds", base.closeIds),
            closeTexts = list("closeTexts", base.closeTexts),
            shortsContainerIds = list("shortsContainerIds", base.shortsContainerIds),
            shortsAdIds = list("shortsAdIds", base.shortsAdIds),
            shortsAdTexts = list("shortsAdTexts", base.shortsAdTexts),
            companionCloseIds = list("companionCloseIds", base.companionCloseIds),
            companionCloseTexts = list("companionCloseTexts", base.companionCloseTexts),
            metaAdTexts = list("metaAdTexts", base.metaAdTexts),
            metaAdDescSuffixes = list("metaAdDescSuffixes", base.metaAdDescSuffixes)
        )
    } catch (e: Exception) {
        null
    }

    fun loadFromDisk(context: Context) {
        try {
            val f = File(context.filesDir, FILE_NAME)
            if (f.exists()) parse(f.readText())?.let { current = it }
        } catch (e: Exception) {
            Log.w(TAG, "load failed: ${e.message}")
        }
    }

    /** Downloads the optional remote selectors (if a URL is configured). Called from the 12-hour sync worker. */
    fun refreshFromRemote(context: Context) {
        val url = AdShieldPreferences.getSelectorsUrl(context)
        if (url.isEmpty() || !url.startsWith("https://")) return
        try {
            val req = Request.Builder().url(url).header("User-Agent", "AdShield-Android/3.0").build()
            Http.feeds.newCall(req).execute().use { resp ->
                val body = resp.body ?: return
                if (!resp.isSuccessful || body.contentLength() > MAX_BYTES) return
                val text = body.string()
                if (text.length > MAX_BYTES) return
                val cfg = parse(text) ?: return
                File(context.filesDir, FILE_NAME).writeText(text)
                current = cfg
            }
        } catch (e: Exception) {
            Log.w(TAG, "remote refresh failed: ${e.message}")
        }
    }
}
