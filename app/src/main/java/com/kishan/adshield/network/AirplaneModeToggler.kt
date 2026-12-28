package com.kishan.adshield.network

import android.content.Context
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import android.util.Log
import com.kishan.adshield.accessibility.YouTubeAdSkipService
import com.kishan.adshield.shizuku.ShizukuManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.TimeUnit

/**
 * Toggles Airplane Mode on Android 10+ using the best available mechanism:
 *  1. Root (`su`): silent, works even when the screen is off or locked.
 *  2. Shizuku (`UserService`): silent, no root needed (Android 11+ Wireless debugging),
 *     works even when the screen is off or locked.
 *  3. Accessibility Settings (via [YouTubeAdSkipService]): opens Connection & sharing /
 *     Airplane mode settings directly when the screen is unlocked.
 *
 * Note: Android 10+ forbids regular apps from sending `ACTION_AIRPLANE_MODE_CHANGED` (protected
 * broadcast), so WRITE_SECURE_SETTINGS alone cannot toggle the cellular radio reliably.
 */
object AirplaneModeToggler {
    private const val TAG = "AirplaneModeToggler"
    private const val ROOT_CMD_TIMEOUT_SEC = 5L

    enum class Method { ROOT, SHIZUKU, ACCESSIBILITY, UNAVAILABLE }

    @Volatile
    private var cachedRootAvailable: Boolean? = null

    fun isAirplaneModeOn(context: Context): Boolean = try {
        Settings.Global.getInt(context.contentResolver, Settings.Global.AIRPLANE_MODE_ON, 0) != 0
    } catch (_: Exception) {
        false
    }

    fun isScreenInteractive(context: Context): Boolean {
        val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager ?: return true
        return pm.isInteractive
    }

    /** Fast check for su binary presence without prompting the user. */
    fun hasSuBinary(): Boolean {
        cachedRootAvailable?.let { return it }
        val paths = listOf(
            "/system/bin/su",
            "/system/xbin/su",
            "/sbin/su",
            "/su/bin/su",
            "/system/app/Superuser.apk",
            "/vendor/bin/su"
        )
        val found = paths.any {
            try { File(it).exists() } catch (_: Exception) { false }
        }
        cachedRootAvailable = found
        return found
    }

    fun getActiveMethod(context: Context): Method = when {
        hasSuBinary() -> Method.ROOT
        ShizukuManager.isReady() -> Method.SHIZUKU
        YouTubeAdSkipService.instance != null -> Method.ACCESSIBILITY
        else -> Method.UNAVAILABLE
    }

    fun setAirplaneMode(
        context: Context,
        enable: Boolean,
        onResult: (success: Boolean, message: String) -> Unit
    ) {
        val app = context.applicationContext ?: context
        if (isAirplaneModeOn(app) == enable) {
            onResult(true, if (enable) "Airplane Mode already ON" else "Airplane Mode already OFF")
            return
        }

        if (hasSuBinary()) {
            // Callers invoking from IO should prefer setAirplaneModeSuspend; here we spawn safely.
            Thread({
                val ok = toggleViaRootBlocking(app, enable)
                if (ok) {
                    onResult(true, "Root toggled Airplane Mode ${if (enable) "ON" else "OFF"}")
                } else {
                    tryShizukuOrAccessibility(app, enable, onResult)
                }
            }, "adshield-airplane-root").apply { isDaemon = true }.start()
            return
        }

        tryShizukuOrAccessibility(app, enable, onResult)
    }

    /**
     * Toggles the radio for a given Auto reset network mode:
     *  - `AIRPLANE`: Root -> Shizuku -> Accessibility Settings
     *  - `MOBILE_DATA`: Root -> Shizuku (`svc data`), falling back to `AIRPLANE` if unavailable
     *  - `WIFI`: Root -> Shizuku (`svc wifi`), falling back to `AIRPLANE` if unavailable
     */
    fun setResetRadioState(
        context: Context,
        mode: String,
        enableRadioOff: Boolean,
        onResult: (success: Boolean, message: String) -> Unit
    ) {
        val app = context.applicationContext ?: context
        when (mode) {
            com.kishan.adshield.util.AdShieldPreferences.AUTO_RESET_MODE_MOBILE_DATA -> {
                val dataEnable = !enableRadioOff
                if (hasSuBinary()) {
                    Thread({
                        if (runRootShell("svc data ${if (dataEnable) "enable" else "disable"}")) {
                            onResult(true, "Root toggled Mobile Data ${if (dataEnable) "ON" else "OFF"}")
                        } else if (ShizukuManager.isReady()) {
                            ShizukuManager.setMobileData(app, dataEnable, onResult)
                        } else {
                            setAirplaneMode(app, enableRadioOff, onResult)
                        }
                    }, "adshield-root-data").apply { isDaemon = true }.start()
                } else if (ShizukuManager.isReady()) {
                    ShizukuManager.setMobileData(app, dataEnable, onResult)
                } else {
                    setAirplaneMode(app, enableRadioOff, onResult)
                }
            }
            com.kishan.adshield.util.AdShieldPreferences.AUTO_RESET_MODE_WIFI -> {
                val wifiEnable = !enableRadioOff
                if (hasSuBinary()) {
                    Thread({
                        if (runRootShell("svc wifi ${if (wifiEnable) "enable" else "disable"}")) {
                            onResult(true, "Root toggled Wi-Fi ${if (wifiEnable) "ON" else "OFF"}")
                        } else if (ShizukuManager.isReady()) {
                            ShizukuManager.setWifiEnabled(app, wifiEnable, onResult)
                        } else {
                            setAirplaneMode(app, enableRadioOff, onResult)
                        }
                    }, "adshield-root-wifi").apply { isDaemon = true }.start()
                } else if (ShizukuManager.isReady()) {
                    ShizukuManager.setWifiEnabled(app, wifiEnable, onResult)
                } else {
                    setAirplaneMode(app, enableRadioOff, onResult)
                }
            }
            else -> setAirplaneMode(app, enableRadioOff, onResult)
        }
    }

    private fun runRootShell(cmd: String): Boolean {
        return try {
            val proc = ProcessBuilder("su", "-c", cmd).redirectErrorStream(true).start()
            val finished = proc.waitFor(ROOT_CMD_TIMEOUT_SEC, TimeUnit.SECONDS)
            if (!finished) {
                proc.destroyForcibly()
                return false
            }
            proc.exitValue() == 0
        } catch (_: Exception) {
            false
        }
    }

    private fun tryShizukuOrAccessibility(
        context: Context,
        enable: Boolean,
        onResult: (Boolean, String) -> Unit
    ) {
        if (ShizukuManager.isReady()) {
            ShizukuManager.setAirplaneMode(context, enable) { ok, msg ->
                if (ok) {
                    onResult(true, msg)
                } else {
                    // Fall back to Accessibility Settings if Shizuku died mid-call.
                    tryAccessibility(context, enable) { accOk, accMsg ->
                        if (accOk) onResult(true, accMsg) else onResult(false, msg)
                    }
                }
            }
            return
        }
        tryAccessibility(context, enable, onResult)
    }

    suspend fun setAirplaneModeSuspend(context: Context, enable: Boolean): Pair<Boolean, String> =
        withContext(Dispatchers.IO) {
            val app = context.applicationContext ?: context
            if (isAirplaneModeOn(app) == enable) {
                return@withContext true to (if (enable) "Airplane Mode already ON" else "Airplane Mode already OFF")
            }
            if (hasSuBinary()) {
                if (toggleViaRootBlocking(app, enable)) {
                    return@withContext true to "Root toggled Airplane Mode ${if (enable) "ON" else "OFF"}"
                }
            }
            var result: Pair<Boolean, String> = false to "Unavailable"
            val latch = java.util.concurrent.CountDownLatch(1)
            tryShizukuOrAccessibility(app, enable) { ok, msg ->
                result = ok to msg
                latch.countDown()
            }
            val finished = try { latch.await(10, TimeUnit.SECONDS) } catch (_: InterruptedException) { false }
            if (!finished) false to "Timed out toggling Airplane Mode" else result
        }

    private fun tryAccessibility(
        context: Context,
        enable: Boolean,
        onResult: (Boolean, String) -> Unit
    ) {
        val service = YouTubeAdSkipService.instance
        if (service == null) {
            onResult(false, "Enable Accessibility Service (or root) to toggle Airplane Mode")
            return
        }
        if (!isScreenInteractive(context)) {
            onResult(false, "Screen is off — Accessibility cannot open Airplane Mode settings")
            return
        }
        service.toggleAirplaneModeTile(enable, onResult)
    }

    private fun toggleViaRootBlocking(context: Context, enable: Boolean): Boolean {
        val commands = mutableListOf<String>()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            commands.add("cmd connectivity airplane-mode ${if (enable) "enable" else "disable"}")
        }
        val flag = if (enable) 1 else 0
        commands.add(
            "settings put global airplane_mode_on $flag && " +
                "am broadcast -a android.intent.action.AIRPLANE_MODE --ez state $enable"
        )

        for (cmd in commands) {
            try {
                val proc = ProcessBuilder("su", "-c", cmd)
                    .redirectErrorStream(true)
                    .start()
                val finished = proc.waitFor(ROOT_CMD_TIMEOUT_SEC, TimeUnit.SECONDS)
                if (!finished) {
                    proc.destroyForcibly()
                    continue
                }
                if (proc.exitValue() == 0) {
                    // Wait briefly for Settings.Global to reflect the change.
                    repeat(6) {
                        if (isAirplaneModeOn(context) == enable) return true
                        Thread.sleep(150)
                    }
                }
            } catch (e: Exception) {
                Log.w(TAG, "Root airplane command failed: ${e.message}")
            }
        }
        return isAirplaneModeOn(context) == enable
    }
}
