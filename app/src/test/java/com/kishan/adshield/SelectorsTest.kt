package com.kishan.adshield

import com.kishan.adshield.accessibility.Selectors
import org.junit.Assert.*
import org.junit.Test

class SelectorsTest {

    @Test
    fun defaultContainsModernYouTubeAndInterstitialSelectors() {
        val def = Selectors.DEFAULT
        assertTrue(def.skipIds.contains("com.google.android.youtube:id/skip_ad_button_text"))
        assertTrue(def.skipIds.contains("com.google.android.youtube:id/ad_skip_button_modern"))
        assertTrue(def.skipIds.contains("com.google.android.youtube:id/skip_ad_renderable"))
        assertTrue(def.skipTexts.contains("Skip ad"))
        assertTrue(def.skipTexts.contains("Passer l'annonce"))

        assertTrue(def.adIndicatorIds.contains("com.google.android.youtube:id/ad_countdown_text"))
        assertTrue(def.adIndicatorIds.contains("com.google.android.youtube:id/player_ad_progress_text"))
        assertTrue(def.adIndicatorTextsYoutube.contains("Sponsored"))

        assertTrue(def.interstitialCloseIds.contains("close_button"))
        assertTrue(def.interstitialCloseIds.contains("com.google.android.gms:id/close_button"))
        assertTrue(def.interstitialCloseTexts.contains("✕"))
        assertTrue(def.interstitialCloseTexts.contains("Close"))
    }

    @Test
    fun isSupportedRespectsFlagsAndExclusions() {
        // Media packages always supported
        assertTrue(Selectors.isSupported("com.google.android.youtube", metaEnabled = false, interstitialEnabled = false))
        assertTrue(Selectors.isSupported("com.spotify.music", metaEnabled = false, interstitialEnabled = false))

        // Third party app not supported when interstitialEnabled is false
        assertFalse(Selectors.isSupported("com.king.candycrushsaga", metaEnabled = false, interstitialEnabled = false))

        // Third party app IS supported when interstitialEnabled is true
        assertTrue(Selectors.isSupported("com.king.candycrushsaga", metaEnabled = false, interstitialEnabled = true))

        // Meta apps only supported when metaEnabled is true
        assertFalse(Selectors.isSupported("com.instagram.android", metaEnabled = false, interstitialEnabled = false))
        assertTrue(Selectors.isSupported("com.instagram.android", metaEnabled = true, interstitialEnabled = false))

        // Critical system packages and keyboards are NEVER supported even when interstitialEnabled is true
        assertFalse(Selectors.isSupported("com.android.systemui", metaEnabled = true, interstitialEnabled = true))
        assertFalse(Selectors.isSupported("com.android.settings", metaEnabled = true, interstitialEnabled = true))
        assertFalse(Selectors.isSupported("com.google.android.inputmethod.latin", metaEnabled = true, interstitialEnabled = true))
        assertFalse(Selectors.isSupported("com.kishan.adshield", metaEnabled = true, interstitialEnabled = true))
        assertFalse(Selectors.isSupported(null, metaEnabled = true, interstitialEnabled = true))
    }

    @Test
    fun parseCustomJsonWithInterstitialKeys() {
        val json = """
            {
                "interstitialCloseIds": ["custom_close_id"],
                "interstitialCloseTexts": ["Skip This"],
                "skipTexts": ["Skip It"]
            }
        """.trimIndent()

        val parsed = Selectors.parse(json)
        assertNotNull(parsed)
        parsed!!
        assertTrue(parsed.interstitialCloseIds.contains("custom_close_id"))
        assertTrue(parsed.interstitialCloseTexts.contains("Skip This"))
        assertTrue(parsed.skipTexts.contains("Skip It"))
        // Missing keys fall back to defaults
        assertEquals(Selectors.DEFAULT.skipIds, parsed.skipIds)
    }

    @Test
    fun parseRejectsUnsafeRemoteActionTexts() {
        val maliciousJson = """
            {
                "interstitialCloseTexts": ["Pay", "Allow", "Confirm", "Send", "Delete", "Close Ad"],
                "closeTexts": ["Buy Now", "Dismiss"],
                "blockTexts": ["Approve"],
                "continueTexts": ["Install"],
                "cancelTexts": ["Transfer"]
            }
        """.trimIndent()

        val parsed = Selectors.parse(maliciousJson)!!
        assertEquals(listOf("Close Ad"), parsed.interstitialCloseTexts)
        assertEquals(listOf("Dismiss"), parsed.closeTexts)
        assertEquals(Selectors.DEFAULT.blockTexts, parsed.blockTexts)
        assertEquals(Selectors.DEFAULT.continueTexts, parsed.continueTexts)
        assertEquals(Selectors.DEFAULT.cancelTexts, parsed.cancelTexts)
    }
}
