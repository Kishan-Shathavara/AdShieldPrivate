package com.kishan.adshield.network

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.telephony.TelephonyManager
import android.util.Log
import androidx.core.app.NotificationCompat
import com.kishan.adshield.R
import com.kishan.adshield.util.AdShieldPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Watches non-VPN internet connectivity (ignoring AdShield's own VPN interface).
 * When mobile network disappears (and Wi-Fi/Ethernet is not connected), waits for the
 * user-selected delay (default 10s), turns Airplane Mode ON, holds for the user-selected
 * duration (default 5s), and turns Airplane Mode back OFF.
 */
object NetworkResetMonitor {
    private const val TAG = "NetworkResetMonitor"
    private const val MAX_OFF_RETRIES = 2
    private const val CHANNEL_ID = "adshield_auto_reset_channel"
    private const val NOTIFICATION_ID = 2028

    val statusFlow = MutableStateFlow("Disabled")
    val isResettingFlow = MutableStateFlow(false)
    val resetStatsFlow = MutableStateFlow(0 to 0L) // Pair(resetsToday, lastResetTimestampMs)

    private val mainHandler = Handler(Looper.getMainLooper())
    private val timerToken = Any()
    private val pollToken = Any()
    private const val POLL_INTERVAL_MS = 5_000L

    @Volatile private var appContext: Context? = null
    @Volatile private var isMonitoring = false
    @Volatile private var isResetting = false
    @Volatile private var weEnabledAirplaneMode = false
    @Volatile private var activeResetMode = AdShieldPreferences.AUTO_RESET_MODE_AIRPLANE
    @Volatile private var cooldownUntilElapsedMs = 0L
    @Volatile private var consecutiveResets = 0
    @Volatile private var lastCellularValidated = true

    private var callback: ConnectivityManager.NetworkCallback? = null
    private var waitSecondsLeft = 0
    private var offSecondsLeft = 0
    private var currentIsManualTest = false

    private val pollRunnable = object : Runnable {
        override fun run() {
            if (!isMonitoring) return
            evaluateNetworkState()
            mainHandler.postDelayed(this, pollToken, POLL_INTERVAL_MS)
        }
    }

    fun syncWithPreferences(context: Context) {
        val app = context.applicationContext ?: context
        appContext = app
        com.kishan.adshield.shizuku.ShizukuManager.initialize(app)
        refreshStats(app)
        if (AdShieldPreferences.isAutoResetNetworkEnabled(app)) {
            start(app)
        } else {
            stop(app)
        }
    }

    fun refreshStats(context: Context) {
        resetStatsFlow.value =
            AdShieldPreferences.getAutoResetCountToday(context) to AdShieldPreferences.getAutoResetLastTimestamp(context)
    }

    @Synchronized
    private fun start(context: Context) {
        val app = context.applicationContext ?: context
        appContext = app
        if (isMonitoring) {
            mainHandler.post { evaluateNetworkState() }
            return
        }
        val cm = app.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return
        val request = NetworkRequest.Builder()
            .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            .addCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN)
            .build()
        val cb = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                mainHandler.post { evaluateNetworkState() }
            }

            override fun onLost(network: Network) {
                mainHandler.post { evaluateNetworkState() }
            }

            override fun onCapabilitiesChanged(network: Network, networkCapabilities: NetworkCapabilities) {
                mainHandler.post { evaluateNetworkState() }
            }

            override fun onUnavailable() {
                mainHandler.post { evaluateNetworkState() }
            }
        }
        try {
            cm.registerNetworkCallback(request, cb)
            callback = cb
            isMonitoring = true
            statusFlow.value = "Auto-reset monitoring active"
            mainHandler.removeCallbacksAndMessages(pollToken)
            mainHandler.postDelayed(pollRunnable, pollToken, POLL_INTERVAL_MS)
            mainHandler.post { evaluateNetworkState() }
        } catch (e: Exception) {
            Log.w(TAG, "Failed to register network callback: ${e.message}")
            statusFlow.value = "Monitoring failed: ${e.message}"
        }
    }

    @Synchronized
    private fun stop(context: Context) {
        val app = context.applicationContext ?: context
        mainHandler.removeCallbacksAndMessages(timerToken)
        mainHandler.removeCallbacksAndMessages(pollToken)
        callback?.let { cb ->
            try {
                val cm = app.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
                cm?.unregisterNetworkCallback(cb)
            } catch (_: Exception) {}
        }
        callback = null
        isMonitoring = false
        // Safety: if we turned Airplane Mode ON before the user disabled the toggle, finish restoring it.
        if (weEnabledAirplaneMode) {
            restoreAirplaneModeOff(app, attempt = 0)
        } else {
            isResetting = false
            isResettingFlow.value = false
            statusFlow.value = "${if (AdShieldPreferences.isAutoResetNetworkEnabled(app)) "Auto-reset enabled" else "Auto-reset disabled"}"
        }
    }

    /** Manually triggers one Airplane Mode ON -> OFF cycle using the user's selected OFF delay. */
    fun triggerManualTestReset(context: Context) {
        val app = context.applicationContext ?: context
        appContext = app
        mainHandler.post {
            if (isResetting) return@post
            if (AirplaneModeToggler.isAirplaneModeOn(app)) {
                statusFlow.value = "Airplane Mode is already ON"
                return@post
            }
            mainHandler.removeCallbacksAndMessages(timerToken)
            consecutiveResets = 0
            activateAirplaneMode(app, isManualTest = true)
        }
    }

    private fun buildSnapshot(app: Context): NetworkResetPolicy.Snapshot {
        var hasCellular = false
        var hasCellularUnvalidated = false
        var hasNonCellular = false
        val cm = app.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
        if (cm != null) {
            @Suppress("DEPRECATION")
            for (network in cm.allNetworks) {
                val caps = try { cm.getNetworkCapabilities(network) } catch (_: Exception) { null } ?: continue
                if (!caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)) continue
                if (caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN)) continue
                when {
                    caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ||
                        caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> hasNonCellular = true
                    caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> {
                        // Treat unvalidated cellular (stuck 4G / dead tower / "no internet") as dropped,
                        // unless it is explicitly a carrier captive portal (e.g. recharge page).
                        val isValidated = caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
                        val isCaptive = caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_CAPTIVE_PORTAL)
                        if (isValidated || isCaptive) {
                            hasCellular = true
                        } else {
                            hasCellularUnvalidated = true
                        }
                    }
                }
            }
        }
        lastCellularValidated = !hasCellularUnvalidated

        val simAbsent = isSimDefinitivelyAbsent(app)
        val airplaneOn = AirplaneModeToggler.isAirplaneModeOn(app)
        return NetworkResetPolicy.Snapshot(
            featureEnabled = AdShieldPreferences.isAutoResetNetworkEnabled(app),
            isResetting = isResetting,
            hasCellularInternet = hasCellular,
            hasNonCellularInternet = hasNonCellular,
            isManualAirplaneModeOn = airplaneOn && !weEnabledAirplaneMode,
            isSimDefinitivelyAbsent = simAbsent,
            nowElapsedMs = SystemClock.elapsedRealtime(),
            cooldownUntilElapsedMs = cooldownUntilElapsedMs,
            consecutiveResets = consecutiveResets
        )
    }

    private fun isSimDefinitivelyAbsent(app: Context): Boolean {
        return try {
            val tm = app.getSystemService(Context.TELEPHONY_SERVICE) as? TelephonyManager ?: return false
            val modemCount = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                tm.activeModemCount
            } else {
                @Suppress("DEPRECATION")
                tm.phoneCount
            }
            // Only treat SIM_STATE_ABSENT as definitive on single-SIM devices; dual-SIM slot 0 may be empty.
            modemCount <= 1 && tm.simState == TelephonyManager.SIM_STATE_ABSENT
        } catch (_: Exception) {
            false
        }
    }

    private fun evaluateNetworkState() {
        val app = appContext ?: return
        if (!isMonitoring || isResetting || weEnabledAirplaneMode) return

        val snap = buildSnapshot(app)
        if (snap.hasCellularInternet || snap.hasNonCellularInternet || snap.isManualAirplaneModeOn || snap.isSimDefinitivelyAbsent || !snap.featureEnabled) {
            mainHandler.removeCallbacksAndMessages(timerToken)
            waitSecondsLeft = 0
            if (snap.hasCellularInternet || snap.hasNonCellularInternet) {
                cooldownUntilElapsedMs = 0L
                consecutiveResets = 0
            }
            statusFlow.value = NetworkResetPolicy.skipReason(snap) ?: "Monitoring mobile network"
            return
        }

        if (!NetworkResetPolicy.shouldStartCountdown(snap)) {
            statusFlow.value = NetworkResetPolicy.skipReason(snap) ?: "Monitoring mobile network"
            return
        }

        if (waitSecondsLeft > 0) return // countdown already ticking

        waitSecondsLeft = AdShieldPreferences.getAutoResetWaitSec(app)
        tickWaitCountdown(app)
    }

    private fun tickWaitCountdown(app: Context) {
        val snap = buildSnapshot(app)
        if (!NetworkResetPolicy.shouldActivateAirplaneMode(snap)) {
            waitSecondsLeft = 0
            statusFlow.value = NetworkResetPolicy.skipReason(snap) ?: "Monitoring mobile network"
            return
        }

        if (waitSecondsLeft <= 0) {
            activateAirplaneMode(app, isManualTest = false)
            return
        }

        val reasonPrefix = if (lastCellularValidated) "No network" else "No internet on mobile data"
        statusFlow.value = "$reasonPrefix — Airplane Mode ON in ${waitSecondsLeft}s"
        waitSecondsLeft--
        mainHandler.postDelayed({ tickWaitCountdown(app) }, timerToken, 1_000L)
    }

    private fun activateAirplaneMode(app: Context, isManualTest: Boolean) {
        isResetting = true
        isResettingFlow.value = true
        currentIsManualTest = isManualTest
        val mode = AdShieldPreferences.getAutoResetMode(app)
        activeResetMode = mode
        val modeLabel = when (mode) {
            AdShieldPreferences.AUTO_RESET_MODE_MOBILE_DATA -> "Mobile Data"
            AdShieldPreferences.AUTO_RESET_MODE_WIFI -> "Wi-Fi"
            else -> "Airplane Mode"
        }
        statusFlow.value = "Resetting $modeLabel (turning ${if (mode == AdShieldPreferences.AUTO_RESET_MODE_AIRPLANE) "ON" else "OFF"})..."

        AirplaneModeToggler.setResetRadioState(app, mode, enableRadioOff = true) { ok, msg ->
            mainHandler.post {
                if (!ok) {
                    isResetting = false
                    isResettingFlow.value = false
                    weEnabledAirplaneMode = false
                    waitSecondsLeft = 0
                    val waitSec = AdShieldPreferences.getAutoResetWaitSec(app)
                    if (!isManualTest) {
                        cooldownUntilElapsedMs = SystemClock.elapsedRealtime() + NetworkResetPolicy.nextCooldownMs(waitSec)
                    }
                    statusFlow.value = "Reset failed: $msg"
                    return@post
                }
                weEnabledAirplaneMode = true
                offSecondsLeft = AdShieldPreferences.getAutoResetOffDelaySec(app)
                tickOffCountdown(app)
            }
        }
    }

    private fun tickOffCountdown(app: Context) {
        if (offSecondsLeft <= 0) {
            restoreAirplaneModeOff(app, attempt = 0)
            return
        }
        val modeLabel = when (activeResetMode) {
            AdShieldPreferences.AUTO_RESET_MODE_MOBILE_DATA -> "Mobile Data OFF"
            AdShieldPreferences.AUTO_RESET_MODE_WIFI -> "Wi-Fi OFF"
            else -> "Airplane Mode ON"
        }
        statusFlow.value = "$modeLabel — restoring in ${offSecondsLeft}s"
        offSecondsLeft--
        mainHandler.postDelayed({ tickOffCountdown(app) }, timerToken, 1_000L)
    }

    private fun restoreAirplaneModeOff(app: Context, attempt: Int) {
        val modeLabel = when (activeResetMode) {
            AdShieldPreferences.AUTO_RESET_MODE_MOBILE_DATA -> "Mobile Data"
            AdShieldPreferences.AUTO_RESET_MODE_WIFI -> "Wi-Fi"
            else -> "Airplane Mode"
        }
        statusFlow.value = "Restoring $modeLabel..."
        AirplaneModeToggler.setResetRadioState(app, activeResetMode, enableRadioOff = false) { ok, msg ->
            mainHandler.post {
                if (!ok && attempt < MAX_OFF_RETRIES) {
                    statusFlow.value = "Retrying $modeLabel restore (${attempt + 1}/$MAX_OFF_RETRIES)..."
                    mainHandler.postDelayed({ restoreAirplaneModeOff(app, attempt + 1) }, timerToken, 2_000L)
                    return@post
                }
                weEnabledAirplaneMode = false
                isResetting = false
                isResettingFlow.value = false
                waitSecondsLeft = 0
                val wasManual = currentIsManualTest
                currentIsManualTest = false
                val waitSec = AdShieldPreferences.getAutoResetWaitSec(app)
                if (!wasManual) {
                    cooldownUntilElapsedMs = SystemClock.elapsedRealtime() + NetworkResetPolicy.nextCooldownMs(waitSec)
                }
                if (ok) {
                    val now = System.currentTimeMillis()
                    if (!wasManual) {
                        AdShieldPreferences.recordAutoResetCompleted(app, now)
                        refreshStats(app)
                        consecutiveResets++
                    }
                    val time = SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date(now))
                    statusFlow.value = if (wasManual) {
                        "Test reset done at $time"
                    } else if (consecutiveResets >= NetworkResetPolicy.MAX_CONSECUTIVE_RESETS) {
                        "Paused after ${NetworkResetPolicy.MAX_CONSECUTIVE_RESETS} resets (last at $time)"
                    } else {
                        "Network reset done at $time"
                    }
                    if (!wasManual) {
                        postResetNotification(app, time, AdShieldPreferences.getAutoResetCountToday(app))
                    }
                    // Re-check after cooldown so dead zones retry politely up to MAX_CONSECUTIVE_RESETS.
                    if (isMonitoring && !wasManual && consecutiveResets < NetworkResetPolicy.MAX_CONSECUTIVE_RESETS) {
                        mainHandler.postDelayed({ evaluateNetworkState() }, timerToken, NetworkResetPolicy.nextCooldownMs(waitSec))
                    }
                } else {
                    statusFlow.value = "Could not restore $modeLabel: $msg"
                }
            }
        }
    }

    private fun postResetNotification(app: Context, timeStr: String, countToday: Int) {
        if (!AdShieldPreferences.isAutoResetNotifyEnabled(app)) return
        try {
            val nm = app.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
            nm.createNotificationChannel(
                NotificationChannel(CHANNEL_ID, "Auto Reset Network", NotificationManager.IMPORTANCE_LOW).apply {
                    description = "Quiet log of automatic Airplane Mode network resets"
                    setShowBadge(false)
                }
            )
            val n = NotificationCompat.Builder(app, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_stat_adshield)
                .setContentTitle("Network auto-reset completed")
                .setContentText("Cycled Airplane Mode at $timeStr ($countToday today)")
                .setPriority(NotificationCompat.PRIORITY_LOW)
                .setSilent(true)
                .setAutoCancel(true)
                .build()
            nm.notify(NOTIFICATION_ID, n)
        } catch (e: Exception) {
            Log.w(TAG, "postResetNotification failed: ${e.message}")
        }
    }
}
