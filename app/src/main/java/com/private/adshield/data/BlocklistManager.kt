package com.private.adshield.data

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.BufferedReader
import java.io.File
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.ConcurrentHashMap

object BlocklistManager {
    private val blockedDomains = ConcurrentHashMap.newKeySet<String>()
    private val whitelistedDomains = ConcurrentHashMap.newKeySet<String>()

    private val defaultAdDomains = listOf(
        "googleads.g.doubleclick.net", "pagead2.googlesyndication.com", "adservice.google.com",
        "tpc.googlesyndication.com", "app-measurement.com", "analytics.google.com",
        "ads.youtube.com", "youtube.cleverads.vn", "ad.doubleclick.net", "static.doubleclick.net",
        "m.doubleclick.net", "mediavisor.doubleclick.net", "adclick.g.doubleclick.net",
        "ads.facebook.com", "an.facebook.com", "graph.facebook.com", "pixel.facebook.com",
        "ads-api.twitter.com", "advertising.twitter.com", "ads.linkedin.com",
        "ads.tiktok.com", "analytics.tiktok.com", "log.byteoversea.com",
        "unityads.unity3d.com", "adserver.unityads.unity3d.com", "auction.unityads.unity3d.com",
        "config.unityads.unity3d.com", "webview.unityads.unity3d.com",
        "ads.mopub.com", "ads.inmobi.com", "config.inmobi.com", "ef-us.inmobi.com",
        "applovin.com", "rt.applovin.com", "d.applovin.com", "a.applovin.com",
        "ads.vungle.com", "api.vungle.com", "ingest.sentry.io", "crashlyticsreports-pa.googleapis.com",
        "events.mz.unity3d.com", "adc3-launch.adcolony.com", "events3alt.adcolony.com",
        "wd.adcolony.com", "sdk.adincube.com", "ads.chartboost.com", "live.chartboost.com",
        "amazon-adsystem.com", "aax-us-east.amazon-adsystem.com", "c.amazon-adsystem.com",
        "s.amazon-adsystem.com", "ad.apsalar.com", "e.crashlytics.com", "settings.crashlytics.com",
        "scorecardresearch.com", "sb.scorecardresearch.com", "b.scorecardresearch.com",
        "outbrain.com", "widgets.outbrain.com", "taboola.com", "trc.taboola.com",
        "nr-data.net", "bam.nr-data.net", "criteo.com", "dis.criteo.com", "gum.criteo.com",
        "bidswitch.net", "rubiconproject.com", "fastlane.rubiconproject.com",
        "openx.net", "pubmatic.com", "ads.pubmatic.com", "adnxs.com", "ib.adnxs.com",
        "smartadserver.com", "ads.yahoo.com", "analytics.yahoo.com", "gemini.yahoo.com",
        "flurry.com", "data.flurry.com", "admob.com", "media.admob.com",
        "branch.io", "api.branch.io", "api2.branch.io", "adjust.com", "app.adjust.com",
        "appsflyer.com", "t.appsflyer.com", "events.appsflyer.com", "stats.appsflyer.com",
        "mixpanel.com", "api.mixpanel.com", "decide.mixpanel.com", "amplitude.com", "api.amplitude.com",
        "segment.io", "api.segment.io", "braze.com", "sdk.iad-01.braze.com"
    )

    suspend fun initialize(context: Context) = withContext(Dispatchers.IO) {
        blockedDomains.addAll(defaultAdDomains)
        val cacheFile = File(context.filesDir, "hosts_cache.txt")
        if (cacheFile.exists()) {
            cacheFile.forEachLine { line ->
                val clean = line.trim()
                if (clean.isNotEmpty()) blockedDomains.add(clean)
            }
        }
        reloadCustomRules(context)
    }

    suspend fun reloadCustomRules(context: Context) = withContext(Dispatchers.IO) {
        val rules = AppDatabase.getInstance(context).dao().getAllRulesSync()
        whitelistedDomains.clear()
        rules.forEach { rule ->
            val d = rule.domain.lowercase().trim()
            if (rule.isBlocked) {
                blockedDomains.add(d)
            } else {
                whitelistedDomains.add(d)
            }
        }
    }

    fun isBlocked(domain: String): Boolean {
        val clean = domain.lowercase().trimEnd('.')
        if (whitelistedDomains.contains(clean)) return false
        if (blockedDomains.contains(clean)) return true

        // Check parent subdomains (e.g. sub.doubleclick.net -> doubleclick.net)
        var parts = clean.split(".")
        while (parts.size >= 2) {
            val candidate = parts.joinToString(".")
            if (whitelistedDomains.contains(candidate)) return false
            if (blockedDomains.contains(candidate)) return true
            parts = parts.drop(1)
        }
        return false
    }

    fun getRuleCount(): Int = blockedDomains.size

    suspend fun syncRemoteHosts(context: Context): Int = withContext(Dispatchers.IO) {
        val url = URL("https://raw.githubusercontent.com/StevenBlack/hosts/master/hosts")
        val conn = url.openConnection() as HttpURLConnection
        conn.connectTimeout = 10000
        conn.readTimeout = 15000

        val cacheFile = File(context.filesDir, "hosts_cache.txt")
        var added = 0
        BufferedReader(InputStreamReader(conn.inputStream)).use { reader ->
            cacheFile.bufferedWriter().use { writer ->
                reader.forEachLine { line ->
                    val trimmed = line.trim()
                    if (trimmed.startsWith("0.0.0.0 ")) {
                        val parts = trimmed.split(Regex("\\s+"))
                        if (parts.size >= 2) {
                            val domain = parts[1].lowercase()
                            if (domain != "0.0.0.0" && domain.contains(".")) {
                                blockedDomains.add(domain)
                                writer.write(domain)
                                writer.newLine()
                                added++
                            }
                        }
                    }
                }
            }
        }
        added
    }
}
