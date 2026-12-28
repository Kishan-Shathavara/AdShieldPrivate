package com.kishan.adshield.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OemAdPackagesTest {

    @Test fun detectsMajorOemBrands() {
        assertEquals("xiaomi", OemAdPackages.brandKeyFor("Xiaomi", "POCO"))
        assertEquals("xiaomi", OemAdPackages.brandKeyFor("Xiaomi", "Redmi"))
        assertEquals("samsung", OemAdPackages.brandKeyFor("Samsung", "samsung"))
        assertEquals("oppo", OemAdPackages.brandKeyFor("OnePlus", "OnePlus"))
        assertEquals("oppo", OemAdPackages.brandKeyFor("realme", "realme"))
        assertEquals("vivo", OemAdPackages.brandKeyFor("vivo", "iQOO"))
        assertNull(OemAdPackages.brandKeyFor("Google", "google"))
    }

    @Test fun returnsXiaomiAdPackagesForPoco() {
        val list = OemAdPackages.forDevice("Xiaomi", "POCO")
        assertTrue(list.any { it.packageName == "com.miui.msa.global" })
        assertTrue(list.all { it.brandKey == "xiaomi" })
    }

    @Test fun packageNamesAreValidAndUnique() {
        val pkgRegex = Regex("""^[a-zA-Z0-9._]{3,150}$""")
        val names = OemAdPackages.ALL.map { it.packageName }
        assertEquals(names.size, names.toSet().size)
        for (name in names) {
            assertTrue("Invalid package name: $name", pkgRegex.matches(name))
        }
    }
}
