package com.kishan.adshield.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BankingAppsTest {

    @Test fun includesCredAndMajorUpiApps() {
        assertTrue("com.dreamplug.androidapp" in BankingApps.KNOWN_PACKAGES)
        assertTrue("com.phonepe.app" in BankingApps.KNOWN_PACKAGES)
        assertTrue("com.google.android.apps.nbu.paisa.user" in BankingApps.KNOWN_PACKAGES)
        assertTrue("net.one97.paytm" in BankingApps.KNOWN_PACKAGES)
        assertTrue("in.org.npci.upiapp" in BankingApps.KNOWN_PACKAGES)
    }

    @Test fun allPackageNamesAreValid() {
        val pkgRegex = Regex("""^[a-zA-Z0-9._]{3,150}$""")
        for (pkg in BankingApps.KNOWN_PACKAGES) {
            assertTrue("Invalid package name: $pkg", pkgRegex.matches(pkg))
        }
    }

    @Test fun findInstalledReturnsOnlyMatches() {
        val installed = setOf(
            "com.dreamplug.androidapp",
            "com.phonepe.app",
            "com.example.game"
        )
        assertEquals(
            setOf("com.dreamplug.androidapp", "com.phonepe.app"),
            BankingApps.findInstalled(installed)
        )
    }
}
