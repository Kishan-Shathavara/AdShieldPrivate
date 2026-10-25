package com.kishan.adshield

import com.kishan.adshield.data.OemLists
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OemListsTest {

    @Test fun detectsBrandFamilies() {
        assertEquals("xiaomi", OemLists.detect("Xiaomi", "POCO")?.id)
        assertEquals("xiaomi", OemLists.detect("Xiaomi", "Redmi")?.id)
        assertEquals("samsung", OemLists.detect("samsung", "samsung")?.id)
        assertEquals("oppo", OemLists.detect("OnePlus", "OnePlus")?.id)
        assertEquals("oppo", OemLists.detect("realme", "realme")?.id)
        assertEquals("oppo", OemLists.detect("OPPO", "OPPO")?.id)
        assertEquals("vivo", OemLists.detect("vivo", "vivo")?.id)
        assertEquals("huawei", OemLists.detect("HUAWEI", "HUAWEI")?.id)
    }

    @Test fun noPresetForStockOrUnlistedBrands() {
        assertNull(OemLists.detect("Google", "google"))
        assertNull(OemLists.detect("TECNO MOBILE LIMITED", "TECNO"))
        assertNull(OemLists.detect(null, null))
        assertTrue(OemLists.hasNoDedicatedList("TECNO MOBILE LIMITED", "TECNO"))
        assertTrue(OemLists.hasNoDedicatedList("motorola", "motorola"))
        assertFalse(OemLists.hasNoDedicatedList("Google", "google"))
    }

    @Test fun everyPresetIsHttpsAndWellFormed() {
        for (p in OemLists.ALL) {
            assertTrue(p.url, p.url.startsWith("https://raw.githubusercontent.com/hagezi/dns-blocklists/main/adblock/native."))
            assertTrue(p.matchers.isNotEmpty())
            assertTrue(p.approxDomains > 0)
        }
        assertEquals(OemLists.ALL.map { it.id }.toSet().size, OemLists.ALL.size)
        assertTrue(OemLists.ALL.first { it.id == "xiaomi" }.note.contains("Mi Push"))
    }
}
