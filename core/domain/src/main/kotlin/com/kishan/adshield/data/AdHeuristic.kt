package com.kishan.adshield.data

/**
 * High-precision pattern for hostnames that are *labelled* as ad/telemetry infrastructure.
 *
 * A token only counts when it is a COMPLETE DNS label (optionally with a numeric suffix, e.g.
 * "ads2.", "adserver-01."), never a prefix. So "ads.example.com" matches but "adobe.com",
 * "addons.mozilla.org", "static.example.com" or "admin.example.com" do not.
 * Brands that double as functional services (push, deep links, crash reporting dashboards...)
 * are intentionally absent - they belong in the seed list or your own rules.
 */
object AdHeuristic {
    private val regex = Regex(
        "(^|\\.)(" +
            // generic ad infrastructure
            "ads?|adserver|adservers|adservice|adservices|adsystem|adtech|adtrack|adtracking|" +
            "adnetwork|adunit|adverts?|popads|clicktrack|pagead|telemetry|" +
            "doubleclick|googlesyndication|admob|" +
            // dedicated ad / measurement networks
            "applovin|inmobi|unityads|vungle|chartboost|mintegral|mobvista|criteo|taboola|" +
            "outbrain|pubmatic|rubiconproject|smartadserver|scorecardresearch|appsflyer|" +
            "flurry|sigmob|bigoad|startapp|inner-active|smaato|ogury|tapjoy|fyber|" +
            // pop-up / pop-under / redirect networks
            "popcash|exoclick|exosrv|juicyads|adcash|clickadu|hilltopads|propellerads|adsterra|monetag|" +
            "popunder|pop-under|popup|pop-up|admaven|richpush|richads|rollerads|evadav|clickadilla|" +
            "galaksion|trafficjunky|tsyndicate|adxad|onclick|zeroredirect|deloplen|alwingulla|gloaphoo|realsrv|" +
            // OEM ad / stats labels
            "mistat|miui-ad|xiaomi-ad|coloros-ad|oppo-ad|vivo-ad|vivoad|samsungads|samsungacr|" +
            "hihonor-ad|hicloud-ad|transsion-ad|palmsplay-ad|moto-ad|motorola-ad|asus-ad|" +
            "petal-ad|huawei-ad|nothing-ad" +
            ")[0-9_-]*\\."
    )

    fun looksLikeAd(domain: String): Boolean = regex.containsMatchIn("$domain.")
}
