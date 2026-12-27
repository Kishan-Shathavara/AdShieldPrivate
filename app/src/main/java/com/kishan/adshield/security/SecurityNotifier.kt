package com.kishan.adshield.security

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.core.app.NotificationCompat
import com.kishan.adshield.R
import com.kishan.adshield.data.AppDatabase
import com.kishan.adshield.data.DnsLog
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Handles high-priority notification alerts and database auditing for intercepted threats.
 */
object SecurityNotifier {

    const val CHANNEL_THREATS = "adshield_threat_alerts"
    private const val NOTIFICATION_ID_BASE = 5000
    private val auditScope = CoroutineScope(
        SupervisorJob() + Dispatchers.IO + CoroutineExceptionHandler { _, _ -> }
    )

    fun initChannel(context: Context) {
        val channel = NotificationChannel(
            CHANNEL_THREATS,
            "Security & Phishing Alerts",
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = "Urgent notifications when malicious or phishing links are intercepted"
            enableVibration(true)
            setShowBadge(true)
        }
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        manager.createNotificationChannel(channel)
    }

    fun notifyThreat(
        context: Context,
        uri: Uri,
        verdict: ThreatClassifier.ThreatVerdict,
        sourcePackage: String = ""
    ) {
        val appContext = context.applicationContext
        initChannel(appContext)

        val host = uri.host ?: "unknown"
        val manager = appContext.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

        // Intent to launch Quarantine details
        val quarantineIntent = Intent(appContext, QuarantineActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(QuarantineActivity.EXTRA_URL, uri.toString())
            putExtra(QuarantineActivity.EXTRA_THREAT_TYPE, verdict.threatType)
            putExtra(QuarantineActivity.EXTRA_DETAILS, verdict.details)
            putExtra(QuarantineActivity.EXTRA_RISK_SCORE, verdict.riskScore)
        }
        val pendingIntent = PendingIntent.getActivity(
            appContext,
            uri.hashCode() and 0x7FFFFFFF,
            quarantineIntent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        val notification = NotificationCompat.Builder(appContext, CHANNEL_THREATS)
            .setSmallIcon(R.drawable.ic_stat_adshield)
            .setContentTitle("⚠️ Malicious Link Blocked: $host")
            .setContentText("${verdict.threatType} - Tap to view threat analysis")
            .setStyle(NotificationCompat.BigTextStyle().bigText("AdShield Link Guardian blocked an attempted connection to $host.\nThreat: ${verdict.threatType}\nDetails: ${verdict.details}"))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setContentIntent(pendingIntent)
            .setAutoCancel(true)
            .build()

        val notificationId = NOTIFICATION_ID_BASE + ((host.hashCode() and 0x7FFFFFFF) % 1000)
        try {
            manager.notify(notificationId, notification)
        } catch (_: Exception) {}

        // Log threat to Room database for user audit (never retains Activity context)
        auditScope.launch {
            try {
                val dao = AppDatabase.getInstance(appContext).dao()
                dao.insertLog(
                    DnsLog(
                        domain = host,
                        isBlocked = true,
                        appName = "Link Guardian",
                        packageName = sourcePackage,
                        reason = "THREAT-SHIELD: ${verdict.threatType}"
                    )
                )
            } catch (_: Exception) {}
        }
    }
}
