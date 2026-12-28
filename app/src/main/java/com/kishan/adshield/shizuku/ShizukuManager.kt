package com.kishan.adshield.shizuku

import android.content.ComponentName
import android.content.Context
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.util.Log
import com.kishan.adshield.BuildConfig
import com.kishan.adshield.network.AirplaneModeToggler
import com.kishan.adshield.util.AdShieldPreferences
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import rikka.shizuku.Shizuku
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.coroutines.resume

/**
 * Optional Shizuku integration layer. Every call safely degrades when Shizuku is not
 * installed, not running, or permission is not granted — nothing in AdShield depends on it.
 */
object ShizukuManager {
    private const val TAG = "ShizukuManager"
    const val SHIZUKU_PACKAGE = "moe.shizuku.privileged.api"
    const val SHIZUKU_DOWNLOAD_URL = "https://github.com/RikkaApps/Shizuku/releases/latest"
    private const val REQUEST_CODE_PERMISSION = 4201
    private const val BIND_TIMEOUT_MS = 6_000L

    enum class State {
        NOT_RUNNING,
        NEEDS_PERMISSION,
        READY
    }

    val stateFlow = MutableStateFlow(State.NOT_RUNNING)
    val installedFlow = MutableStateFlow(false)
    val autoApplyStatusFlow = MutableStateFlow<String?>(null)

    @Volatile private var appContext: Context? = null
    private val mainHandler = Handler(Looper.getMainLooper())
    private val listenersRegistered = AtomicBoolean(false)
    private val autoAppliedOnce = AtomicBoolean(false)

    private val binderReceivedListener = Shizuku.OnBinderReceivedListener {
        refreshState()
    }

    private val binderDeadListener = Shizuku.OnBinderDeadListener {
        stateFlow.value = State.NOT_RUNNING
    }

    private val permissionResultListener =
        Shizuku.OnRequestPermissionResultListener { requestCode, grantResult ->
            if (requestCode == REQUEST_CODE_PERMISSION) {
                val ctx = appContext
                val enabled = ctx != null && AdShieldPreferences.isShizukuSupportEnabled(ctx)
                stateFlow.value = if (enabled && grantResult == PackageManager.PERMISSION_GRANTED) {
                    State.READY
                } else if (enabled) {
                    State.NEEDS_PERMISSION
                } else {
                    State.NOT_RUNNING
                }
            }
        }

    fun isShizukuAppInstalled(context: Context): Boolean = try {
        context.packageManager.getPackageInfo(SHIZUKU_PACKAGE, 0)
        true
    } catch (_: Exception) {
        false
    }

    fun initialize(context: Context? = null) {
        if (context != null) appContext = context.applicationContext ?: context
        if (listenersRegistered.compareAndSet(false, true)) {
            try {
                Shizuku.addBinderReceivedListenerSticky(binderReceivedListener)
                Shizuku.addBinderDeadListener(binderDeadListener)
                Shizuku.addRequestPermissionResultListener(permissionResultListener)
            } catch (e: Throwable) {
                Log.w(TAG, "Shizuku listeners init failed: ${e.message}")
            }
        }
        refreshState()
    }

    fun refreshState(context: Context? = null): State {
        if (context != null) appContext = context.applicationContext ?: context
        val ctx = appContext
        val installed = if (ctx != null) isShizukuAppInstalled(ctx) else installedFlow.value
        installedFlow.value = installed

        // Master toggle OFF or Shizuku app not installed -> operate 100% normally.
        if (ctx != null && (!AdShieldPreferences.isShizukuSupportEnabled(ctx) || !installed)) {
            stateFlow.value = State.NOT_RUNNING
            return State.NOT_RUNNING
        }

        val next = try {
            when {
                !Shizuku.pingBinder() -> State.NOT_RUNNING
                Shizuku.isPreV11() -> State.NOT_RUNNING
                Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED -> State.READY
                else -> State.NEEDS_PERMISSION
            }
        } catch (_: Throwable) {
            State.NOT_RUNNING
        }
        stateFlow.value = next
        return next
    }

    fun isReady(context: Context? = null): Boolean = refreshState(context) == State.READY

    fun requestPermission(): Boolean {
        return try {
            if (!Shizuku.pingBinder() || Shizuku.isPreV11()) return false
            if (Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED) {
                stateFlow.value = State.READY
                return true
            }
            Shizuku.requestPermission(REQUEST_CODE_PERMISSION)
            true
        } catch (e: Throwable) {
            Log.w(TAG, "Shizuku requestPermission failed: ${e.message}")
            false
        }
    }

    // ------------------------------------------------------------------ typed privileged actions

    fun setAirplaneMode(
        context: Context,
        enable: Boolean,
        onResult: (success: Boolean, message: String) -> Unit
    ) {
        val app = context.applicationContext ?: context
        invokeAsync(app, action = { remote ->
            val cmdOk = remote.setAirplaneMode(enable)
            var matched = AirplaneModeToggler.isAirplaneModeOn(app) == enable
            var checks = 0
            while (!matched && checks < 8) {
                Thread.sleep(150)
                matched = AirplaneModeToggler.isAirplaneModeOn(app) == enable
                checks++
            }
            if (cmdOk || matched) true to "Shizuku toggled Airplane Mode ${if (enable) "ON" else "OFF"}"
            else false to "Shizuku command did not change Airplane Mode"
        }, onResult = onResult)
    }

    fun setMobileData(
        context: Context,
        enable: Boolean,
        onResult: (success: Boolean, message: String) -> Unit
    ) {
        invokeAsync(context, action = { remote ->
            val ok = remote.setMobileData(enable)
            if (ok) true to "Shizuku toggled Mobile Data ${if (enable) "ON" else "OFF"}"
            else false to "Shizuku mobile data command failed"
        }, onResult = onResult)
    }

    fun setWifiEnabled(
        context: Context,
        enable: Boolean,
        onResult: (success: Boolean, message: String) -> Unit
    ) {
        invokeAsync(context, action = { remote ->
            val ok = remote.setWifiEnabled(enable)
            if (ok) true to "Shizuku toggled Wi-Fi ${if (enable) "ON" else "OFF"}"
            else false to "Shizuku Wi-Fi command failed"
        }, onResult = onResult)
    }

    suspend fun setPackageEnabled(context: Context, packageName: String, enable: Boolean): Boolean =
        invokeSuspend(context) { it.setPackageEnabled(packageName, enable) } ?: false

    suspend fun isPackageDisabled(context: Context, packageName: String): Boolean =
        invokeSuspend(context) { it.isPackageDisabled(packageName) } ?: false

    suspend fun grantWriteSecureSettings(context: Context): Boolean =
        invokeSuspend(context) { it.grantWriteSecureSettings(context.packageName) } ?: false

    suspend fun setPrivateDnsMode(context: Context, mode: String): Boolean =
        invokeSuspend(context) { it.setPrivateDnsMode(mode) } ?: false

    suspend fun exemptBatteryOptimization(context: Context): Boolean =
        invokeSuspend(context) { it.exemptBatteryOptimization(context.packageName) } ?: false

    suspend fun setBackgroundRestricted(context: Context, packageName: String, restricted: Boolean): Boolean =
        invokeSuspend(context) { it.setBackgroundRestricted(packageName, restricted) } ?: false

    suspend fun isBackgroundRestricted(context: Context, packageName: String): Boolean =
        invokeSuspend(context) { it.isBackgroundRestricted(packageName) } ?: false

    /**
     * Automatically applies AdShield's safe, non-destructive setup optimizations once when
     * the single Shizuku Support master toggle is ON and Shizuku becomes READY:
     *  - Grants WRITE_SECURE_SETTINGS (for the one-tap Ad Skipper tile)
     *  - Exempts AdShield from battery optimization + sets standby bucket to active
     *  - Switches fixed Private DNS hostname mode to opportunistic (Automatic) if conflicting
     */
    suspend fun autoApplyRecommendedFixes(context: Context): String? {
        val app = context.applicationContext ?: context
        if (!isReady(app)) return null
        if (!autoAppliedOnce.compareAndSet(false, true)) return autoApplyStatusFlow.value

        val applied = mutableListOf<String>()
        if (!com.kishan.adshield.accessibility.AccessibilityToggler.canWriteSecureSettings(app)) {
            if (grantWriteSecureSettings(app)) applied.add("WRITE_SECURE_SETTINGS")
        }
        val pm = app.getSystemService(Context.POWER_SERVICE) as? android.os.PowerManager
        if (pm != null && !pm.isIgnoringBatteryOptimizations(app.packageName)) {
            if (exemptBatteryOptimization(app)) applied.add("Battery exempt")
        }
        val dnsMode = try {
            android.provider.Settings.Global.getString(app.contentResolver, "private_dns_mode")
        } catch (_: Exception) { null }
        if (dnsMode == "hostname") {
            if (setPrivateDnsMode(app, "opportunistic")) applied.add("Private DNS → Automatic")
        }
        val summary = if (applied.isNotEmpty()) "Auto-applied: ${applied.joinToString(" • ")}" else null
        autoApplyStatusFlow.value = summary
        return summary
    }

    fun resetAutoApplyFlag() {
        autoAppliedOnce.set(false)
        autoApplyStatusFlow.value = null
    }

    // ------------------------------------------------------------------ binder plumbing

    private suspend fun <T> invokeSuspend(
        context: Context,
        block: (IAirplaneModeService) -> T
    ): T? = withContext(Dispatchers.IO) {
        if (!isReady()) return@withContext null
        suspendCancellableCoroutine { cont ->
            val app = context.applicationContext ?: context
            val completed = AtomicBoolean(false)
            val args = userServiceArgs(app)

            lateinit var connection: ServiceConnection
            val finish: (T?) -> Unit = { value ->
                if (completed.compareAndSet(false, true)) {
                    mainHandler.removeCallbacksAndMessages(connection)
                    try { Shizuku.unbindUserService(args, connection, true) } catch (e: Throwable) {
                        Log.w(TAG, "unbindUserService failed: ${e.message}")
                    }
                    if (cont.isActive) cont.resume(value)
                }
            }

            connection = object : ServiceConnection {
                override fun onServiceConnected(name: ComponentName?, service: IBinder?) {
                    if (service == null || !service.pingBinder()) {
                        finish(null)
                        return
                    }
                    Thread({
                        val res = try {
                            block(IAirplaneModeService.Stub.asInterface(service))
                        } catch (e: Throwable) {
                            Log.w(TAG, "Shizuku remote call failed: ${e.message}")
                            null
                        }
                        finish(res)
                    }, "adshield-shizuku-call").apply { isDaemon = true }.start()
                }

                override fun onServiceDisconnected(name: ComponentName?) {
                    finish(null)
                }
            }

            cont.invokeOnCancellation {
                if (completed.compareAndSet(false, true)) {
                    mainHandler.removeCallbacksAndMessages(connection)
                    try { Shizuku.unbindUserService(args, connection, true) } catch (e: Throwable) {
                        Log.w(TAG, "unbindUserService (cancel) failed: ${e.message}")
                    }
                }
            }

            mainHandler.postDelayed({ finish(null) }, connection, BIND_TIMEOUT_MS)
            try {
                Shizuku.bindUserService(args, connection)
            } catch (e: Throwable) {
                Log.w(TAG, "Could not bind Shizuku service: ${e.message}")
                finish(null)
            }
        }
    }

    private fun invokeAsync(
        context: Context,
        action: (IAirplaneModeService) -> Pair<Boolean, String>,
        onResult: (success: Boolean, message: String) -> Unit
    ) {
        val app = context.applicationContext ?: context
        if (!isReady()) {
            onResult(false, "Shizuku is not running or permission not granted")
            return
        }

        val completed = AtomicBoolean(false)
        val args = userServiceArgs(app)

        lateinit var connection: ServiceConnection
        val finish: (Boolean, String) -> Unit = { ok, msg ->
            if (completed.compareAndSet(false, true)) {
                mainHandler.removeCallbacksAndMessages(connection)
                try { Shizuku.unbindUserService(args, connection, true) } catch (e: Throwable) {
                    Log.w(TAG, "unbindUserService (async) failed: ${e.message}")
                }
                onResult(ok, msg)
            }
        }

        connection = object : ServiceConnection {
            override fun onServiceConnected(name: ComponentName?, service: IBinder?) {
                if (service == null || !service.pingBinder()) {
                    finish(false, "Shizuku service binder unavailable")
                    return
                }
                Thread({
                    try {
                        val (ok, msg) = action(IAirplaneModeService.Stub.asInterface(service))
                        finish(ok, msg)
                    } catch (e: Throwable) {
                        Log.w(TAG, "Shizuku remote call failed: ${e.message}")
                        finish(false, "Shizuku error: ${e.message}")
                    }
                }, "adshield-shizuku-op").apply { isDaemon = true }.start()
            }

            override fun onServiceDisconnected(name: ComponentName?) {
                finish(false, "Shizuku service disconnected")
            }
        }

        mainHandler.postDelayed({
            finish(false, "Shizuku bind timed out")
        }, connection, BIND_TIMEOUT_MS)

        try {
            Shizuku.bindUserService(args, connection)
        } catch (e: Throwable) {
            finish(false, "Could not bind Shizuku service: ${e.message}")
        }
    }

    private fun userServiceArgs(app: Context): Shizuku.UserServiceArgs =
        Shizuku.UserServiceArgs(ComponentName(app.packageName, AirplaneModeUserService::class.java.name))
            .daemon(false)
            .processNameSuffix("airplane_service")
            .debuggable(BuildConfig.DEBUG)
            .version(BuildConfig.VERSION_CODE)
}
