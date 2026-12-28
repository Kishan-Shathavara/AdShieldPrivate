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
fun SettingsTab(bypassedAppsCount: Int, onOpenAppBypass: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var selectedDns by remember { mutableStateOf(AdShieldPreferences.getUpstreamDns(context)) }
    var isDohEnabled by remember { mutableStateOf(AdShieldPreferences.isDohEnabled(context)) }
    var isHeuristicEnabled by remember { mutableStateOf(AdShieldPreferences.isHeuristicAiEnabled(context)) }
    var mlSensitivity by remember { mutableStateOf(AdShieldPreferences.getMlSensitivity(context)) }
    var updateCheckStatus by remember { mutableStateOf<UpdateChecker.CheckResult?>(null) }
    var isCheckingUpdate by remember { mutableStateOf(false) }
    var autoUpdateCheck by remember { mutableStateOf(AdShieldPreferences.isAutoUpdateCheckEnabled(context)) }
    var isDownloadingApk by remember { mutableStateOf(false) }
    var downloadProgress by remember { mutableIntStateOf(0) }
    var downloadedApk by remember { mutableStateOf<java.io.File?>(null) }
    var downloadError by remember { mutableStateOf<String?>(null) }
    var installStatus by remember { mutableStateOf<String?>(null) }
    var isYtMuteEnabled by remember { mutableStateOf(AdShieldPreferences.isYtAutoMuteEnabled(context)) }
    var isYtAdCenterBlockEnabled by remember { mutableStateOf(AdShieldPreferences.isYtAdCenterBlockEnabled(context)) }
    var isAutoStartEnabled by remember { mutableStateOf(AdShieldPreferences.isAutoStartEnabled(context)) }
    var isNotificationEnabled by remember { mutableStateOf(AdShieldPreferences.isNotificationEnabled(context)) }
    var isAutoDisableAccessibilityEnabled by remember { mutableStateOf(AdShieldPreferences.isAutoDisableAccessibilityEnabled(context)) }
    var customDnsIp by remember { mutableStateOf(AdShieldPreferences.getCustomDns(context)) }
    var customDnsValid by remember { mutableStateOf(true) }
    var cacheCount by remember { mutableIntStateOf(DnsCache.size()) }

    val dnsOptions = listOf(
        "AdGuard (DoH/UDP)",
        "Cloudflare (1.1.1.1)",
        "Quad9 (9.9.9.9)",
        "Google (8.8.8.8)",
        "Custom IP"
    )

    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp),
        contentPadding = PaddingValues(top = 16.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // SECTION 1: NETWORK & ENCRYPTION
        item {
            Text("// UPSTREAM RESOLVER & ENCRYPTION", fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.2.sp, color = Color(0xFF64748B))
        }

        item {
            Card(
                shape = RoundedCornerShape(20.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                border = BorderStroke(1.dp, Color(0xFF19253B)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(18.dp)) {
                    Text("Upstream DNS Resolver", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = Color(0xFFF1F5F9))
                    Text("DNS queries allowed through the filter are routed through this provider.", style = MaterialTheme.typography.bodySmall, color = Color(0xFF94A3B8))
                    Spacer(Modifier.height(10.dp))

                    dnsOptions.forEach { dns ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    selectedDns = dns
                                    AdShieldPreferences.setUpstreamDns(context, dns)
                                }
                                .padding(vertical = 6.dp)
                        ) {
                            RadioButton(
                                selected = selectedDns == dns,
                                onClick = {
                                    selectedDns = dns
                                    AdShieldPreferences.setUpstreamDns(context, dns)
                                },
                                colors = RadioButtonDefaults.colors(selectedColor = Color(0xFF00E5FF))
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(dns, color = Color(0xFFCBD5E1), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                        }
                    }

                    if (selectedDns == "Custom IP") {
                        Spacer(Modifier.height(8.dp))
                        OutlinedTextField(
                            value = customDnsIp,
                            onValueChange = {
                                customDnsIp = it
                                customDnsValid = AdShieldPreferences.setCustomDns(context, it)
                            },
                            label = { Text("Custom DNS: IP address or https:// DoH URL") },
                            isError = !customDnsValid,
                            supportingText = { if (!customDnsValid) Text("Enter an IPv4/IPv6 address or an https:// URL") },
                            shape = RoundedCornerShape(12.dp),
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }

                    Spacer(Modifier.height(12.dp))
                    Box(modifier = Modifier.fillMaxWidth().height(1.dp).background(Color(0xFF19253B)))
                    Spacer(Modifier.height(12.dp))

                    // DoH Toggle inside Resolver Card
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    "DNS-over-HTTPS (DoH)",
                                    fontWeight = FontWeight.Bold,
                                    color = Color(0xFFF1F5F9),
                                    modifier = Modifier.weight(1f, fill = false)
                                )
                                Surface(
                                    color = Color(0xFF082638),
                                    shape = RoundedCornerShape(4.dp),
                                    border = BorderStroke(1.dp, Color(0xFF00E5FF))
                                ) {
                                    Text(
                                        "TLS 1.3",
                                        fontSize = 9.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = Color(0xFF80F0FF),
                                        maxLines = 1,
                                        softWrap = false,
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                    )
                                }
                            }
                            Spacer(Modifier.height(4.dp))
                            Text("Encrypts upstream DNS lookups via HTTPS POST so local Wi-Fi and ISP snooping is blocked.", style = MaterialTheme.typography.bodySmall, color = Color(0xFF94A3B8))
                        }
                        Spacer(Modifier.width(12.dp))
                        Switch(
                            checked = isDohEnabled,
                            onCheckedChange = {
                                isDohEnabled = it
                                AdShieldPreferences.setDohEnabled(context, it)
                            },
                            colors = SwitchDefaults.colors(checkedThumbColor = Color(0xFF030712), checkedTrackColor = Color(0xFF00E5FF))
                        )
                    }

                    Spacer(Modifier.height(12.dp))
                    Box(modifier = Modifier.fillMaxWidth().height(1.dp).background(Color(0xFF19253B)))
                    Spacer(Modifier.height(12.dp))

                    // In-Memory DNS Cache row
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("In-Memory DNS TTL Micro-Cache", fontWeight = FontWeight.Bold, color = Color(0xFFF1F5F9))
                            Spacer(Modifier.height(2.dp))
                            Text("$cacheCount active DNS query answers cached in RAM (<1ms resolution).", style = MaterialTheme.typography.bodySmall, color = Color(0xFF94A3B8))
                        }
                        Spacer(Modifier.width(12.dp))
                        Surface(
                            onClick = {
                                DnsCache.clear()
                                cacheCount = 0
                            },
                            shape = RoundedCornerShape(8.dp),
                            color = Color(0xFF2C0F13),
                            border = BorderStroke(1.dp, Color(0xFFFF3B30))
                        ) {
                            Text("Flush RAM", color = Color(0xFFFF3B30), fontWeight = FontWeight.Bold, fontSize = 11.sp, modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp))
                        }
                    }
                }
            }
        }

        // Auto reset network card
        item {
            AutoResetNetworkCard()
        }

        // Unified optional Shizuku support card
        item {
            ShizukuSupportCard()
        }

        // SECTION 2: PER-APP FIREWALL & BANKING SECURITY
        item {
            Text("// PER-APP FIREWALL & BANKING INTEGRATION", fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.2.sp, color = Color(0xFF64748B))
        }

        item {
            Card(
                shape = RoundedCornerShape(20.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                border = BorderStroke(1.dp, Color(0xFF19253B)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(18.dp)) {
                    Text("Per-App Whitelist / Bypass List", fontWeight = FontWeight.Bold, color = Color(0xFFF1F5F9))
                    Spacer(Modifier.height(4.dp))
                    Text("Exempt specific banking, DRM streaming, or government apps from ad-blocking if they have anti-VPN checks ($bypassedAppsCount apps currently bypassed).", style = MaterialTheme.typography.bodySmall, color = Color(0xFF94A3B8))
                    Spacer(Modifier.height(12.dp))
                    Button(
                        onClick = onOpenAppBypass,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth(),
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF142036), contentColor = Color(0xFF00E5FF)),
                        border = BorderStroke(1.dp, Color(0xFF22375C))
                    ) {
                        Icon(Icons.Default.Apps, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Configure Bypassed Apps", fontWeight = FontWeight.Bold)
                    }

                    Spacer(Modifier.height(14.dp))
                    Box(modifier = Modifier.fillMaxWidth().height(1.dp).background(Color(0xFF19253B)))
                    Spacer(Modifier.height(14.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    "Auto-Pause Accessibility",
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 14.sp,
                                    color = Color(0xFFF1F5F9),
                                    modifier = Modifier.weight(1f, fill = false)
                                )
                                Surface(
                                    color = Color(0xFF003817),
                                    shape = RoundedCornerShape(4.dp),
                                    border = BorderStroke(1.dp, Color(0xFF00E676))
                                ) {
                                    Text(
                                        "BANKING FIX",
                                        fontSize = 9.sp,
                                        fontWeight = FontWeight.Black,
                                        color = Color(0xFFA7F3D0),
                                        maxLines = 1,
                                        softWrap = false,
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                    )
                                }
                            }
                            Spacer(Modifier.height(2.dp))
                            Text(
                                "For Bypassed Apps",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = Color(0xFF64748B)
                            )
                            Spacer(Modifier.height(4.dp))
                            Text(
                                "Automatically terminates the YouTube Auto-Skipper Accessibility service when opening any bypassed app (e.g. iMobile, PhonePe, Google Pay, YONO SBI) so bank fraud scans pass without errors. A high-priority notification is posted with 1-tap re-enable shortcut.",
                                style = MaterialTheme.typography.bodySmall,
                                color = Color(0xFF94A3B8)
                            )
                        }
                        Spacer(Modifier.width(12.dp))
                        Switch(
                            checked = isAutoDisableAccessibilityEnabled,
                            onCheckedChange = {
                                isAutoDisableAccessibilityEnabled = it
                                AdShieldPreferences.setAutoDisableAccessibilityEnabled(context, it)
                            },
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = Color(0xFF030712),
                                checkedTrackColor = Color(0xFF00E5FF)
                            )
                        )
                    }
                }
            }
        }

        // SECTION 3: INTELLIGENT TRACKING & STREAMING
        item {
            Text("// INTELLIGENT TRACKING & STREAMING INTERCEPTORS", fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.2.sp, color = Color(0xFF64748B))
        }

        item {
            Card(
                shape = RoundedCornerShape(20.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                border = BorderStroke(1.dp, Color(0xFF19253B)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    // Heuristic AI Toggle
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("On-Device ML & Tracker Detection", fontWeight = FontWeight.Bold, color = Color(0xFFF1F5F9))
                            Spacer(Modifier.height(4.dp))
                            Text("Runs an offline heuristic + logistic ML risk model on unknown domains & URLs (entropy, DGA patterns, tracker/phishing signals) with zero external telemetry.", style = MaterialTheme.typography.bodySmall, color = Color(0xFF94A3B8))
                        }
                        Spacer(Modifier.width(12.dp))
                        Switch(
                            checked = isHeuristicEnabled,
                            onCheckedChange = {
                                isHeuristicEnabled = it
                                AdShieldPreferences.setHeuristicAiEnabled(context, it)
                            },
                            colors = SwitchDefaults.colors(checkedThumbColor = Color(0xFF030712), checkedTrackColor = Color(0xFF00E5FF))
                        )
                    }

                    if (isHeuristicEnabled) {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(
                                "ML Risk Sensitivity",
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.SemiBold,
                                color = Color(0xFFCBD5E1)
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                listOf(
                                    AdShieldPreferences.ML_SENSITIVITY_RELAXED to "Relaxed (88)",
                                    AdShieldPreferences.ML_SENSITIVITY_BALANCED to "Balanced (82)",
                                    AdShieldPreferences.ML_SENSITIVITY_STRICT to "Strict (72)"
                                ).forEach { (key, label) ->
                                    FilterChip(
                                        selected = mlSensitivity == key,
                                        onClick = {
                                            mlSensitivity = key
                                            AdShieldPreferences.setMlSensitivity(context, key)
                                        },
                                        label = { Text(label, fontSize = 11.sp, fontWeight = FontWeight.Bold) },
                                        colors = FilterChipDefaults.filterChipColors(
                                            selectedContainerColor = Color(0xFF082638),
                                            selectedLabelColor = Color(0xFF00E5FF)
                                        )
                                    )
                                }
                            }
                        }
                    }

                    Box(modifier = Modifier.fillMaxWidth().height(1.dp).background(Color(0xFF19253B)))

                    // Media Auto-Mute
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Auto-Mute Media Streaming Ads", fontWeight = FontWeight.Bold, color = Color(0xFFF1F5F9))
                            Spacer(Modifier.height(4.dp))
                            Text("Mutes audio in Spotify, Twitch, SoundCloud & YouTube during ad segments, auto-restoring volume on music resumption.", style = MaterialTheme.typography.bodySmall, color = Color(0xFF94A3B8))
                        }
                        Spacer(Modifier.width(12.dp))
                        Switch(
                            checked = isYtMuteEnabled,
                            onCheckedChange = {
                                isYtMuteEnabled = it
                                AdShieldPreferences.setYtAutoMuteEnabled(context, it)
                            },
                            colors = SwitchDefaults.colors(checkedThumbColor = Color(0xFF030712), checkedTrackColor = Color(0xFF8B5CF6))
                        )
                    }

                    Box(modifier = Modifier.fillMaxWidth().height(1.dp).background(Color(0xFF19253B)))

                    // YouTube My Ad Center Auto-Blocker
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    "YouTube Ad Center Blocker",
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 14.sp,
                                    color = Color(0xFFF1F5F9),
                                    modifier = Modifier.weight(1f, fill = false)
                                )
                                Surface(
                                    color = Color(0xFF082638),
                                    shape = RoundedCornerShape(4.dp),
                                    border = BorderStroke(1.dp, Color(0xFF00E5FF))
                                ) {
                                    Text(
                                        "400ms FAST-PATH",
                                        fontSize = 9.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = Color(0xFF80F0FF),
                                        maxLines = 1,
                                        softWrap = false,
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                    )
                                }
                            }
                            Spacer(Modifier.height(4.dp))
                            Text("Automatically clicks 'Block' -> 'Continue' -> 'Close' when My Ad Center is open to dismiss unskippable video ads completely hands-free.", style = MaterialTheme.typography.bodySmall, color = Color(0xFF94A3B8))
                        }
                        Spacer(Modifier.width(12.dp))
                        Switch(
                            checked = isYtAdCenterBlockEnabled,
                            onCheckedChange = {
                                isYtAdCenterBlockEnabled = it
                                AdShieldPreferences.setYtAdCenterBlockEnabled(context, it)
                            },
                            colors = SwitchDefaults.colors(checkedThumbColor = Color(0xFF030712), checkedTrackColor = Color(0xFF00E5FF))
                        )
                    }
                }
            }
        }

        // SECTION 4: DAEMON & OS BACKGROUND INTEGRATION
        item {
            Text("// DAEMON & OS BACKGROUND INTEGRATION", fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.2.sp, color = Color(0xFF64748B))
        }

        item {
            Card(
                shape = RoundedCornerShape(20.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                border = BorderStroke(1.dp, Color(0xFF19253B)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(18.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text("Auto-start on System Boot", fontWeight = FontWeight.Bold, color = Color(0xFFF1F5F9))
                                Spacer(Modifier.width(6.dp))
                                Icon(Icons.Default.PowerSettingsNew, contentDescription = null, tint = Color(0xFF00E5FF), modifier = Modifier.size(16.dp))
                            }
                            Spacer(Modifier.height(4.dp))
                            Text(
                                "Automatically restarts AdShield AI Firewall when your phone boots or restarts.",
                                style = MaterialTheme.typography.bodySmall, color = Color(0xFF94A3B8)
                            )
                        }
                        Switch(
                            checked = isAutoStartEnabled,
                            onCheckedChange = {
                                isAutoStartEnabled = it
                                AdShieldPreferences.setAutoStartEnabled(context, it)
                                if (it && AutoStartHelper.isCustomOem()) {
                                    AutoStartHelper.openAutoStartPermission(context)
                                }
                            },
                            colors = SwitchDefaults.colors(checkedThumbColor = Color(0xFF030712), checkedTrackColor = Color(0xFF00E5FF))
                        )
                    }

                    if (isAutoStartEnabled) {
                        Spacer(Modifier.height(12.dp))
                        OutlinedButton(
                            onClick = {
                                AutoStartHelper.openAutoStartPermission(context)
                            },
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.fillMaxWidth(),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = Color(0xFF00E5FF)),
                            border = BorderStroke(1.dp, Color(0xFF1E3250))
                        ) {
                            Icon(Icons.Default.Security, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("Grant ${AutoStartHelper.getOemName()} Autostart Permission", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        }
                        Spacer(Modifier.height(4.dp))
                        Text(
                            "Xiaomi / MIUI / Vivo / OPPO: Enable 'Autostart' & set Battery Saver to 'No restrictions' so the OS allows background daemon start.",
                            style = MaterialTheme.typography.labelSmall,
                            color = Color(0xFF64748B)
                        )
                    }

                    Spacer(Modifier.height(14.dp))
                    Box(modifier = Modifier.fillMaxWidth().height(1.dp).background(Color(0xFF19253B)))
                    Spacer(Modifier.height(14.dp))

                    // Static Firewall Status Notification Toggle
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text("Firewall Status Notification", fontWeight = FontWeight.Bold, color = Color(0xFFF1F5F9))
                                Spacer(Modifier.width(6.dp))
                                Icon(Icons.Default.Notifications, contentDescription = null, tint = Color(0xFF00E5FF), modifier = Modifier.size(16.dp))
                            }
                            Spacer(Modifier.height(4.dp))
                            Text(
                                "Show the 'AdShield AI Firewall Active' notification with live blocked stats and Pause / Stop buttons. When off, the notification is minimized (silent, no status-bar icon) because Android requires one for a VPN service.",
                                style = MaterialTheme.typography.bodySmall,
                                color = Color(0xFF94A3B8)
                            )
                        }
                        Switch(
                            checked = isNotificationEnabled,
                            onCheckedChange = {
                                isNotificationEnabled = it
                                AdShieldPreferences.setNotificationEnabled(context, it)
                                if (AdBlockVpnService.isRunningFlow.value) {
                                    val intent = Intent(context, AdBlockVpnService::class.java).apply {
                                        action = AdBlockVpnService.ACTION_UPDATE_NOTIFICATION
                                    }
                                    context.startService(intent)
                                }
                            },
                            colors = SwitchDefaults.colors(checkedThumbColor = Color(0xFF030712), checkedTrackColor = Color(0xFF00E5FF))
                        )
                    }

                    Spacer(Modifier.height(10.dp))
                    OutlinedButton(
                        onClick = {
                            try {
                                val intent = Intent(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS).apply {
                                    putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                                    putExtra(Settings.EXTRA_CHANNEL_ID, AdBlockVpnService.CHANNEL_ID)
                                }
                                context.startActivity(intent)
                            } catch (_: Exception) {
                                try {
                                    val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                                        data = Uri.fromParts("package", context.packageName, null)
                                    }
                                    context.startActivity(intent)
                                } catch (_: Exception) {}
                            }
                        },
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth(),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = Color(0xFF00E5FF)),
                        border = BorderStroke(1.dp, Color(0xFF1E3250))
                    ) {
                        Icon(Icons.Default.Settings, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Android Notification Channel Settings", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }

        // SECTION 4a: PHONE-MAKER ADS (optional OEM feeds)
        item {
            Text("// PHONE-MAKER ADS", fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.2.sp, color = Color(0xFF64748B))
        }
        item { OemAdsCard() }

        // SECTION 4b: PRIVACY / PAUSE / BACKUP
        item {
            Text("// PRIVACY, PAUSE & BACKUP", fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.2.sp, color = Color(0xFF64748B))
        }
        item { PrivacyToolsCard() }

        // SECTION 5: APP IDENTITY, ABOUT & AUDIT
        item {
            Text("// ABOUT & SYSTEM AUDIT", fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.2.sp, color = Color(0xFF64748B))
        }

        item {
            Card(
                shape = RoundedCornerShape(20.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                border = BorderStroke(1.dp, Color(0xFF19253B)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(48.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(Color(0xFF070E20))
                                .border(1.dp, Color(0xFF00E5FF).copy(alpha = 0.5f), RoundedCornerShape(12.dp)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                painter = painterResource(R.drawable.ic_adshield_logo),
                                contentDescription = "AdShield Logo",
                                tint = Color.Unspecified,
                                modifier = Modifier.size(38.dp)
                            )
                        }
                        Column {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text("ADSHIELD", fontWeight = FontWeight.Black, fontSize = 16.sp, letterSpacing = 1.sp, color = Color(0xFFF1F5F9))
                                Spacer(Modifier.width(6.dp))
                                Text("PRIVATE", fontWeight = FontWeight.Bold, fontSize = 13.sp, letterSpacing = 0.8.sp, color = Color(0xFF00E5FF))
                            }
                            Text("A personal, no-telemetry Android ad blocker", style = MaterialTheme.typography.bodySmall, color = Color(0xFF94A3B8))
                        }
                    }

                    Box(modifier = Modifier.fillMaxWidth().height(1.dp).background(Color(0xFF19253B)))

                    Text("SECURITY AUDIT & COMPLIANCE SUMMARY", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Black, letterSpacing = 1.sp, color = Color(0xFF00E676))
                    Text("• App Release: v3.4.0 Material 3 Industrial Edition", style = MaterialTheme.typography.bodySmall, color = Color(0xFFCBD5E1), fontWeight = FontWeight.SemiBold)
                    Text("• Target Platform: Android 10+ Compatible (API 29–36)", style = MaterialTheme.typography.bodySmall, color = Color(0xFFCBD5E1))
                    Text("• Distribution: Personal sideloaded APK (not distributed on Google Play)", style = MaterialTheme.typography.bodySmall, color = Color(0xFFCBD5E1))
                    Text("• Network Interception: Dual-Stack IPv4 (10.111.222.1) + IPv6 Loopback", style = MaterialTheme.typography.bodySmall, color = Color(0xFFCBD5E1))
                    Text("• Privacy Guarantee: 100% Local On-Device Filtering (Zero External Telemetry)", style = MaterialTheme.typography.bodySmall, color = Color(0xFFCBD5E1))

                    var hasCrash by remember { mutableStateOf(CrashLogStore.hasCrashLog(context)) }
                    var showCrashDialog by remember { mutableStateOf(false) }
                    if (hasCrash) {
                        Spacer(Modifier.height(4.dp))
                        Box(modifier = Modifier.fillMaxWidth().height(1.dp).background(Color(0xFF19253B)))
                        Spacer(Modifier.height(4.dp))
                        Text(
                            "LOCAL CRASH LOG",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Black,
                            letterSpacing = 1.sp,
                            color = Color(0xFFFFB74D)
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(
                                onClick = { showCrashDialog = true },
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.weight(1f),
                                colors = ButtonDefaults.outlinedButtonColors(contentColor = Color(0xFFFFB74D)),
                                border = BorderStroke(1.dp, Color(0xFF5C3E18))
                            ) {
                                Text("View Last Crash", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                            }
                            OutlinedButton(
                                onClick = {
                                    CrashLogStore.clear(context)
                                    hasCrash = false
                                },
                                shape = RoundedCornerShape(10.dp),
                                colors = ButtonDefaults.outlinedButtonColors(contentColor = Color(0xFF94A3B8)),
                                border = BorderStroke(1.dp, Color(0xFF1E3250))
                            ) {
                                Text("Clear", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                        if (showCrashDialog) {
                            val trace = remember { CrashLogStore.read(context) ?: "No crash trace available." }
                            AlertDialog(
                                onDismissRequest = { showCrashDialog = false },
                                title = { Text("Last Local Crash Log", fontWeight = FontWeight.Bold) },
                                text = {
                                    Text(
                                        trace.take(4000),
                                        fontFamily = FontFamily.Monospace,
                                        fontSize = 10.sp
                                    )
                                },
                                confirmButton = {
                                    TextButton(onClick = {
                                        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? android.content.ClipboardManager
                                        cm?.setPrimaryClip(android.content.ClipData.newPlainText("AdShield Crash Log", trace))
                                        showCrashDialog = false
                                    }) { Text("Copy") }
                                },
                                dismissButton = {
                                    TextButton(onClick = { showCrashDialog = false }) { Text("Close") }
                                }
                            )
                        }
                    }

                    Spacer(Modifier.height(4.dp))
                    Box(modifier = Modifier.fillMaxWidth().height(1.dp).background(Color(0xFF19253B)))
                    Spacer(Modifier.height(4.dp))

                    Text(
                        "UPDATES",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Black,
                        letterSpacing = 1.sp,
                        color = Color(0xFF00E5FF)
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Notify on new updates", fontWeight = FontWeight.Bold, color = Color(0xFFF1F5F9), fontSize = 13.sp)
                            Text("Checks every 12 hours in the background.", style = MaterialTheme.typography.bodySmall, color = Color(0xFF94A3B8))
                        }
                        Spacer(Modifier.width(12.dp))
                        Switch(
                            checked = autoUpdateCheck,
                            onCheckedChange = {
                                autoUpdateCheck = it
                                AdShieldPreferences.setAutoUpdateCheckEnabled(context, it)
                            },
                            colors = SwitchDefaults.colors(checkedThumbColor = Color(0xFF030712), checkedTrackColor = Color(0xFF00E5FF))
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = {
                                scope.launch {
                                    isCheckingUpdate = true
                                    updateCheckStatus = null
                                    downloadedApk = null
                                    downloadError = null
                                    installStatus = null
                                    updateCheckStatus = UpdateChecker.checkLatestRelease(context, notifyIfNew = true)
                                    isCheckingUpdate = false
                                }
                            },
                            enabled = !isCheckingUpdate && !isDownloadingApk,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.weight(1f),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = Color(0xFF00E5FF)),
                            border = BorderStroke(1.dp, Color(0xFF1E3250))
                        ) {
                            Icon(Icons.Default.SystemUpdate, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(if (isCheckingUpdate) "Checking..." else "Check for Updates", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        }
                    }

                    when (val r = updateCheckStatus) {
                        is UpdateChecker.CheckResult.UpdateAvailable -> {
                            Surface(
                                color = Color(0xFF071D1A),
                                shape = RoundedCornerShape(12.dp),
                                border = BorderStroke(1.dp, Color(0xFF00E676).copy(alpha = 0.6f)),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    modifier = Modifier.padding(12.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Text(
                                        "Latest Update: ${r.title}",
                                        style = MaterialTheme.typography.bodySmall,
                                        fontWeight = FontWeight.Black,
                                        color = Color(0xFF00E676)
                                    )
                                    val meta = buildString {
                                        append("Tag: ${r.tagName}")
                                        if (r.apkSizeBytes > 0) append(" • ${UpdateChecker.formatSizeMb(r.apkSizeBytes)}")
                                        if (r.expectedSha256 != null) append(" • SHA-256 verified")
                                    }
                                    Text(meta, style = MaterialTheme.typography.labelSmall, color = Color(0xFFCBD5E1))

                                    if (isDownloadingApk) {
                                        if (downloadProgress >= 0) {
                                            LinearProgressIndicator(
                                                progress = { downloadProgress / 100f },
                                                modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)),
                                                color = Color(0xFF00E676),
                                                trackColor = Color(0xFF141F32)
                                            )
                                            Text("Downloading APK... $downloadProgress%", fontSize = 11.sp, color = Color(0xFF80F0FF))
                                        } else {
                                            LinearProgressIndicator(
                                                modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)),
                                                color = Color(0xFF00E676),
                                                trackColor = Color(0xFF141F32)
                                            )
                                            Text("Downloading APK...", fontSize = 11.sp, color = Color(0xFF80F0FF))
                                        }
                                    }

                                    val readyApk = downloadedApk
                                    if (readyApk != null && readyApk.exists()) {
                                        Button(
                                            onClick = {
                                                when (val ir = UpdateChecker.installApk(context, readyApk)) {
                                                    UpdateChecker.InstallResult.Launched -> installStatus = "Installer opened."
                                                    UpdateChecker.InstallResult.NeedsPermission -> {
                                                        installStatus = "Allow 'Install unknown apps' for AdShield, then tap Install APK again."
                                                        UpdateChecker.openInstallPermissionSettings(context)
                                                    }
                                                    is UpdateChecker.InstallResult.Error -> installStatus = ir.message
                                                }
                                            },
                                            shape = RoundedCornerShape(10.dp),
                                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF00E676), contentColor = Color(0xFF01240F)),
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            Icon(Icons.Default.InstallMobile, contentDescription = null, modifier = Modifier.size(16.dp))
                                            Spacer(Modifier.width(6.dp))
                                            Text("Install APK", fontWeight = FontWeight.Black, fontSize = 12.sp)
                                        }
                                    } else {
                                        Button(
                                            onClick = {
                                                scope.launch {
                                                    isDownloadingApk = true
                                                    downloadProgress = 0
                                                    downloadError = null
                                                    installStatus = null
                                                    when (val dr = UpdateChecker.downloadApk(context, r) { pct -> downloadProgress = pct }) {
                                                        is UpdateChecker.DownloadResult.Success -> {
                                                            downloadedApk = dr.apkFile
                                                            when (val ir = UpdateChecker.installApk(context, dr.apkFile)) {
                                                                UpdateChecker.InstallResult.Launched -> installStatus = "Downloaded & launched installer."
                                                                UpdateChecker.InstallResult.NeedsPermission -> {
                                                                    installStatus = "Downloaded! Allow 'Install unknown apps', then tap Install APK."
                                                                    UpdateChecker.openInstallPermissionSettings(context)
                                                                }
                                                                is UpdateChecker.InstallResult.Error -> installStatus = ir.message
                                                            }
                                                        }
                                                        is UpdateChecker.DownloadResult.Error -> downloadError = dr.message
                                                    }
                                                    isDownloadingApk = false
                                                }
                                            },
                                            enabled = !isDownloadingApk && r.apkApiUrl != null,
                                            shape = RoundedCornerShape(10.dp),
                                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF00E676), contentColor = Color(0xFF01240F)),
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            Icon(Icons.Default.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                                            Spacer(Modifier.width(6.dp))
                                            Text(
                                                if (r.apkApiUrl != null) "Download APK" else "No APK Asset Found",
                                                fontWeight = FontWeight.Black,
                                                fontSize = 12.sp
                                            )
                                        }
                                    }

                                    downloadError?.let {
                                        Text("Download error: $it", style = MaterialTheme.typography.bodySmall, color = Color(0xFFFF8A80))
                                    }
                                    installStatus?.let {
                                        Text(it, style = MaterialTheme.typography.bodySmall, color = Color(0xFF80F0FF))
                                    }

                                    TextButton(
                                        onClick = {
                                            try {
                                                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(r.htmlUrl)))
                                            } catch (_: Exception) {}
                                        },
                                        modifier = Modifier.align(Alignment.End)
                                    ) {
                                        Text("Open release page in browser", fontSize = 11.sp, color = Color(0xFF80F0FF))
                                    }
                                }
                            }
                        }
                        is UpdateChecker.CheckResult.UpToDate -> {
                            Text(
                                "Up to date (latest: ${r.title}).",
                                style = MaterialTheme.typography.bodySmall,
                                color = Color(0xFF80F0FF)
                            )
                        }
                        is UpdateChecker.CheckResult.Error -> {
                            Text(
                                "Update check failed: ${r.message}",
                                style = MaterialTheme.typography.bodySmall,
                                color = Color(0xFFFFB74D)
                            )
                        }
                        null -> {}
                    }
                }
            }
        }
    }
}

