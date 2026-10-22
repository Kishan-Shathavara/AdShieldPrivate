package com.kishan.adshield.data

import android.content.Context
import com.kishan.adshield.util.AdShieldPreferences
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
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

    // Domains that must never be blocked to prevent breaking core Android OS, video playback or connectivity
    private val safeSystemAllowlist = setOf(
        "google.com", "www.google.com", "googleapis.com", "gstatic.com",
        "connectivitycheck.gstatic.com", "connectivitycheck.android.com", "clients3.google.com",
        "play.google.com", "android.clients.google.com",
        "youtube.com", "www.youtube.com", "m.youtube.com", "ytimg.com", "ggpht.com",
        "googlevideo.com", "github.com", "raw.githubusercontent.com",
        "whatsapp.net", "whatsapp.com", "telegram.org"
    )

    // Comprehensive initial seeds for mobile ad networks, telemetry and trackers
    private val defaultSeedDomains = listOf(
        // Google & DoubleClick
        "googleads.g.doubleclick.net", "pagead2.googlesyndication.com", "adservice.google.com",
        "tpc.googlesyndication.com", "app-measurement.com", "analytics.google.com",
        "ad.doubleclick.net", "static.doubleclick.net", "m.doubleclick.net",
        "mediavisor.doubleclick.net", "adclick.g.doubleclick.net", "admob.com", "media.admob.com",
        // Facebook / Meta Audience Network
        "ads.facebook.com", "an.facebook.com", "pixel.facebook.com",
        // Twitter / X & LinkedIn
        "ads-api.twitter.com", "advertising.twitter.com", "ads.linkedin.com",
        // TikTok / ByteDance / Pangle
        "ads.tiktok.com", "analytics.tiktok.com", "log.byteoversea.com", "toblog.ctobsnssdk.com",
        "pangle-ads.com", "ads.pangle.io", "api-access.pangolin-sdk-toutiao.com",
        // Unity Ads
        "unityads.unity3d.com", "adserver.unityads.unity3d.com", "auction.unityads.unity3d.com",
        "config.unityads.unity3d.com", "webview.unityads.unity3d.com", "events.mz.unity3d.com",
        // AppLovin & MoPub
        "applovin.com", "rt.applovin.com", "d.applovin.com", "a.applovin.com", "ms.applovin.com",
        "ads.mopub.com", "ads.mp.mydas.mobi",
        // InMobi
        "ads.inmobi.com", "config.inmobi.com", "telemetry.inmobi.com",
        // Vungle / Liftoff
        "ads.vungle.com", "api.vungle.com", "events.liftoff.io",
        // ironSource & Supersonic
        "supersonicads-a.akamaihd.net", "init.supersonicads.com", "outcome-ssp.supersonicads.com",
        // Mintegral
        "setting.mintegral.net", "analytics.mintegral.net",
        // Chartboost
        "ads.chartboost.com", "live.chartboost.com", "da.chartboost.com",
        // AdColony
        "adc3-launch.adcolony.com", "events3alt.adcolony.com", "wd.adcolony.com",
        // Amazon Ads
        "amazon-adsystem.com", "aax-us-east.amazon-adsystem.com", "c.amazon-adsystem.com", "s.amazon-adsystem.com",
        // Ad Exchanges & Native
        "outbrain.com", "widgets.outbrain.com", "taboola.com", "trc.taboola.com",
        "criteo.com", "dis.criteo.com", "gum.criteo.com", "bidswitch.net",
        "rubiconproject.com", "fastlane.rubiconproject.com", "openx.net",
        "pubmatic.com", "ads.pubmatic.com", "adnxs.com", "ib.adnxs.com",
        "smartadserver.com", "ads.yahoo.com", "analytics.yahoo.com", "gemini.yahoo.com",
        "scorecardresearch.com", "sb.scorecardresearch.com", "b.scorecardresearch.com",
        // Telemetry & Tracking SDKs
        "flurry.com", "data.flurry.com", "branch.io", "api.branch.io", "api2.branch.io",
        "adjust.com", "app.adjust.com", "appsflyer.com", "t.appsflyer.com", "events.appsflyer.com",
        "mixpanel.com", "api.mixpanel.com", "decide.mixpanel.com",
        "amplitude.com", "api.amplitude.com", "segment.io", "api.segment.io",
        "braze.com", "sdk.iad-01.braze.com", "onesignal.com", "clevertap.com", "moengage.com",
        "e.crashlytics.com", "settings.crashlytics.com", "crashlyticsreports-pa.googleapis.com",
        "ingest.sentry.io",
        // Spotify In-App Ad, Telemetry & Tracking Endpoints
        "ads-fa.spotify.com", "audio-fa.scdn.co", "video-fa.scdn.co",
        "adeventtracker.spotify.com", "analytics.spotify.com", "log.spotify.com",
        "crashdump.spotify.com", "omgm.spotify.com", "audio-fa.spotify.com",
        "adstudio.spotify.com", "heads4-ak.spotify.com.edgesuite.net",

        // ════════════════════════════════════════════════════════════════
        // OEM CUSTOM OS AD & TELEMETRY DOMAINS
        // Covers system-level ads injected by pre-installed OEM apps that
        // bypass standard ad-network blocklists entirely.
        // ════════════════════════════════════════════════════════════════

        // ── MIUI / HyperOS (Xiaomi · Redmi · POCO) ──────────────────────
        // GetApps store ads, Mi Browser ads, Mi Video ads, MIUI system ad SDK
        "ad.xiaomi.com", "ads.xiaomi.com", "api.ad.xiaomi.com",
        "sdkconfig.ad.xiaomi.com", "sdkapp.uve.weibo.com",
        "ad.intl.xiaomi.com", "api.ad.intl.xiaomi.com", "sdkconfig.ad.intl.xiaomi.com",
        "globalapi.ad.xiaomi.com", "tracking.miui.com", "tracking.intl.miui.com",
        "data.mistat.xiaomi.com", "mistat.xiaomi.com", "mistat.intl.xiaomi.com",
        "resolver.msg.xiaomi.net",  // MIUI ad resolver
        "specials.m.mi.com",        // Mi special offers / promo ads
        "ad.market.xiaomi.com",     // GetApps in-store ads
        "adservice.global.xiaomi.com",

        // ── One UI (Samsung) ─────────────────────────────────────────────
        // Galaxy Store ads, Samsung Internet sponsored content, Samsung TV ads
        "samsungads.com", "adins.samsung.com", "ads.samsung.com",
        "adservice.samsung.com", "samsungacr.com",
        "analytics.samsung.com", "config.samsungdm.com",
        "log-config.samsungdm.com", "cdn.samsungdm.com",
        "global.adsafeprotected.com", // Samsung Internet ad verification
        "gtm.samsung.com",            // Samsung tag manager (ad pixels)
        "launchmetrics.sec.samsung.com",
        "samsungcloud.com.edgekey.net", // Samsung CDN for sponsored banners
        "sp.samsungdm.com",            // Samsung DM ad scheduler

        // ── OxygenOS / ColorOS (OnePlus · OPPO · Realme) ─────────────────
        // Merged OPPO/OnePlus ad stack after BBK acquisition
        "ad.coloros.com", "ads.coloros.com", "adservice.coloros.com",
        "stat.coloros.com", "tracking.coloros.com",
        "ads.oppo.com", "adservice.oppo.com", "tracking.oppo.com",
        "stat.oppo.com", "log.oppo.com",
        "ad.heytap.com", "ads.heytap.com",   // HeyTap (OPPO cloud ad SDK)
        "datastat.heytap.com", "stat.heytap.com",
        "adsfs.oppomobile.com",               // OPPO mobile ad file server
        "log.nearme.com.cn",                  // ColorOS analytics

        // ── Realme UI (Realme) ────────────────────────────────────────────
        "ads.realme.com", "adservice.realme.com",
        "log.realme.com", "stat.realme.com", "tracking.realme.com",
        "ad.realmemobile.com", "push.realme.com",

        // ── Funtouch OS / OriginOS (Vivo) ────────────────────────────────
        "ads.vivo.com.cn", "api.ad.vivo.com.cn", "sdkconfig.ad.vivo.com",
        "ad.vivo.com", "ads.vivoglobal.com",
        "tracking.vivo.com.cn", "stat.vivo.com.cn",
        "log.vivo.com.cn", "adservice.vivo.com.cn",
        "intad.vivo.com.cn",                   // Vivo international ad endpoint
        "vivoad.vivoglobal.com",

        // ── Hello UI / Moto My UX (Motorola · Lenovo) ────────────────────
        "ads.motorola.com", "adservice.motorola.com",
        "moto-adservice.motorola.com", "analytics.motorola.com",
        "tracking.motorola.com", "log.motorola.com",
        "ads.lenovo.com", "adservice.lenovo.com", "analytics.lenovo.com",

        // ── MagicOS (Honor) ───────────────────────────────────────────────
        "ad.hihonor.com", "ads.hihonor.com", "adservice.hihonor.com",
        "analytics.hihonor.com", "stat.hihonor.com", "log.hihonor.com",
        "appadver.hihonor.com",

        // ── EMUI (Huawei) ─────────────────────────────────────────────────
        // AppGallery banner ads, Petal Search sponsored, HMS ad SDK
        "ad.hicloud.com", "adservice.hicloud.com",
        "adservice.cloud.huawei.com", "hwstaticthumb.hicloud.com",
        "appadver.hicloud.com", "analytics.hicloud.com",
        "pps.hicloud.com",           // Huawei push used for promoted content
        "ads.petal.search",          // Petal Search sponsored results
        "adservice.cloud.dbankcloud.com",
        "adscdn.dbankcloud.com",
        "log.hicloud.com", "logservice.hicloud.com",

        // ── ZenUI (ASUS) ──────────────────────────────────────────────────
        "ads.asus.com", "adservice.asus.com", "analytics.asus.com",
        "tracking.asus.com", "log.asus.com",
        "adsupply.asus.com",

        // ── XOS / HiOS (Tecno · Infinix · Itel — Transsion) ──────────────
        // Palmsplay store ads, preloaded app promotion
        "ads.transsion.com", "adservice.transsion.com", "tracking.transsion.com",
        "stat.transsion.com", "log.transsion.com",
        "ads.tecno.com", "adservice.tecno.com", "analytics.tecno.com",
        "ads.infinixmobility.com", "adservice.infinixmobility.com",
        "analytics.infinixmobility.com",
        "palmsplay.com",             // Transsion app store ad delivery
        "cdn.palmsplay.com",
        "sdklog.transsion.com", "sdkconfig.transsion.com",

        // ── Nothing OS (Nothing) ──────────────────────────────────────────
        "ads.nothing.tech", "analytics.nothing.tech", "tracking.nothing.tech",
        "log.nothing.tech",

        // ── Pixel UI / Stock Android (Google OEM ad surfaces) ────────────
        // Pixel Launcher promoted apps, Assistant ads, Discover feed ads
        "pagead2.googlesyndication.com", // already in list — intentional duplicate-safe
        "mobile-gtm.googleapis.com",     // Google Tag Manager (ad pixels in Pixel apps)
        "adservice.google.co.in", "adservice.google.co.uk", "adservice.google.de",
        "adservice.google.fr", "adservice.google.com.br", "adservice.google.co.jp",

        // ── Cross-OEM Shared Ad Infrastructure ───────────────────────────
        // Ad mediation SDKs embedded across multiple OEM app stores
        "global-adcolony.com", "adc3-launch.adcolony.com",
        "ads.mintegral.com", "cdn-adn.mintegral.com", "api.mintegral.com",
        "report.mintegral.com", "wm-creative.mintegral.com",
        "sg-mobileapi.mobvista.com", "api.mobvista.com",   // Mintegral CDN
        "mopub.com", "ads.mopub.com",
        "adx.ads.bigo.sg",           // BigoAds (used in Vivo/Oppo stores)
        "api.adx.ads.bigo.sg",
        "ads.kwai.net", "adservice.kwai.com",  // Kwai/Kuaishou OEM integrations
        "tracking.sigmob.com", "config.sigmob.com",  // Sigmob (China OEM ad SDK)
        "api.sigmob.com", "report.sigmob.com",
        "dev.sigmob.com",
        "adt.toutiao.com", "ad.toutiao.com",  // ByteDance OEM pre-installs
        "ss-cnd.com", "lf-codisvideo.com"    // ByteDance CDN for OEM preloaded ads
    )

    // Real-Time Intelligent Ad & Tracker Heuristic Pattern
    // Includes OEM vendor tokens so zero-day subdomains (e.g. newad.xiaomi.com,
    // promo.heytap.com) are auto-detected without needing an explicit seed entry.
    private val heuristicAdRegex = Regex(
        "(^|\\.)(" +
        // Generic ad/tracking signals
        "ad|ads|adserver|adservice|adsystem|adtrack|adverts|adnetwork|adunit|" +
        "telemetry|track|tracker|tracking|metrics|pixel|stat|stats|analytics|" +
        "banner|banners|sponsor|sponsors|popads|clicktrack|promo|promoted|" +
        "crashlytics|app-measurement|doubleclick|googlesyndication|" +
        // Global ad networks
        "admob|inmobi|applovin|unityads|vungle|chartboost|mintegral|mobvista|" +
        "branch|adjust|appsflyer|criteo|taboola|outbrain|pubmatic|" +
        "rubiconproject|openx|smartadserver|scorecardresearch|flurry|" +
        "clevertap|moengage|braze|onesignal|sentry|sigmob|bigoad|bigo|" +
        // OEM-specific vendor tokens
        "mistat|miui-ad|xiaomi-ad|heytap|coloros-ad|oppo-ad|vivo-ad|vivoad|" +
        "samsungads|samsungacr|samsungdm|hihonor-ad|hicloud-ad|" +
        "transsion-ad|palmsplay-ad|moto-ad|motorola-ad|asus-ad|" +
        "petal-ad|huawei-ad|nothing-ad" +
        ")([0-9_-]*)"
    )

    private val defaultSources = listOf(
        BlocklistSource("https://raw.githubusercontent.com/StevenBlack/hosts/master/hosts", "StevenBlack Unified Hosts"),
        BlocklistSource("https://adaway.org/hosts.txt", "AdAway Official Hosts"),
        BlocklistSource("https://pgl.yoyo.org/adservers/serverlist.php?hostformat=hosts&showintro=0&mimetype=plaintext", "Peter Lowe's Yoyo Adservers")
    )

    suspend fun initialize(context: Context) = withContext(Dispatchers.IO) {
        blockedDomains.addAll(defaultSeedDomains)

        // Seed default sources into Room database if empty
        val dao = AppDatabase.getInstance(context).dao()
        val existingSources = dao.getAllSourcesSync()
        if (existingSources.isEmpty()) {
            defaultSources.forEach { dao.insertSource(it) }
        }

        val cacheFile = File(context.filesDir, "hosts_master_cache.txt")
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

    /**
     * Evaluates domain against safe allowlist, custom whitelists, master blocklist, and heuristic AI.
     * Returns Pair<isBlocked, Reason>
     */
    fun evaluateDomain(context: Context, domain: String): Pair<Boolean, String> {
        val clean = domain.lowercase().trimEnd('.')

        // 1. Check system and user whitelist
        if (safeSystemAllowlist.contains(clean) || whitelistedDomains.contains(clean)) {
            return Pair(false, "ALLOWED")
        }

        // 2. Direct match in blocklist
        if (blockedDomains.contains(clean)) {
            return Pair(true, "BLOCKLIST")
        }

        // 3. Subdomain hierarchy check (e.g., ads.example.com -> example.com)
        var parts = clean.split(".")
        while (parts.size >= 2) {
            val candidate = parts.joinToString(".")
            if (safeSystemAllowlist.contains(candidate) || whitelistedDomains.contains(candidate)) {
                return Pair(false, "ALLOWED")
            }
            if (blockedDomains.contains(candidate)) {
                return Pair(true, "BLOCKLIST")
            }
            parts = parts.drop(1)
        }

        // 4. Intelligent Real-Time Ad & Tracker Detection
        if (AdShieldPreferences.isHeuristicAiEnabled(context) && heuristicAdRegex.containsMatchIn(clean)) {
            // Auto-block and dynamically register in rules
            blockedDomains.add(clean)
            CoroutineScope(Dispatchers.IO).launch {
                try {
                    AppDatabase.getInstance(context).dao().insertRule(
                        CustomRule(domain = clean, isBlocked = true, source = "AUTO-DETECTED")
                    )
                } catch (e: Exception) {}
            }
            return Pair(true, "AI-DETECTED")
        }

        return Pair(false, "ALLOWED")
    }

    fun isBlocked(context: Context, domain: String): Boolean {
        return evaluateDomain(context, domain).first
    }

    fun getRuleCount(): Int = blockedDomains.size

    /**
     * Syncs comprehensive host lists from all enabled blocklist sources.
     * Saves merged unique list to local cache for instant zero-lag startup.
     */
    suspend fun syncAllRemoteHosts(context: Context): Int = withContext(Dispatchers.IO) {
        val dao = AppDatabase.getInstance(context).dao()
        var sources = dao.getAllSourcesSync()
        if (sources.isEmpty()) {
            defaultSources.forEach { dao.insertSource(it) }
            sources = dao.getAllSourcesSync()
        }

        val cacheFile = File(context.filesDir, "hosts_master_cache.txt")
        val newlyFetched = HashSet<String>()

        for (source in sources) {
            if (!source.isEnabled) continue
            var sourceCount = 0
            try {
                val url = URL(source.url)
                val conn = url.openConnection() as HttpURLConnection
                conn.connectTimeout = 12000
                conn.readTimeout = 20000
                conn.setRequestProperty("User-Agent", "AdShield-Android/2.2")

                BufferedReader(InputStreamReader(conn.inputStream)).use { reader ->
                    reader.forEachLine { line ->
                        val trimmed = line.trim()
                        if (trimmed.startsWith("0.0.0.0 ") || trimmed.startsWith("127.0.0.1 ")) {
                            val parts = trimmed.split(Regex("\\s+"))
                            if (parts.size >= 2) {
                                val host = parts[1].lowercase().trim()
                                if (host != "0.0.0.0" && host != "127.0.0.1" && host != "localhost" && host.contains(".")) {
                                    newlyFetched.add(host)
                                    sourceCount++
                                }
                            }
                        } else if (!trimmed.startsWith("#") && trimmed.contains(".") && !trimmed.contains(" ") && !trimmed.contains("/")) {
                            newlyFetched.add(trimmed.lowercase())
                            sourceCount++
                        }
                    }
                }
                dao.updateSourceRuleCount(source.url, sourceCount, System.currentTimeMillis())
            } catch (e: Exception) {
                // Continue with remaining sources if one source is unreachable
            }
        }

        if (newlyFetched.isNotEmpty()) {
            blockedDomains.addAll(newlyFetched)
            cacheFile.bufferedWriter().use { writer ->
                for (domain in blockedDomains) {
                    writer.write(domain)
                    writer.newLine()
                }
            }
            AdShieldPreferences.setLastSyncTime(context, System.currentTimeMillis())
        }
        blockedDomains.size
    }
}
