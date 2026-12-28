package com.kishan.adshield

import com.kishan.adshield.data.BlocklistManager
import com.kishan.adshield.util.UpdateChecker
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ErrorHandlingModelsTest {

    @Test fun syncReportStoresPerFeedCounts() {
        val report = BlocklistManager.SyncReport(totalRules = 50_000, succeeded = 3, failed = 1)
        assertEquals(50_000, report.totalRules)
        assertEquals(3, report.succeeded)
        assertEquals(1, report.failed)
    }

    @Test fun updateCheckerHandlesMissingTagSafely() {
        val result = UpdateChecker.parseReleaseJson("""{"name": "empty"}""", currentVersionCode = 100)
        assertTrue(result is UpdateChecker.CheckResult.Error)
        assertEquals("No release tag found", (result as UpdateChecker.CheckResult.Error).message)
    }

    @Test fun updateCheckerReportsUpToDateWhenOlderOrEqual() {
        val json = """{"tag_name": "build-10", "name": "AdShield Private v3.4.0 (build-10)"}"""
        val result = UpdateChecker.parseReleaseJson(json, currentVersionCode = 110)
        assertTrue(result is UpdateChecker.CheckResult.UpToDate)
        assertEquals("build-10", (result as UpdateChecker.CheckResult.UpToDate).tagName)
    }

    @Test fun updateCheckerHandlesReleaseWithoutAssets() {
        val json = """{"tag_name": "build-20", "name": "AdShield Private v3.4.0 (build-20)", "assets": []}"""
        val result = UpdateChecker.parseReleaseJson(json, currentVersionCode = 110)
        assertTrue(result is UpdateChecker.CheckResult.UpdateAvailable)
        val avail = result as UpdateChecker.CheckResult.UpdateAvailable
        assertEquals(null, avail.apkApiUrl)
        assertEquals(0L, avail.apkSizeBytes)
    }
}
