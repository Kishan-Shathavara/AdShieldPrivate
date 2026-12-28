package com.kishan.adshield.data

/**
 * Curated, reversible OEM ad/telemetry system packages that can optionally be disabled
 * via Shizuku (`pm disable-user --user 0 <pkg>`). Safe to leave untouched when Shizuku
 * isn't available.
 */
object OemAdPackages {

    data class OemPackage(
        val packageName: String,
        val label: String,
        val brandKey: String,
        val note: String
    )

    val ALL: List<OemPackage> = listOf(
        // Xiaomi / Redmi / POCO (MIUI / HyperOS)
        OemPackage("com.miui.msa.global", "MIUI System Ads (msa)", "xiaomi", "Primary system UI ad service on MIUI/HyperOS."),
        OemPackage("com.miui.analytics", "MIUI Analytics", "xiaomi", "Xiaomi telemetry and ad tracking daemon."),
        OemPackage("com.miui.systemAdSolution", "MIUI System Ad Solution", "xiaomi", "Legacy/China ROM ad recommendation service."),
        // Samsung (One UI)
        OemPackage("com.samsung.android.rubin.app", "Samsung Customization Service", "samsung", "Ad/personalization profiling service."),
        OemPackage("com.samsung.android.app.spage", "Samsung Free / Daily", "samsung", "Promotional feed panel on One UI launcher."),
        // OPPO / realme / OnePlus (ColorOS / Realme UI)
        OemPackage("com.heytap.msa", "HeyTap System Ads", "oppo", "ColorOS/Realme UI system ad service."),
        OemPackage("com.oppo.oppoportal", "OPPO Portal Recommendations", "oppo", "Promotional portal / app recommendation service."),
        // vivo / iQOO (Funtouch / OriginOS)
        OemPackage("com.vivo.apprecommend", "vivo App Recommendations", "vivo", "System folder & store ad recommendation helper."),
        OemPackage("com.bbk.iqoo.logsystem", "vivo/iQOO Telemetry", "vivo", "Background analytics & diagnostic reporter.")
    )

    fun brandKeyFor(manufacturer: String, brand: String): String? {
        val m = "${manufacturer.lowercase()} ${brand.lowercase()}"
        return when {
            listOf("xiaomi", "redmi", "poco").any { it in m } -> "xiaomi"
            "samsung" in m -> "samsung"
            listOf("oppo", "realme", "oneplus").any { it in m } -> "oppo"
            listOf("vivo", "iqoo").any { it in m } -> "vivo"
            else -> null
        }
    }

    fun forDevice(manufacturer: String, brand: String): List<OemPackage> {
        val key = brandKeyFor(manufacturer, brand) ?: return ALL
        return ALL.filter { it.brandKey == key }
    }
}
