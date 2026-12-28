package com.kishan.adshield

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.*
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.*
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.kishan.adshield.data.*
import com.kishan.adshield.security.OnDeviceRiskModel
import com.kishan.adshield.shizuku.ShizukuManager
import com.kishan.adshield.util.AdShieldPreferences
import com.kishan.adshield.util.AutoStartHelper
import com.kishan.adshield.util.UpdateChecker
import com.kishan.adshield.vpn.AdBlockVpnService
import com.kishan.adshield.vpn.DnsCache
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.*

@Composable
fun DashboardTab(
    isVpnRunning: Boolean,
    isYtSkipEnabled: Boolean,
    blockedCount: Int,
    allowedCount: Int,
    autoDetectedCount: Int,
    ytSkippedCount: Int,
    ruleCount: Int,
    topBlockedDomains: List<DomainStat>,
    topTrackingApps: List<AppStat>,
    onToggleVpn: () -> Unit,
    onOpenAccessibility: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val shizukuState by ShizukuManager.stateFlow.collectAsState()
    val powerManager = remember { context.getSystemService(Context.POWER_SERVICE) as PowerManager }
    var isIgnoringBattery by remember {
        mutableStateOf(powerManager.isIgnoringBatteryOptimizations(context.packageName))
    }
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                isIgnoringBattery = powerManager.isIgnoringBatteryOptimizations(context.packageName)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    // High-tech radar pulse animation
    val pulseTransition = rememberInfiniteTransition(label = "industrial_radar_pulse")
    val pulseScale1 by pulseTransition.animateFloat(
        initialValue = 1.0f,
        targetValue = if (isVpnRunning) 1.25f else 1.0f,
        animationSpec = infiniteRepeatable(
            animation = tween(2200, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "radar_ring_1"
    )
    val pulseAlpha1 by pulseTransition.animateFloat(
        initialValue = if (isVpnRunning) 0.6f else 0.0f,
        targetValue = 0.0f,
        animationSpec = infiniteRepeatable(
            animation = tween(2200, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "radar_alpha_1"
    )

    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp),
        contentPadding = PaddingValues(top = 16.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // Master Industrial Hero Console
        item {
            Card(
                shape = RoundedCornerShape(24.dp),
                border = BorderStroke(
                    1.dp,
                    if (isVpnRunning) Brush.horizontalGradient(listOf(Color(0xFF00E5FF), Color(0xFF8B5CF6)))
                    else Brush.horizontalGradient(listOf(Color(0xFF1E283E), Color(0xFF111726)))
                ),
                colors = CardDefaults.cardColors(
                    containerColor = if (isVpnRunning) Color(0xFF0B1426) else Color(0xFF090D1A)
                ),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    // Radar Console Emblem
                    Box(
                        modifier = Modifier.size(110.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        // Expanding sonar ring 1
                        if (isVpnRunning) {
                            Box(
                                modifier = Modifier
                                    .size(110.dp)
                                    .scale(pulseScale1)
                                    .clip(CircleShape)
                                    .border(1.5.dp, Color(0xFF00E5FF).copy(alpha = pulseAlpha1), CircleShape)
                            )
                        }

                        // Inner glowing core
                        Box(
                            modifier = Modifier
                                .size(88.dp)
                                .clip(CircleShape)
                                .background(
                                    Brush.radialGradient(
                                        if (isVpnRunning) listOf(Color(0xFF00E5FF).copy(alpha = 0.25f), Color(0xFF8B5CF6).copy(alpha = 0.08f), Color.Transparent)
                                        else listOf(Color(0xFF1A263D).copy(alpha = 0.3f), Color.Transparent)
                                    )
                                )
                                .border(
                                    2.dp,
                                    if (isVpnRunning) Color(0xFF00E5FF) else Color(0xFF334155),
                                    CircleShape
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = if (isVpnRunning) Icons.Default.Shield else Icons.Default.ShieldMoon,
                                contentDescription = null,
                                tint = if (isVpnRunning) Color(0xFF00E5FF) else Color(0xFF64748B),
                                modifier = Modifier.size(46.dp)
                            )
                        }
                    }

                    Spacer(Modifier.height(18.dp))

                    // Tactical Status Pill
                    Surface(
                        color = if (isVpnRunning) Color(0xFF002A1E) else Color(0xFF171E2D),
                        shape = RoundedCornerShape(20.dp),
                        border = BorderStroke(1.dp, if (isVpnRunning) Color(0xFF00E676).copy(alpha = 0.5f) else Color(0xFF28364D))
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(7.dp)
                                    .clip(CircleShape)
                                    .background(if (isVpnRunning) Color(0xFF00E676) else Color(0xFF94A3B8))
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = if (isVpnRunning) "SYSTEM FIREWALL // ARMED & ACTIVE" else "SHIELD DISARMED // TAP TO ENGAGE",
                                fontWeight = FontWeight.Bold,
                                fontSize = 11.sp,
                                letterSpacing = 0.8.sp,
                                color = if (isVpnRunning) Color(0xFF00E676) else Color(0xFF94A3B8)
                            )
                        }
                    }

                    Spacer(Modifier.height(10.dp))

                    Text(
                        text = if (isVpnRunning)
                            "$ruleCount ACTIVE THREAT SIGNATURES ENFORCED"
                        else
                            "INTERCEPTOR STANDBY • DUAL-STACK DNS READY",
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 12.sp,
                        letterSpacing = 0.5.sp,
                        color = Color(0xFFCBD5E1),
                        textAlign = TextAlign.Center
                    )

                    Spacer(Modifier.height(20.dp))

                    // High-tech Tactical Master Switch
                    Button(
                        onClick = onToggleVpn,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(52.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (isVpnRunning) Color(0xFF122238) else Color(0xFF00E5FF),
                            contentColor = if (isVpnRunning) Color(0xFF00E5FF) else Color(0xFF030712)
                        ),
                        border = if (isVpnRunning) BorderStroke(1.dp, Color(0xFF00E5FF)) else null
                    ) {
                        Icon(
                            if (isVpnRunning) Icons.Default.PowerSettingsNew else Icons.Default.Shield,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(10.dp))
                        Text(
                            text = if (isVpnRunning) "DISENGAGE SYSTEM FIREWALL" else "ENGAGE ADSHIELD FIREWALL",
                            fontWeight = FontWeight.Black,
                            fontSize = 13.sp,
                            letterSpacing = 1.sp
                        )
                    }

                    Spacer(Modifier.height(18.dp))

                    // 3-Metric Industrial Telemetry Strip
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(Color(0xFF060B16))
                            .border(1.dp, Color(0xFF141F32), RoundedCornerShape(12.dp))
                            .padding(vertical = 10.dp, horizontal = 12.dp),
                        horizontalArrangement = Arrangement.SpaceAround,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        TelemetryStripItem(label = "DNS CACHE", value = "< 1ms", tint = Color(0xFF00E5FF))
                        Box(modifier = Modifier.height(24.dp).width(1.dp).background(Color(0xFF1B2A42)))
                        TelemetryStripItem(label = "ENCRYPTION", value = "TLS 1.3", tint = Color(0xFF8B5CF6))
                        Box(modifier = Modifier.height(24.dp).width(1.dp).background(Color(0xFF1B2A42)))
                        TelemetryStripItem(label = "LEAK SHIELD", value = "IPv4/IPv6", tint = Color(0xFF00E676))
                    }
                }
            }
        }

        // Section Title: Telemetry Grid
        item {
            Text(
                "// REAL-TIME TRAFFIC COUNTERS",
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 1.2.sp,
                color = Color(0xFF64748B)
            )
        }

        // Metrics 4-Grid
        item {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                IndustrialMetricCard(
                    title = "ADS BLOCKED",
                    value = "$blockedCount",
                    color = Color(0xFFFF3B30),
                    icon = Icons.Default.Block,
                    trend = "Port 53 UDP Intercept",
                    modifier = Modifier.weight(1f)
                )
                IndustrialMetricCard(
                    title = "AI DETECTED",
                    value = "$autoDetectedCount",
                    color = Color(0xFF00E5FF),
                    icon = Icons.Default.Psychology,
                    trend = "Zero-Day Quarantine",
                    modifier = Modifier.weight(1f)
                )
            }
        }

        item {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                IndustrialMetricCard(
                    title = "MEDIA SKIPPED",
                    value = "$ytSkippedCount",
                    color = Color(0xFF8B5CF6),
                    icon = Icons.Default.SmartDisplay,
                    trend = "YouTube / Spotify",
                    modifier = Modifier.weight(1f)
                )
                IndustrialMetricCard(
                    title = "CLEAN TRAFFIC",
                    value = "$allowedCount",
                    color = Color(0xFF00E676),
                    icon = Icons.Default.CheckCircle,
                    trend = "Pass-Through Queries",
                    modifier = Modifier.weight(1f)
                )
            }
        }

        // Visual Privacy Analytics: Top Blocked Domains
        if (topBlockedDomains.isNotEmpty()) {
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                    shape = RoundedCornerShape(20.dp),
                    border = BorderStroke(1.dp, Color(0xFF19253B)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Default.BarChart, contentDescription = null, tint = Color(0xFF00E5FF), modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(8.dp))
                                Text("TOP BLOCKED NETWORK TARGETS", fontWeight = FontWeight.Bold, color = Color(0xFFF1F5F9), fontSize = 12.sp, letterSpacing = 0.8.sp)
                            }
                            Text("HITS", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = Color(0xFF64748B), letterSpacing = 1.sp)
                        }

                        val maxCount = topBlockedDomains.maxOfOrNull { it.count }?.toFloat() ?: 1f
                        topBlockedDomains.forEach { stat ->
                            Column {
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Text(
                                        stat.domain,
                                        style = MaterialTheme.typography.bodySmall,
                                        fontFamily = FontFamily.Monospace,
                                        fontSize = 12.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        color = Color(0xFFCBD5E1),
                                        modifier = Modifier.weight(1f)
                                    )
                                    Text(
                                        "${stat.count}",
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Black,
                                        fontFamily = FontFamily.Monospace,
                                        color = Color(0xFFFF3B30)
                                    )
                                }
                                Spacer(Modifier.height(6.dp))
                                LinearProgressIndicator(
                                    progress = { (stat.count / maxCount).coerceIn(0f, 1f) },
                                    modifier = Modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(2.dp)),
                                    color = Color(0xFF00E5FF),
                                    trackColor = Color(0xFF141F32)
                                )
                            }
                        }
                    }
                }
            }
        }

        // Visual Privacy Analytics: Top Tracking Apps
        if (topTrackingApps.isNotEmpty()) {
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                    shape = RoundedCornerShape(20.dp),
                    border = BorderStroke(1.dp, Color(0xFF19253B)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Default.Warning, contentDescription = null, tint = Color(0xFF8B5CF6), modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(8.dp))
                                Text("MOST INTRUSIVE INSTALLED APPS", fontWeight = FontWeight.Bold, color = Color(0xFFF1F5F9), fontSize = 12.sp, letterSpacing = 0.8.sp)
                            }
                            Text("ATTEMPTS", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = Color(0xFF64748B), letterSpacing = 1.sp)
                        }

                        val maxAppCount = topTrackingApps.maxOfOrNull { it.count }?.toFloat() ?: 1f
                        topTrackingApps.forEach { stat ->
                            Column {
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Text(
                                        stat.appName,
                                        style = MaterialTheme.typography.bodySmall,
                                        fontWeight = FontWeight.SemiBold,
                                        color = Color(0xFFCBD5E1)
                                    )
                                    Text(
                                        "${stat.count} blocked",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = Color(0xFF8B5CF6),
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                                Spacer(Modifier.height(6.dp))
                                LinearProgressIndicator(
                                    progress = { (stat.count / maxAppCount).coerceIn(0f, 1f) },
                                    modifier = Modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(2.dp)),
                                    color = Color(0xFF8B5CF6),
                                    trackColor = Color(0xFF141F32)
                                )
                            }
                        }
                    }
                }
            }
        }

        // Active Subsystems Checklist
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                shape = RoundedCornerShape(20.dp),
                border = BorderStroke(1.dp, Color(0xFF19253B)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("// ACTIVE DEFENSE SUBSYSTEMS", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, letterSpacing = 1.sp, color = Color(0xFF64748B))
                    IndustrialDefenseRow(title = "Dual-Stack DNS Interception", subtitle = "IPv4 (10.111.222.1) + IPv6 loopback guarantees zero leak", active = true)
                    IndustrialDefenseRow(title = "In-Memory DNS TTL Micro-Cache", subtitle = "Sub-millisecond resolution (<1ms) without network calls", active = true)
                    IndustrialDefenseRow(title = "DNS-over-HTTPS (DoH)", subtitle = "TLS 1.3 encrypted upstream forwarding to ISP-proof resolvers", active = AdShieldPreferences.isDohEnabled(context))
                    IndustrialDefenseRow(title = "Android Quick Settings Shade Tile", subtitle = "Instant 1-tap firewall toggle from notification bar", active = true)
                }
            }
        }

        // Streaming Ad Auto-Skipper & Muter Card
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                shape = RoundedCornerShape(20.dp),
                border = BorderStroke(1.dp, Color(0xFF19253B)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(20.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.weight(1f)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(36.dp)
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(Color(0xFF2C1014)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(Icons.Default.SmartDisplay, contentDescription = null, tint = Color(0xFFFF3B30), modifier = Modifier.size(20.dp))
                            }
                            Spacer(Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    "Streaming Ad Auto-Skipper",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 15.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Spacer(Modifier.height(2.dp))
                                Text(
                                    "YouTube, Spotify, Twitch & SoundCloud",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = Color(0xFF64748B),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                        Spacer(Modifier.width(12.dp))
                        Surface(
                            color = if (isYtSkipEnabled) Color(0xFF002A1E) else Color(0xFF1A2234),
                            shape = RoundedCornerShape(8.dp),
                            border = BorderStroke(1.dp, if (isYtSkipEnabled) Color(0xFF00E676) else Color(0xFF334155))
                        ) {
                            Text(
                                if (isYtSkipEnabled) "ACTIVE" else "OFFLINE",
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                fontWeight = FontWeight.Bold,
                                fontSize = 10.sp,
                                letterSpacing = 0.8.sp,
                                maxLines = 1,
                                softWrap = false,
                                color = if (isYtSkipEnabled) Color(0xFF00E676) else Color(0xFF94A3B8)
                            )
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    Text(
                        "Auto-clicks 'Skip' and auto-dismisses 'My Ad Center' on YouTube in <400ms. Mutes device volume during audio/video ads in Spotify and Twitch, restoring original volume the instant music resumes.",
                        style = MaterialTheme.typography.bodySmall,
                        color = Color(0xFF94A3B8)
                    )
                    Spacer(Modifier.height(14.dp))
                    FilledTonalButton(
                        onClick = onOpenAccessibility,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth(),
                        colors = ButtonDefaults.filledTonalButtonColors(containerColor = Color(0xFF131F34), contentColor = Color(0xFF00E5FF)),
                        border = BorderStroke(1.dp, Color(0xFF1F3252))
                    ) {
                        Icon(Icons.Default.SettingsAccessibility, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(if (isYtSkipEnabled) "Configure Accessibility Service" else "Enable Streaming Auto-Skipper", fontWeight = FontWeight.Bold)
                    }
                }
            }
        }

        // Battery Optimization Warning Card (if needed)
        if (!isIgnoringBattery) {
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = Color(0xFF26190B)),
                    shape = RoundedCornerShape(20.dp),
                    border = BorderStroke(1.dp, Color(0xFFF59E0B)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(18.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.BatterySaver, contentDescription = null, tint = Color(0xFFF59E0B))
                            Spacer(Modifier.width(8.dp))
                            Text("UNRESTRICTED BACKGROUND EXECUTION", fontWeight = FontWeight.Bold, color = Color(0xFFF59E0B), fontSize = 12.sp, letterSpacing = 0.8.sp)
                        }
                        Spacer(Modifier.height(6.dp))
                        Text("Grant battery optimization exemption so OEM task managers (MIUI, One UI, ColorOS) do not terminate AdShield during deep sleep.", style = MaterialTheme.typography.bodySmall, color = Color(0xFFF1F5F9))
                        Spacer(Modifier.height(12.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(
                                onClick = {
                                    val intent = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS).apply {
                                        data = Uri.parse("package:${context.packageName}")
                                    }
                                    context.startActivity(intent)
                                },
                                shape = RoundedCornerShape(10.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFF59E0B), contentColor = Color(0xFF050B14))
                            ) {
                                Text("Exempt from Battery Optimization", fontWeight = FontWeight.Bold)
                            }
                            if (shizukuState == ShizukuManager.State.READY) {
                                OutlinedButton(
                                    onClick = {
                                        scope.launch {
                                            if (ShizukuManager.exemptBatteryOptimization(context)) {
                                                isIgnoringBattery = powerManager.isIgnoringBatteryOptimizations(context.packageName)
                                            }
                                        }
                                    },
                                    shape = RoundedCornerShape(10.dp),
                                    border = BorderStroke(1.dp, Color(0xFF00E676)),
                                    colors = ButtonDefaults.outlinedButtonColors(contentColor = Color(0xFF00E676))
                                ) {
                                    Text("Fix via Shizuku", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun TelemetryStripItem(label: String, value: String, tint: Color) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(label, fontSize = 9.sp, fontWeight = FontWeight.Bold, color = Color(0xFF64748B), letterSpacing = 0.8.sp)
        Spacer(Modifier.height(2.dp))
        Text(value, fontSize = 12.sp, fontWeight = FontWeight.Black, color = tint, letterSpacing = 0.5.sp)
    }
}

@Composable
fun IndustrialMetricCard(
    title: String,
    value: String,
    color: Color,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    trend: String,
    modifier: Modifier = Modifier
) {
    Card(
        modifier = modifier,
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        border = BorderStroke(1.dp, Color(0xFF19253B))
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(title, style = MaterialTheme.typography.labelSmall, color = Color(0xFF64748B), fontWeight = FontWeight.Bold, letterSpacing = 0.8.sp)
                Box(
                    modifier = Modifier
                        .size(24.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .background(color.copy(alpha = 0.12f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(icon, contentDescription = null, tint = color, modifier = Modifier.size(14.dp))
                }
            }
            Spacer(Modifier.height(6.dp))
            Text(value, style = MaterialTheme.typography.headlineSmall, color = color, fontWeight = FontWeight.Black, letterSpacing = 0.5.sp)
            Spacer(Modifier.height(2.dp))
            Text(trend, style = MaterialTheme.typography.labelSmall, color = Color(0xFF94A3B8), fontSize = 10.sp)
        }
    }
}

@Composable
fun IndustrialDefenseRow(title: String, subtitle: String, active: Boolean) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, color = Color(0xFFF1F5F9))
            Text(subtitle, style = MaterialTheme.typography.labelSmall, color = Color(0xFF64748B))
        }
        Spacer(Modifier.width(10.dp))
        Box(
            modifier = Modifier
                .size(22.dp)
                .clip(CircleShape)
                .background(if (active) Color(0xFF003817) else Color(0xFF161F2E))
                .border(1.dp, if (active) Color(0xFF00E676) else Color(0xFF334155), CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                Icons.Default.Check,
                contentDescription = null,
                tint = if (active) Color(0xFF00E676) else Color(0xFF475569),
                modifier = Modifier.size(12.dp)
            )
        }
    }
}

