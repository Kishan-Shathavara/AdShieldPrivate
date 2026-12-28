package com.kishan.adshield.vpn

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.VpnService
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.ParcelFileDescriptor
import android.system.OsConstants
import android.util.Log
import androidx.core.app.NotificationCompat
import com.kishan.adshield.MainActivity
import com.kishan.adshield.R
import com.kishan.adshield.data.AppDatabase
import com.kishan.adshield.data.BlocklistManager
import com.kishan.adshield.data.DnsLog
import com.kishan.adshield.util.AdShieldPreferences
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import java.io.FileInputStream
import java.io.FileOutputStream
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.text.DateFormat
import java.util.Date
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

/**
 * Local DNS-sinkhole VPN. Only the fake DNS server addresses are routed into the TUN, so no
 * other traffic is touched. Blocked names get NXDOMAIN, everything else is answered from the
 * TTL-aware cache or forwarded upstream (DoH first, optional plaintext fallback).
 */
class AdBlockVpnService : VpnService() {

    companion object {
        private const val TAG = "AdBlockVpnService"
        const val ACTION_START = "com.kishan.adshield.START_VPN"
        const val ACTION_STOP = "com.kishan.adshield.STOP_VPN"
        const val ACTION_RESTART = "com.kishan.adshield.RESTART_VPN"
        const val ACTION_UPDATE_NOTIFICATION = "com.kishan.adshield.UPDATE_NOTIFICATION"
        const val ACTION_PAUSE = "com.kishan.adshield.PAUSE_VPN"
        const val ACTION_RESUME = "com.kishan.adshield.RESUME_VPN"
        const val EXTRA_PAUSE_MINUTES = "pause_minutes"
        const val CHANNEL_ID = "adshield_vpn_protection_channel"
        const val CHANNEL_ID_QUIET = "adshield_vpn_protection_channel_quiet"
        const val NOTIFICATION_ID = 2026
        const val DEFAULT_PAUSE_MINUTES = 15

        private const val MAX_PENDING_FORWARDS = 256
        private const val MAX_LOG_ROWS = 20_000

        val isRunningFlow = MutableStateFlow(false)
        val isPausedFlow = MutableStateFlow(false)
        val blockedCounter = AtomicInteger(0)
    }

    private var vpnInterface: ParcelFileDescriptor? = null
    private var loopJob: Job? = null
    // Safety net: an unexpected exception in any background task is logged instead of crashing the whole app.
    private val serviceScope = CoroutineScope(
        Dispatchers.IO + SupervisorJob() + CoroutineExceptionHandler { _, e -> Log.w(TAG, "background task failed: ${e.message}") }
    )

    // Bounded pool for upstream lookups so a burst of queries can't exhaust the shared IO dispatcher.
    private val forwardPool = Executors.newFixedThreadPool(16) { r ->
        Thread(r, "adshield-dns").apply { isDaemon = true }
    }
    private val forwardDispatcher = forwardPool.asCoroutineDispatcher()
    private val pendingForwards = AtomicInteger(0)

    private val stopping = AtomicBoolean(false)
    private val logChannel = Channel<DnsLog>(capacity = 2000, onBufferOverflow = BufferOverflow.DROP_OLDEST)
    private val appLabelCache = ConcurrentHashMap<Int, Pair<String, String>>()
    private val connectivityManager by lazy {
        getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
    }

    private val mainHandler = Handler(Looper.getMainLooper())
    @Volatile private var pausedUntil = 0L
    private val resumeRunnable = Runnable { resume() }

    // ------------------------------------------------------------------ lifecycle

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                stopVpn()
                return START_NOT_STICKY
            }
            ACTION_RESTART -> {
                if (!refreshForeground()) {
                    stopVpn()
                    return START_NOT_STICKY
                }
                restartVpn()
                return START_STICKY
            }
            ACTION_PAUSE -> {
                if (isRunningFlow.value) pause(intent.getIntExtra(EXTRA_PAUSE_MINUTES, DEFAULT_PAUSE_MINUTES))
                return START_STICKY
            }
            ACTION_RESUME -> {
                if (isRunningFlow.value) resume()
                return START_STICKY
            }
            ACTION_UPDATE_NOTIFICATION -> {
                if (isRunningFlow.value) refreshForeground()
                return START_STICKY
            }
        }
        // Start (or sticky restart with a null intent). Must enter the foreground immediately.
        if (!refreshForeground()) {
            stopVpn()
            return START_NOT_STICKY
        }
        startVpn()
        return START_STICKY
    }

    override fun onRevoke() {
        // Another VPN took over or the user revoked permission in system settings.
        stopVpn()
        super.onRevoke()
    }

    override fun onDestroy() {
        stopVpn()
        serviceScope.cancel()
        forwardPool.shutdownNow()
        logChannel.close()
        super.onDestroy()
    }

    // ------------------------------------------------------------------ notification

    private fun ensureNotificationChannels() {
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL_ID, getString(R.string.vpn_channel_name), NotificationManager.IMPORTANCE_LOW).apply {
                description = "Shows active ad-blocker status and blocked count"
                setShowBadge(false)
            }
        )
        // Used when the user turns the notification "off": Android still requires a foreground
        // notification for a VPN service, but this one is silent and has no status-bar icon.
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL_ID_QUIET, getString(R.string.vpn_channel_name) + " (minimized)", NotificationManager.IMPORTANCE_MIN).apply {
                description = "Minimized status notification required by Android"
                setShowBadge(false)
            }
        )
    }

    private fun buildNotification(contentText: String): Notification {
        ensureNotificationChannels()
        val quiet = !AdShieldPreferences.isNotificationEnabled(this)
        val paused = isPausedNow()

        val openIntent = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        fun svc(code: Int, action: String, minutes: Int? = null) = PendingIntent.getService(
            this, code,
            Intent(this, AdBlockVpnService::class.java).apply {
                this.action = action
                if (minutes != null) putExtra(EXTRA_PAUSE_MINUTES, minutes)
            },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        val b = NotificationCompat.Builder(this, if (quiet) CHANNEL_ID_QUIET else CHANNEL_ID)
            .setContentTitle(if (paused) "AdShield paused" else "AdShield AI Firewall Active")
            .setContentText(contentText)
            .setSmallIcon(R.drawable.ic_stat_adshield)
            .setContentIntent(openIntent)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setPriority(if (quiet) NotificationCompat.PRIORITY_MIN else NotificationCompat.PRIORITY_LOW)

        if (paused) {
            b.addAction(android.R.drawable.ic_media_play, "Resume now", svc(2, ACTION_RESUME))
        } else {
            b.addAction(android.R.drawable.ic_media_pause, "Pause $DEFAULT_PAUSE_MINUTES min", svc(3, ACTION_PAUSE, DEFAULT_PAUSE_MINUTES))
        }
        b.addAction(android.R.drawable.ic_menu_close_clear_cancel, "Stop", svc(1, ACTION_STOP))
        return b.build()
    }

    private fun statusText(): String {
        if (isPausedNow()) {
            val until = DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(pausedUntil))
            return "Blocking paused until $until"
        }
        val count = blockedCounter.get()
        return if (count > 0) "$count ads & trackers blocked" else "Intercepting ads & trackers in background"
    }

    /**
     * (Re)enters the foreground with the current notification. The service stays a foreground
     * service even when the user hides the notification (it just becomes minimized), so OEM
     * task killers don't treat it as a plain background service.
     */
    private fun refreshForeground(): Boolean {
        return try {
            startForeground(NOTIFICATION_ID, buildNotification(statusText()))
            true
        } catch (e: Exception) {
            // e.g. ForegroundServiceStartNotAllowedException on Android 12+ restart paths
            Log.w(TAG, "startForeground failed: ${e.message}")
            false
        }
    }

    private fun updateNotificationBlockedCount() {
        val count = blockedCounter.get()
        if (count % 5 != 0) return // throttle
        try {
            val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            manager.notify(NOTIFICATION_ID, buildNotification(statusText()))
        } catch (e: Exception) {
            Log.w(TAG, "updateNotificationBlockedCount failed: ${e.message}")
        }
    }

    // ------------------------------------------------------------------ pause / resume

    private fun isPausedNow() = System.currentTimeMillis() < pausedUntil

    private fun pause(minutes: Int) {
        val m = minutes.coerceIn(1, 24 * 60)
        pausedUntil = System.currentTimeMillis() + m * 60_000L
        isPausedFlow.value = true
        mainHandler.removeCallbacks(resumeRunnable)
        mainHandler.postDelayed(resumeRunnable, m * 60_000L)
        refreshForeground()
    }

    private fun resume() {
        pausedUntil = 0L
        isPausedFlow.value = false
        mainHandler.removeCallbacks(resumeRunnable)
        refreshForeground()
    }

    // ------------------------------------------------------------------ start / stop

    private fun startVpn() {
        if (loopJob?.isActive == true) return
        stopping.set(false)

        loopJob = serviceScope.launch {
            val app = applicationContext
            try {
                BlocklistManager.initialize(app)
            } catch (e: Exception) {
                Log.w(TAG, "blocklist init failed: ${e.message}") // keep going with whatever is loaded
            }

            val builder = Builder()
                .setSession("AdShield AI Firewall")
                .setMtu(1500)
                .setBlocking(true)      // TUN fd is non-blocking by default -> would busy-spin a CPU core
                .setMetered(false)
                // Intercept IPv4 DNS
                .addAddress("10.111.222.1", 24)
                .addDnsServer("10.111.222.2")
                .addRoute("10.111.222.2", 32)
                // Intercept IPv6 DNS (handled natively, including UDP checksums)
                .addAddress("fd00:1::1", 128)
                .addDnsServer("fd00:1::2")
                .addRoute("fd00:1::2", 128)
                .setConfigureIntent(
                    PendingIntent.getActivity(
                        app, 10, Intent(app, MainActivity::class.java),
                        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
                    )
                )

            // Prevent VPN routing loops (our own DoH / feed downloads use the real network)
            try { builder.addDisallowedApplication(packageName) } catch (_: Exception) {}
            for (pkg in AdShieldPreferences.getBypassedApps(app)) {
                try { builder.addDisallowedApplication(pkg) } catch (_: Exception) {}
            }

            val iface = try { builder.establish() } catch (e: Exception) { null }
            if (iface == null) {
                // Permission revoked / not granted: don't leave a zombie "ON" state behind.
                Log.w(TAG, "establish() returned null - VPN permission missing")
                stopVpn()
                return@launch
            }
            vpnInterface = iface
            isRunningFlow.value = true
            AdShieldPreferences.setVpnEnabled(app, true)
            com.kishan.adshield.network.NetworkResetMonitor.syncWithPreferences(app)

            val logJob = launch { runLogWriter() }
            try {
                runPacketLoop(iface)
            } finally {
                logJob.cancel()
                stopVpn() // also covers the loop dying on its own (revocation, I/O error)
            }
        }
    }

    private fun restartVpn() {
        val oldJob = loopJob
        stopping.set(true)
        try { vpnInterface?.close() } catch (_: Exception) {}
        vpnInterface = null
        serviceScope.launch {
            try { oldJob?.cancelAndJoin() } catch (_: Exception) {}
            stopping.set(false)
            startVpn()
        }
    }

    private fun stopVpn() {
        if (!stopping.compareAndSet(false, true)) return
        isRunningFlow.value = false
        isPausedFlow.value = false
        pausedUntil = 0L
        mainHandler.removeCallbacks(resumeRunnable)
        AdShieldPreferences.setVpnEnabled(applicationContext, false)
        try { vpnInterface?.close() } catch (_: Exception) {}
        vpnInterface = null
        try { stopForeground(STOP_FOREGROUND_REMOVE) } catch (_: Exception) {}
        (getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager)?.cancel(NOTIFICATION_ID)
        stopSelf()
    }

    // ------------------------------------------------------------------ packet loop

    private fun runPacketLoop(iface: ParcelFileDescriptor) {
        val fd = iface.fileDescriptor
        val input = FileInputStream(fd)
        val output = FileOutputStream(fd)
        val buffer = ByteArray(32767)
        val app = applicationContext

        while (!stopping.get()) {
            val length = try {
                input.read(buffer)
            } catch (e: Exception) {
                break
            }
            if (length < 0) break
            if (length == 0) { // should not happen in blocking mode; never spin
                try { Thread.sleep(5) } catch (_: InterruptedException) { break }
                continue
            }
            try {
                handlePacket(app, buffer, length, output)
            } catch (e: Exception) {
                Log.w(TAG, "packet error: ${e.message}")
            }
        }
    }

    private fun handlePacket(app: Context, buffer: ByteArray, length: Int, output: FileOutputStream) {
        val packet = buffer.copyOfRange(0, length)
        val parsed = DnsPacketParser.parse(packet, length) ?: return

        val paused = isPausedNow()
        val (isBlocked, reason) = if (paused) Pair(false, "ALLOWED") else BlocklistManager.evaluateDomain(app, parsed.domain)

        if (isBlocked || AdShieldPreferences.isLogAllowedEnabled(app)) {
            // The owning UID must be resolved now (the UDP socket may be gone afterwards),
            // but the expensive PackageManager label lookup is cached per UID.
            val (appName, pkgName) = resolveOriginatingApp(parsed)
            logChannel.trySend(
                DnsLog(domain = parsed.domain, appName = appName, packageName = pkgName, isBlocked = isBlocked, reason = reason)
            )
        }

        if (isBlocked) {
            blockedCounter.incrementAndGet()
            updateNotificationBlockedCount()
            writePacket(output, DnsPacketParser.buildBlockedDnsResponse(packet, parsed))
            return
        }

        val cached = DnsCache.get(parsed.domain, parsed.queryType)
        if (cached != null) {
            // Rewrite the transaction ID to match this request
            cached[0] = packet[parsed.dnsPayloadOffset]
            cached[1] = packet[parsed.dnsPayloadOffset + 1]
            writePacket(output, DnsPacketParser.wrapUdpIpResponse(parsed, cached))
            return
        }

        if (pendingForwards.get() >= MAX_PENDING_FORWARDS) {
            // Overloaded / upstream down: fail fast instead of queueing forever.
            writePacket(output, DnsPacketParser.buildServFailResponse(packet, parsed))
            return
        }
        pendingForwards.incrementAndGet()
        serviceScope.launch(forwardDispatcher) {
            try {
                forwardDnsQuery(packet, parsed, output)
            } catch (e: Exception) {
                Log.w(TAG, "forward failed: ${e.message}")
                writePacket(output, DnsPacketParser.buildServFailResponse(packet, parsed))
            } finally {
                pendingForwards.decrementAndGet()
            }
        }
    }

    private fun writePacket(output: FileOutputStream, data: ByteArray) {
        synchronized(output) {
            try { output.write(data) } catch (_: Exception) {}
        }
    }

    private fun resolveOriginatingApp(parsed: DnsPacketParser.ParsedDnsPacket): Pair<String, String> {
        return try {
            val local = DnsPacketParser.toInetSocketAddress(parsed.sourceIp, parsed.sourcePort)
            val remote = DnsPacketParser.toInetSocketAddress(parsed.destIp, parsed.destPort)
            val uid = connectivityManager.getConnectionOwnerUid(OsConstants.IPPROTO_UDP, local, remote)
            when {
                uid == android.os.Process.INVALID_UID -> Pair("App / Browser", "unknown")
                uid <= 0 -> Pair("Android System", "android")
                else -> appLabelCache.getOrPut(uid) { lookupLabel(uid) }
            }
        } catch (e: Exception) {
            Pair("App / Browser", "unknown")
        }
    }

    private fun lookupLabel(uid: Int): Pair<String, String> {
        return try {
            val pkg = packageManager.getPackagesForUid(uid)?.firstOrNull() ?: return Pair("uid:$uid", "uid:$uid")
            val label = packageManager.getApplicationLabel(packageManager.getApplicationInfo(pkg, 0)).toString()
            Pair(label, pkg)
        } catch (e: Exception) {
            Pair("App / Browser", "unknown")
        }
    }

    // ------------------------------------------------------------------ upstream

    private fun forwardDnsQuery(rawPacket: ByteArray, parsed: DnsPacketParser.ParsedDnsPacket, output: FileOutputStream) {
        val app = applicationContext
        val dnsPayload = rawPacket.copyOfRange(parsed.dnsPayloadOffset, parsed.dnsPayloadOffset + parsed.dnsPayloadLength)

        val dohUrl = if (AdShieldPreferences.isDohEnabled(app)) AdShieldPreferences.getDohUrl(app) else null
        var response: ByteArray? = null

        if (dohUrl != null) response = DohClient.query(dnsPayload, dohUrl)

        // Plaintext only when DoH is off/not applicable, or when DoH failed AND strict mode is off.
        val strict = dohUrl != null && AdShieldPreferences.isStrictDohEnabled(app)
        if (response == null && !strict) response = queryUdp(dnsPayload, AdShieldPreferences.getUpstreamDnsIp(app))

        if (response == null) {
            writePacket(output, DnsPacketParser.buildServFailResponse(rawPacket, parsed))
            return
        }
        DnsCache.put(parsed.domain, parsed.queryType, response)
        writePacket(output, DnsPacketParser.wrapUdpIpResponse(parsed, response))
    }

    private fun queryUdp(dnsPayload: ByteArray, upstreamIp: String): ByteArray? {
        var socket: DatagramSocket? = null
        return try {
            socket = DatagramSocket()
            protect(socket)
            socket.soTimeout = 3000
            val upstream = InetAddress.getByName(upstreamIp) // validated IP literal - no lookup
            socket.send(DatagramPacket(dnsPayload, dnsPayload.size, upstream, 53))
            val buf = ByteArray(4096)
            val inPacket = DatagramPacket(buf, buf.size)
            socket.receive(inPacket)
            if (inPacket.length < 12) null else buf.copyOfRange(0, inPacket.length)
        } catch (e: Exception) {
            null
        } finally {
            socket?.close()
        }
    }

    // ------------------------------------------------------------------ log writer

    /** Batches inserts (at most ~2 writes/second) and prunes old rows; keeps the DB small and the UI queries cheap. */
    private suspend fun runLogWriter() {
        val app = applicationContext
        val dao = AppDatabase.getInstance(app).dao()
        val batch = ArrayList<DnsLog>(128)
        var lastPrune = 0L
        try {
            while (true) {
                batch.add(logChannel.receive())
                delay(400)
                while (batch.size < 200) {
                    val next = logChannel.tryReceive().getOrNull() ?: break
                    batch.add(next)
                }
                try { dao.insertLogs(batch) } catch (e: Exception) { Log.w(TAG, "log write failed: ${e.message}") }
                batch.clear()

                val now = System.currentTimeMillis()
                if (now - lastPrune > 10 * 60_000L) {
                    lastPrune = now
                    try {
                        val days = AdShieldPreferences.getLogRetentionDays(app)
                        dao.deleteLogsOlderThan(now - days * 24L * 3600_000L)
                        dao.trimLogsTo(MAX_LOG_ROWS)
                    } catch (e: Exception) {
                        Log.w(TAG, "log prune failed: ${e.message}")
                    }
                }
            }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (_: kotlinx.coroutines.channels.ClosedReceiveChannelException) {
            // Normal shutdown.
        } catch (e: Exception) {
            Log.w(TAG, "log writer stopped: ${e.message}")
        }
    }
}
