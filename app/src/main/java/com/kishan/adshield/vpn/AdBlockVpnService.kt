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
import android.os.ParcelFileDescriptor
import android.system.OsConstants
import androidx.core.app.NotificationCompat
import com.kishan.adshield.MainActivity
import com.kishan.adshield.R
import com.kishan.adshield.data.AppDatabase
import com.kishan.adshield.data.BlocklistManager
import com.kishan.adshield.data.DnsLog
import com.kishan.adshield.util.AdShieldPreferences
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import java.io.FileInputStream
import java.io.FileOutputStream
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.util.concurrent.atomic.AtomicInteger

class AdBlockVpnService : VpnService() {

    companion object {
        const val ACTION_START = "com.kishan.adshield.START_VPN"
        const val ACTION_STOP = "com.kishan.adshield.STOP_VPN"
        const val ACTION_UPDATE_NOTIFICATION = "com.kishan.adshield.UPDATE_NOTIFICATION"
        const val CHANNEL_ID = "adshield_vpn_protection_channel"
        const val NOTIFICATION_ID = 2026
        val isRunningFlow = MutableStateFlow(false)
        val blockedCounter = AtomicInteger(0)
    }

    private var vpnInterface: ParcelFileDescriptor? = null
    private val serviceScope = CoroutineScope(Dispatchers.IO + SupervisorJob())

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                stopVpn()
                return START_NOT_STICKY
            }
            ACTION_UPDATE_NOTIFICATION -> {
                if (isRunningFlow.value) {
                    applyNotificationVisibility()
                }
                return START_STICKY
            }
        }
        applyNotificationVisibility()
        startVpn()
        return START_STICKY
    }

    private fun ensureNotificationChannel() {
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                getString(R.string.vpn_channel_name),
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Shows active ad-blocker status and blocked count"
                setShowBadge(false)
            }
            manager.createNotificationChannel(channel)
        }
    }

    private fun buildNotification(contentText: String): Notification {
        ensureNotificationChannel()

        val openIntent = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        val stopIntent = PendingIntent.getService(
            this, 1,
            Intent(this, AdBlockVpnService::class.java).apply { action = ACTION_STOP },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("AdShield AI Firewall Active")
            .setContentText(contentText)
            .setSmallIcon(R.drawable.ic_launcher_monochrome)
            .setContentIntent(openIntent)
            .setOngoing(true)
            .addAction(android.R.drawable.ic_media_pause, "Pause Shield", stopIntent)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .build()
    }

    private fun applyNotificationVisibility() {
        val showNotification = AdShieldPreferences.isNotificationEnabled(this)
        val count = blockedCounter.get()
        val text = if (count > 0) "$count ads & trackers blocked" else "Intercepting ads & trackers in background"
        val notification = buildNotification(text)

        if (showNotification) {
            startForeground(NOTIFICATION_ID, notification)
        } else {
            // Android 8+ requires startForeground to be called if launched via startForegroundService.
            // Calling startForeground followed by stopForeground(STOP_FOREGROUND_REMOVE) immediately
            // fulfills the platform requirement while removing the persistent notification from the shade.
            startForeground(NOTIFICATION_ID, notification)
            stopForeground(STOP_FOREGROUND_REMOVE)
            val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            manager.cancel(NOTIFICATION_ID)
        }
    }

    private fun updateNotificationBlockedCount() {
        if (!AdShieldPreferences.isNotificationEnabled(this)) return
        val count = blockedCounter.get()
        if (count % 5 != 0) return // Throttled notification updates to save battery

        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val notification = buildNotification("$count ads & trackers blocked")
        manager.notify(NOTIFICATION_ID, notification)
    }

    private fun startVpn() {
        if (isRunningFlow.value) return
        isRunningFlow.value = true
        AdShieldPreferences.setVpnEnabled(applicationContext, true)

        serviceScope.launch {
            BlocklistManager.initialize(applicationContext)

            val builder = Builder()
                .setSession("AdShield AI Firewall")
                .setMtu(1500)
                // Intercept IPv4 DNS port 53
                .addAddress("10.111.222.1", 24)
                .addDnsServer("10.111.222.2")
                .addRoute("10.111.222.2", 32)
                // Intercept IPv6 DNS to prevent IPv6 DNS leak!
                .addAddress("fd00:1::1", 128)
                .addDnsServer("fd00:1::2")
                .addRoute("fd00:1::2", 128)

            // Prevent VPN routing loops
            try {
                builder.addDisallowedApplication(packageName)
            } catch (e: Exception) {}

            // Apply user bypassed applications
            val bypassed = AdShieldPreferences.getBypassedApps(applicationContext)
            for (pkg in bypassed) {
                try {
                    builder.addDisallowedApplication(pkg)
                } catch (e: Exception) {}
            }

            try {
                vpnInterface = builder.establish()
                runPacketLoop()
            } catch (e: Exception) {
                stopVpn()
            }
        }
    }

    private suspend fun runPacketLoop() = withContext(Dispatchers.IO) {
        val fd = vpnInterface?.fileDescriptor ?: return@withContext
        val inputStream = FileInputStream(fd)
        val outputStream = FileOutputStream(fd)
        val buffer = ByteArray(32767)
        val dao = AppDatabase.getInstance(applicationContext).dao()

        while (isRunningFlow.value && vpnInterface != null) {
            val length = try {
                inputStream.read(buffer)
            } catch (e: Exception) {
                break
            }

            if (length > 0) {
                val packetCopy = buffer.copyOfRange(0, length)
                val parsed = DnsPacketParser.parse(packetCopy, length) ?: continue

                val (appName, pkgName) = resolveOriginatingApp(parsed)
                val (isBlocked, reason) = BlocklistManager.evaluateDomain(applicationContext, parsed.domain)

                serviceScope.launch {
                    try {
                        dao.insertLog(
                            DnsLog(
                                domain = parsed.domain,
                                appName = appName,
                                packageName = pkgName,
                                isBlocked = isBlocked,
                                reason = reason
                            )
                        )
                    } catch (e: Exception) {}
                }

                if (isBlocked) {
                    blockedCounter.incrementAndGet()
                    updateNotificationBlockedCount()
                    val nxResponse = DnsPacketParser.buildBlockedDnsResponse(packetCopy, parsed)
                    synchronized(outputStream) {
                        try {
                            outputStream.write(nxResponse)
                        } catch (e: Exception) {}
                    }
                } else {
                    // Check In-Memory DNS TTL Cache first for <1ms response!
                    val cachedPayload = DnsCache.get(parsed.domain, parsed.queryType)
                    if (cachedPayload != null) {
                        val respCopy = cachedPayload.copyOf()
                        // Rewrite Transaction ID to match current request
                        respCopy[0] = packetCopy[parsed.dnsPayloadOffset]
                        respCopy[1] = packetCopy[parsed.dnsPayloadOffset + 1]
                        val wrapped = DnsPacketParser.wrapUdpIpResponse(parsed, respCopy)
                        synchronized(outputStream) {
                            try {
                                outputStream.write(wrapped)
                            } catch (e: Exception) {}
                        }
                    } else {
                        serviceScope.launch {
                            forwardDnsQuery(packetCopy, parsed, outputStream)
                        }
                    }
                }
            }
        }
    }

    private fun resolveOriginatingApp(parsed: DnsPacketParser.ParsedDnsPacket): Pair<String, String> {
        return try {
            val cm = getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
            val local = DnsPacketParser.toInetSocketAddress(parsed.sourceIp, parsed.sourcePort)
            val remote = DnsPacketParser.toInetSocketAddress(parsed.destIp, parsed.destPort)
            val uid = cm.getConnectionOwnerUid(OsConstants.IPPROTO_UDP, local, remote)
            if (uid > 0) {
                val pkgs = packageManager.getPackagesForUid(uid)
                val pkg = pkgs?.firstOrNull() ?: "uid:$uid"
                val appInfo = packageManager.getApplicationInfo(pkg, 0)
                val label = packageManager.getApplicationLabel(appInfo).toString()
                Pair(label, pkg)
            } else {
                Pair("Android System", "android")
            }
        } catch (e: Exception) {
            Pair("App / Browser", "unknown")
        }
    }

    private fun forwardDnsQuery(
        rawPacket: ByteArray,
        parsed: DnsPacketParser.ParsedDnsPacket,
        outputStream: FileOutputStream
    ) {
        val dnsPayload = rawPacket.copyOfRange(
            parsed.dnsPayloadOffset,
            parsed.dnsPayloadOffset + parsed.dnsPayloadLength
        )

        // 1. Try Encrypted DNS-over-HTTPS (DoH) if enabled
        if (AdShieldPreferences.isDohEnabled(applicationContext)) {
            val dohUrl = AdShieldPreferences.getDohUrl(applicationContext)
            val dohResp = DohClient.query(dnsPayload, dohUrl)
            if (dohResp != null && dohResp.size >= 12) {
                DnsCache.put(parsed.domain, parsed.queryType, dohResp)
                val wrapped = DnsPacketParser.wrapUdpIpResponse(parsed, dohResp)
                synchronized(outputStream) {
                    try {
                        outputStream.write(wrapped)
                    } catch (e: Exception) {}
                }
                return
            }
        }

        // 2. Fallback to standard protected UDP DatagramSocket
        var socket: DatagramSocket? = null
        try {
            socket = DatagramSocket()
            protect(socket)
            socket.soTimeout = 4000

            val upstreamIp = AdShieldPreferences.getUpstreamDnsIp(applicationContext)
            val upstreamDns = InetAddress.getByName(upstreamIp)
            val outPacket = DatagramPacket(dnsPayload, dnsPayload.size, upstreamDns, 53)
            socket.send(outPacket)

            val respBuf = ByteArray(4096)
            val inPacket = DatagramPacket(respBuf, respBuf.size)
            socket.receive(inPacket)

            val dnsResp = respBuf.copyOfRange(0, inPacket.length)
            DnsCache.put(parsed.domain, parsed.queryType, dnsResp)

            val wrappedIpPacket = DnsPacketParser.wrapUdpIpResponse(parsed, dnsResp)
            synchronized(outputStream) {
                outputStream.write(wrappedIpPacket)
            }
        } catch (e: Exception) {
        } finally {
            socket?.close()
        }
    }

    private fun stopVpn() {
        isRunningFlow.value = false
        AdShieldPreferences.setVpnEnabled(applicationContext, false)
        try {
            vpnInterface?.close()
        } catch (e: Exception) {}
        vpnInterface = null
        stopForeground(STOP_FOREGROUND_REMOVE)
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
        manager?.cancel(NOTIFICATION_ID)
        stopSelf()
    }

    override fun onDestroy() {
        stopVpn()
        serviceScope.cancel()
        super.onDestroy()
    }
}
