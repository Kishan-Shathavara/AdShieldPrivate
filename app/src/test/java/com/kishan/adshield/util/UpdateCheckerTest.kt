package com.kishan.adshield.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UpdateCheckerTest {

    @Test fun parsesBuildNumberFromCiTag() {
        assertEquals(42, UpdateChecker.parseBuildNumber("build-42"))
        assertEquals(1, UpdateChecker.parseBuildNumber("BUILD-1"))
        assertNull(UpdateChecker.parseBuildNumber("v3.4.0"))
        assertNull(UpdateChecker.parseBuildNumber(""))
    }

    @Test fun comparesVersionCodeCorrectly() {
        assertTrue(UpdateChecker.isNewerRelease("build-10", currentVersionCode = 105))
        assertFalse(UpdateChecker.isNewerRelease("build-5", currentVersionCode = 105))
        assertFalse(UpdateChecker.isNewerRelease("build-3", currentVersionCode = 105))
        assertFalse(UpdateChecker.isNewerRelease("unknown-tag", currentVersionCode = 105))
    }

    @Test fun parsesSha256AndSanitizesFileName() {
        val hash = "a".repeat(64)
        val notes = "- **SHA-256:** `$hash`\nMore text"
        assertEquals(hash, UpdateChecker.parseSha256FromNotes(notes))
        assertNull(UpdateChecker.parseSha256FromNotes("No hash here"))
        assertEquals("AdShield-Private-v3.4.0.apk", UpdateChecker.sanitizeApkFileName("../AdShield-Private-v3.4.0.apk"))
        assertEquals("app.apk", UpdateChecker.sanitizeApkFileName("app"))
    }

    @Test fun parsesPrivateReleaseAssetApiUrl() {
        val hash = "b".repeat(64)
        val json = """
            {
              "tag_name": "build-50",
              "name": "AdShield Private v3.4.0 (build-50)",
              "html_url": "https://github.com/Kishan-Shathavara/AdShieldPrivate/releases/tag/build-50",
              "body": "- **SHA-256:** `$hash`",
              "assets": [
                {
                  "name": "AdShield-Private-v3.4.0-build-50.apk",
                  "url": "https://api.github.com/repos/Kishan-Shathavara/AdShieldPrivate/releases/assets/12345",
                  "browser_download_url": "https://github.com/Kishan-Shathavara/AdShieldPrivate/releases/download/build-50/AdShield.apk",
                  "size": 5242880
                }
              ]
            }
        """.trimIndent()

        val result = UpdateChecker.parseReleaseJson(json, currentVersionCode = 120)
        assertTrue(result is UpdateChecker.CheckResult.UpdateAvailable)
        val avail = result as UpdateChecker.CheckResult.UpdateAvailable
        assertEquals("build-50", avail.tagName)
        assertEquals("AdShield-Private-v3.4.0-build-50.apk", avail.apkName)
        assertEquals(
            "https://api.github.com/repos/Kishan-Shathavara/AdShieldPrivate/releases/assets/12345",
            avail.apkApiUrl
        )
        assertEquals(5242880L, avail.apkSizeBytes)
        assertEquals(hash, avail.expectedSha256)
    }
}
