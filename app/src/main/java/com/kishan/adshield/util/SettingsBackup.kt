package com.kishan.adshield.util

import android.content.Context
import com.kishan.adshield.data.AppDatabase
import com.kishan.adshield.data.BlocklistManager
import com.kishan.adshield.data.BlocklistSource
import com.kishan.adshield.data.CustomRule
import com.kishan.adshield.data.HostsParser
import org.json.JSONArray
import org.json.JSONObject

/**
 * Export / import of everything you would be annoyed to lose (custom rules, feed subscriptions,
 * settings, bypassed apps). Backups are switched off in the manifest because the DNS log is private,
 * so this is the supported way to move to a new phone or survive a reinstall. DNS logs are NOT exported.
 */
object SettingsBackup {
    private const val FORMAT = "adshield-settings"
    private const val VERSION = 1

    suspend fun export(context: Context): String {
        val dao = AppDatabase.getInstance(context).dao()
        val root = JSONObject()
        root.put("format", FORMAT)
        root.put("version", VERSION)

        val rules = JSONArray()
        // Auto-detected rules are re-created by the heuristic; only keep what the user decided.
        for (r in dao.getAllRulesSync()) {
            if (r.source == "AUTO-DETECTED") continue
            rules.put(JSONObject().put("domain", r.domain).put("blocked", r.isBlocked))
        }
        root.put("rules", rules)

        val sources = JSONArray()
        for (s in dao.getAllSourcesSync()) {
            sources.put(JSONObject().put("url", s.url).put("name", s.name).put("enabled", s.isEnabled))
        }
        root.put("sources", sources)

        val p = JSONObject()
        p.put("upstreamDns", AdShieldPreferences.getUpstreamDns(context))
        p.put("customDns", AdShieldPreferences.getCustomDns(context))
        p.put("doh", AdShieldPreferences.isDohEnabled(context))
        p.put("strictDoh", AdShieldPreferences.isStrictDohEnabled(context))
        p.put("heuristic", AdShieldPreferences.isHeuristicAiEnabled(context))
        p.put("ytAutoMute", AdShieldPreferences.isYtAutoMuteEnabled(context))
        p.put("ytAdCenterBlock", AdShieldPreferences.isYtAdCenterBlockEnabled(context))
        p.put("autoStart", AdShieldPreferences.isAutoStartEnabled(context))
        p.put("notification", AdShieldPreferences.isNotificationEnabled(context))
        p.put("autoDisableAccessibility", AdShieldPreferences.isAutoDisableAccessibilityEnabled(context))
        p.put("logAllowed", AdShieldPreferences.isLogAllowedEnabled(context))
        p.put("logRetentionDays", AdShieldPreferences.getLogRetentionDays(context))
        p.put("selectorsUrl", AdShieldPreferences.getSelectorsUrl(context))
        p.put("ytShortsSkip", AdShieldPreferences.isYtShortsSkipEnabled(context))
        p.put("ytCompanionClose", AdShieldPreferences.isYtCompanionCloseEnabled(context))
        p.put("centerAdCloser", AdShieldPreferences.isCenterAdCloserEnabled(context))
        p.put("browserPopupShield", AdShieldPreferences.isBrowserPopupShieldEnabled(context))
        p.put("linkGuardian", AdShieldPreferences.isLinkGuardianEnabled(context))
        p.put("autoResetNetwork", AdShieldPreferences.isAutoResetNetworkEnabled(context))
        p.put("autoResetMode", AdShieldPreferences.getAutoResetMode(context))
        p.put("shizukuSupport", AdShieldPreferences.isShizukuSupportEnabled(context))
        p.put("autoResetWaitSec", AdShieldPreferences.getAutoResetWaitSec(context))
        p.put("autoResetOffDelaySec", AdShieldPreferences.getAutoResetOffDelaySec(context))
        p.put("autoResetNotify", AdShieldPreferences.isAutoResetNotifyEnabled(context))
        p.put("mlSensitivity", AdShieldPreferences.getMlSensitivity(context))
        p.put("metaSkip", AdShieldPreferences.isMetaSkipEnabled(context))
        p.put("bypassedApps", JSONArray(AdShieldPreferences.getBypassedApps(context).toList()))
        root.put("settings", p)
        return root.toString(2)
    }

    /** @return a short human-readable summary, or throws IllegalArgumentException for a bad file. */
    suspend fun import(context: Context, json: String): String {
        val root = try { JSONObject(json) } catch (e: Exception) { throw IllegalArgumentException("Not a valid backup file") }
        if (root.optString("format") != FORMAT) throw IllegalArgumentException("Not an AdShield settings file")

        val dao = AppDatabase.getInstance(context).dao()
        var ruleCount = 0
        var sourceCount = 0

        root.optJSONArray("rules")?.let { arr ->
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val d = HostsParser.normalize(o.optString("domain")) ?: continue
                dao.insertRule(CustomRule(domain = d, isBlocked = o.optBoolean("blocked", true), source = "USER"))
                ruleCount++
            }
        }
        root.optJSONArray("sources")?.let { arr ->
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val url = o.optString("url").trim()
                if (!AdShieldPreferences.isValidHttpsUrl(url)) continue // invalid or cleartext feeds are never accepted
                dao.insertSource(BlocklistSource(url = url, name = o.optString("name", url).ifBlank { url }, isEnabled = o.optBoolean("enabled", true)))
                sourceCount++
            }
        }
        root.optJSONObject("settings")?.let { p ->
            if (p.has("upstreamDns")) AdShieldPreferences.setUpstreamDns(context, p.optString("upstreamDns"))
            if (p.has("customDns")) AdShieldPreferences.setCustomDns(context, p.optString("customDns")) // validated
            if (p.has("doh")) AdShieldPreferences.setDohEnabled(context, p.optBoolean("doh"))
            if (p.has("strictDoh")) AdShieldPreferences.setStrictDohEnabled(context, p.optBoolean("strictDoh"))
            if (p.has("heuristic")) AdShieldPreferences.setHeuristicAiEnabled(context, p.optBoolean("heuristic"))
            if (p.has("ytAutoMute")) AdShieldPreferences.setYtAutoMuteEnabled(context, p.optBoolean("ytAutoMute"))
            if (p.has("ytAdCenterBlock")) AdShieldPreferences.setYtAdCenterBlockEnabled(context, p.optBoolean("ytAdCenterBlock"))
            if (p.has("autoStart")) AdShieldPreferences.setAutoStartEnabled(context, p.optBoolean("autoStart"))
            if (p.has("notification")) AdShieldPreferences.setNotificationEnabled(context, p.optBoolean("notification"))
            if (p.has("autoDisableAccessibility")) AdShieldPreferences.setAutoDisableAccessibilityEnabled(context, p.optBoolean("autoDisableAccessibility"))
            if (p.has("logAllowed")) AdShieldPreferences.setLogAllowedEnabled(context, p.optBoolean("logAllowed"))
            if (p.has("logRetentionDays")) AdShieldPreferences.setLogRetentionDays(context, p.optInt("logRetentionDays", 7))
            if (p.has("ytShortsSkip")) AdShieldPreferences.setYtShortsSkipEnabled(context, p.optBoolean("ytShortsSkip"))
            if (p.has("ytCompanionClose")) AdShieldPreferences.setYtCompanionCloseEnabled(context, p.optBoolean("ytCompanionClose"))
            if (p.has("centerAdCloser")) AdShieldPreferences.setCenterAdCloserEnabled(context, p.optBoolean("centerAdCloser"))
            if (p.has("browserPopupShield")) AdShieldPreferences.setBrowserPopupShieldEnabled(context, p.optBoolean("browserPopupShield"))
            if (p.has("linkGuardian")) AdShieldPreferences.setLinkGuardianEnabled(context, p.optBoolean("linkGuardian"))
            if (p.has("autoResetNetwork")) AdShieldPreferences.setAutoResetNetworkEnabled(context, p.optBoolean("autoResetNetwork"))
            if (p.has("autoResetMode")) AdShieldPreferences.setAutoResetMode(context, p.optString("autoResetMode", AdShieldPreferences.AUTO_RESET_MODE_AIRPLANE))
            if (p.has("shizukuSupport")) AdShieldPreferences.setShizukuSupportEnabled(context, p.optBoolean("shizukuSupport", false))
            if (p.has("autoResetWaitSec")) AdShieldPreferences.setAutoResetWaitSec(context, p.optInt("autoResetWaitSec", AdShieldPreferences.DEFAULT_AUTO_RESET_WAIT_SEC))
            if (p.has("autoResetOffDelaySec")) AdShieldPreferences.setAutoResetOffDelaySec(context, p.optInt("autoResetOffDelaySec", AdShieldPreferences.DEFAULT_AUTO_RESET_OFF_DELAY_SEC))
            if (p.has("autoResetNotify")) AdShieldPreferences.setAutoResetNotifyEnabled(context, p.optBoolean("autoResetNotify", true))
            if (p.has("mlSensitivity")) AdShieldPreferences.setMlSensitivity(context, p.optString("mlSensitivity", AdShieldPreferences.ML_SENSITIVITY_BALANCED))
            if (p.has("metaSkip")) AdShieldPreferences.setMetaSkipEnabled(context, p.optBoolean("metaSkip"))
            if (p.has("selectorsUrl")) AdShieldPreferences.setSelectorsUrl(context, p.optString("selectorsUrl"))
            p.optJSONArray("bypassedApps")?.let { a ->
                AdShieldPreferences.setBypassedApps(context, (0 until a.length()).map { a.optString(it) }.filter { it.isNotBlank() }.toSet())
            }
        }

        BlocklistManager.reloadCustomRules(context)
        BlocklistManager.rebuildFeeds(context)
        com.kishan.adshield.worker.BlocklistSyncWorker.runImmediateSync(context)
        return "Imported $ruleCount rules and $sourceCount feeds. Settings applied (restart the VPN to apply bypassed apps)."
    }
}
