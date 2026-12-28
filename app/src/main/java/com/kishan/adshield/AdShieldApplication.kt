package com.kishan.adshield

import android.app.Application
import android.os.Build
import android.util.Log
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Local-only, zero-telemetry crash store. Keeps only the most recent uncaught stack trace
 * under `filesDir/last_crash.txt` so bugs on personal devices can be inspected without any
 * cloud crash-reporting SDK.
 */
object CrashLogStore {
    private const val FILE_NAME = "last_crash.txt"
    private const val MAX_CHARS = 32_000

    private fun file(context: android.content.Context): File =
        File(context.applicationContext.filesDir, FILE_NAME)

    fun save(context: android.content.Context, threadName: String, throwable: Throwable) {
        try {
            val sw = StringWriter()
            throwable.printStackTrace(PrintWriter(sw))
            val ts = SimpleDateFormat("yyyy-MM-dd HH:mm:ss Z", Locale.US).format(Date())
            val report = buildString {
                appendLine("Time: $ts")
                appendLine("Version: ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})")
                appendLine("Device: ${Build.MANUFACTURER} ${Build.MODEL} (Android ${Build.VERSION.RELEASE}, API ${Build.VERSION.SDK_INT})")
                appendLine("Thread: $threadName")
                appendLine()
                append(sw.toString())
            }.take(MAX_CHARS)
            file(context).writeText(report)
        } catch (_: Throwable) {
            // Never throw inside the uncaught exception handler.
        }
    }

    fun hasCrashLog(context: android.content.Context): Boolean =
        try { file(context).let { it.exists() && it.length() > 0 } } catch (_: Throwable) { false }

    fun read(context: android.content.Context): String? =
        try { file(context).takeIf { it.exists() }?.readText() } catch (_: Throwable) { null }

    fun clear(context: android.content.Context): Boolean =
        try { file(context).delete() } catch (_: Throwable) { false }
}

class AdShieldApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            try {
                Log.e("AdShieldCrash", "Uncaught exception on ${thread.name}", throwable)
                CrashLogStore.save(this, thread.name, throwable)
            } catch (_: Throwable) {
                // Delegate cleanly even if logging fails.
            }
            previous?.uncaughtException(thread, throwable)
        }
    }
}
