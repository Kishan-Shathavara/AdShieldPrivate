package com.private.adshield.vpn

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
import com.private.adshield.MainActivity
import com.private.adshield.data.AppDatabase
import com.private.adshield.data.BlocklistManager
import com.private.adshield.data.DnsLog
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import java.io.FileInputStream
import java.io.FileOutputStream
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress

class AdBlockVpnService : VpnService() {

    companion object {
        const val ACTION_START = "com.private.adshield.START_VPN"
        const val ACTION_STOP = "com.private.adshield.STOP_VPN"
        val isRunningFlow = MutableStateFlow(false)
    }

    private var vpnInterface: ParcelFileDescriptor? = null
    private val serviceScope = CoroutineScope(Dispatchers.IO + SupervisorJob())

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopVpn()
            return START_NOT_STICKY
        }
        startForegroundNotification()
        startVpn()
        return START_STICKY
    }

    private fun startForegroundNotification() {
        val channelId = "adshield_vpn_channel"
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                channelId,
                "AdShield VPN Protection",
                NotificationManager.IMPORTANCE_LOW
            )
            manager.createNotificationChannel(channel)
        }

        val pendingIntent = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        val notification = NotificationCompat.Builder(this, channelId)
            .setContentTitle("AdShield Protection Active")
            .setContentText("Filtering DNS requests locally for ads & trackers")
            .setSmallIcon(android.R.drawable.ic_secure)
            .setContentIntent(pendingIntent)
            .setOngoing(true)
            .build()

        startForeground(1001, notification)
    }

    private fun startVpn() {
        if (isRunningFlow.value) return
        isRunningFlow.value = true

        serviceScope.launch {
            BlocklistManager.initialize(applicationContext)

            val builder = Builder()
                .setSession("AdShield Local Guard")
                .setMtu(1500)
                .addAddress("10.111.222.1", 24)
                .addDnsServer("10.111.222.2")
                .addRoute("10.111.222.2", 32) // Intercept only DNS queries for zero battery drain

            vpnInterface = builder.establish()
            runPacketLoop()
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
                val blocked = BlocklistManager.isBlocked(parsed.domain)

                serviceScope.launch {
                    dao.insertLog(
                        DnsLog(
                            domain = parsed.domain,
                            appName = appName,
                            packageName = pkgName,
                            isBlocked = blocked,
                            type = "DNS"
                        )
                    )
                }

                if (blocked) {
                    val nxResponse = DnsPacketParser.buildBlockedDnsResponse(packetCopy, parsed)
                    synchronized(outputStream) {
                        outputStream.write(nxResponse)
                    }
                } else {
                    serviceScope.launch {
                        forwardDnsQuery(packetCopy, parsed, outputStream)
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
            Pair("System / Browser", "system")
        }
    }

    private fun forwardDnsQuery(
        rawPacket: ByteArray,
        parsed: DnsPacketParser.ParsedDnsPacket,
        outputStream: FileOutputStream
    ) {
        var socket: DatagramSocket? = null
        try {
            socket = DatagramSocket()
            protect(socket) // Crucial: bypass VPN interface for upstream query
            socket.soTimeout = 4000

            val dnsPayload = rawPacket.copyOfRange(
                parsed.dnsPayloadOffset,
                parsed.dnsPayloadOffset + parsed.dnsPayloadLength
            )
            val upstreamDns = InetAddress.getByName("1.1.1.1")
            val outPacket = DatagramPacket(dnsPayload, dnsPayload.size, upstreamDns, 53)
            socket.send(outPacket)

            val respBuf = ByteArray(4096)
            val inPacket = DatagramPacket(respBuf, respBuf.size)
            socket.receive(inPacket)

            val dnsResp = respBuf.copyOfRange(0, inPacket.length)
            val wrappedIpPacket = DnsPacketParser.wrapUdpIpResponse(parsed, dnsResp)
            synchronized(outputStream) {
                outputStream.write(wrappedIpPacket)
            }
        } catch (_: Exception) {
        } finally {
            socket?.close()
        }
    }

    private fun stopVpn() {
        isRunningFlow.value = false
        try {
            vpnInterface?.close()
        } catch (_: Exception) {}
        vpnInterface = null
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        stopVpn()
        serviceScope.cancel()
        super.onDestroy()
    }
}
