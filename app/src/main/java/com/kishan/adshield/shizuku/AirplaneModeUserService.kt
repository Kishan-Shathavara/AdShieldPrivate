package com.kishan.adshield.shizuku

import android.os.Build
import java.util.concurrent.TimeUnit
import kotlin.system.exitProcess

/**
 * Runs inside Shizuku's privileged shell (UID 2000) or root (UID 0) process.
 * Every method validates its inputs strictly (no arbitrary shell execution / no command injection).
 *
 * NOTE: Kept from R8 obfuscation/shrinking in `proguard-rules.pro`.
 */
@Suppress("unused")
class AirplaneModeUserService : IAirplaneModeService.Stub() {

    private val pkgRegex = Regex("""^[a-zA-Z0-9._]{3,150}$""")
    private val allowedPrivateDnsModes = setOf("off", "opportunistic")

    override fun destroy() {
        exitProcess(0)
    }

    override fun setAirplaneMode(enable: Boolean): Boolean {
        val commands = mutableListOf<String>()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            commands.add("cmd connectivity airplane-mode ${if (enable) "enable" else "disable"}")
        }
        val flag = if (enable) 1 else 0
        commands.add(
            "settings put global airplane_mode_on $flag && " +
                "am broadcast -a android.intent.action.AIRPLANE_MODE --ez state $enable"
        )
        return runFirstOk(commands)
    }

    override fun setMobileData(enable: Boolean): Boolean =
        runShell("svc data ${if (enable) "enable" else "disable"}")

    override fun setWifiEnabled(enable: Boolean): Boolean =
        runShell("svc wifi ${if (enable) "enable" else "disable"}")

    override fun setPackageEnabled(packageName: String, enable: Boolean): Boolean {
        if (!isValidPackage(packageName)) return false
        val cmd = if (enable) "pm enable --user 0 $packageName" else "pm disable-user --user 0 $packageName"
        return runShell(cmd)
    }

    override fun grantWriteSecureSettings(packageName: String): Boolean {
        if (!isValidPackage(packageName)) return false
        return runShell("pm grant $packageName android.permission.WRITE_SECURE_SETTINGS")
    }

    override fun setPrivateDnsMode(mode: String): Boolean {
        val clean = mode.lowercase().trim()
        if (clean !in allowedPrivateDnsModes) return false
        return runShell("settings put global private_dns_mode $clean")
    }

    override fun exemptBatteryOptimization(packageName: String): Boolean {
        if (!isValidPackage(packageName)) return false
        val okIdle = runShell("cmd deviceidle whitelist +$packageName")
        val okBucket = runShell("am set-standby-bucket $packageName active")
        return okIdle || okBucket
    }

    override fun setBackgroundRestricted(packageName: String, restricted: Boolean): Boolean {
        if (!isValidPackage(packageName)) return false
        val mode = if (restricted) "ignore" else "allow"
        return runShell("cmd appops set $packageName RUN_ANY_IN_BACKGROUND $mode")
    }

    override fun isPackageDisabled(packageName: String): Boolean {
        if (!isValidPackage(packageName)) return false
        val out = runShellOutput("pm list packages -d --user 0 $packageName") ?: return false
        return out.lineSequence().any { it.trim() == "package:$packageName" }
    }

    override fun isBackgroundRestricted(packageName: String): Boolean {
        if (!isValidPackage(packageName)) return false
        val out = runShellOutput("cmd appops get $packageName RUN_ANY_IN_BACKGROUND") ?: return false
        val lower = out.lowercase()
        return lower.contains("ignore") || lower.contains("deny")
    }

    private fun isValidPackage(pkg: String): Boolean = pkgRegex.matches(pkg)

    private fun runFirstOk(commands: List<String>): Boolean {
        for (cmd in commands) {
            if (runShell(cmd)) return true
        }
        return false
    }

    private fun runShell(cmd: String): Boolean {
        return try {
            val proc = ProcessBuilder("sh", "-c", cmd)
                .redirectErrorStream(true)
                .start()
            val finished = proc.waitFor(5L, TimeUnit.SECONDS)
            if (!finished) {
                proc.destroyForcibly()
                return false
            }
            proc.exitValue() == 0
        } catch (_: Throwable) {
            false
        }
    }

    private fun runShellOutput(cmd: String): String? {
        return try {
            val proc = ProcessBuilder("sh", "-c", cmd)
                .redirectErrorStream(true)
                .start()
            val out = proc.inputStream.bufferedReader().use { it.readText() }
            val finished = proc.waitFor(5L, TimeUnit.SECONDS)
            if (!finished) {
                proc.destroyForcibly()
                return null
            }
            if (proc.exitValue() == 0) out else null
        } catch (_: Throwable) {
            null
        }
    }
}
