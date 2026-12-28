package com.kishan.adshield.data

/**
 * Optional "phone-maker ads & telemetry" feeds (HaGeZi native tracker lists, adblock syntax - all verified
 * reachable and parseable). They are aggressive by design, so the app never enables one on its own.
 */
object OemLists {

    data class Preset(
        val id: String,
        val label: String,
        val url: String,
        val approxDomains: Int,
        /** Shown next to the switch. */
        val note: String,
        /** Lower-case fragments matched against Build.MANUFACTURER + Build.BRAND. */
        val matchers: List<String>
    )

    private const val BASE = "https://raw.githubusercontent.com/hagezi/dns-blocklists/main/adblock/"

    val ALL: List<Preset> = listOf(
        Preset(
            "xiaomi", "Xiaomi / Redmi / POCO (MIUI, HyperOS)", BASE + "native.xiaomi.txt", 345,
            "Warning: this list also contains Mi Push and Mi app-store (GetApps) domains. Some apps may stop " +
                "delivering notifications and GetApps may fail. If anything breaks, switch it off.",
            listOf("xiaomi", "poco", "redmi")
        ),
        Preset(
            "samsung", "Samsung (One UI, One UI Core)", BASE + "native.samsung.txt", 200,
            "Blocks Samsung's built-in telemetry and ad endpoints. I found no obviously feature-critical names in it, but it is untested on a device.",
            listOf("samsung")
        ),
        Preset(
            "oppo", "Oppo / realme / OnePlus (ColorOS, realme UI, OxygenOS)", BASE + "native.oppo-realme.txt", 489,
            "Blocks HeyTap/ColorOS ad and telemetry endpoints. Untested on a device.",
            listOf("oppo", "realme", "oneplus")
        ),
        Preset(
            "vivo", "vivo / iQOO (Funtouch OS, OriginOS)", BASE + "native.vivo.txt", 244,
            "Blocks vivo's built-in ad and telemetry endpoints. Untested on a device.",
            listOf("vivo", "iqoo")
        ),
        Preset(
            "huawei", "Huawei (EMUI, HarmonyOS)", BASE + "native.huawei.txt", 135,
            "Blocks Huawei's built-in ad and telemetry endpoints. Untested on a device.",
            listOf("huawei")
        )
    )

    /** Brands with no dedicated list: only the built-in seed list and generic feeds apply. */
    private val NO_DEDICATED_LIST = listOf(
        "honor", "tecno", "infinix", "itel", "transsion", "motorola", "asus", "nothing", "lava", "micromax", "nokia", "hmd", "zte", "nubia", "redmagic"
    )

    /** The preset matching this phone, or null (stock Pixel, unsupported brand, custom ROM...). */
    fun detect(manufacturer: String?, brand: String?): Preset? {
        val id = "${manufacturer.orEmpty()} ${brand.orEmpty()}".lowercase()
        return ALL.firstOrNull { p -> p.matchers.any { id.contains(it) } }
    }

    fun hasNoDedicatedList(manufacturer: String?, brand: String?): Boolean {
        val id = "${manufacturer.orEmpty()} ${brand.orEmpty()}".lowercase()
        return NO_DEDICATED_LIST.any { id.contains(it) }
    }
}
