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
}
