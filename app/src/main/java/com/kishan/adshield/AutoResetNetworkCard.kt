package com.kishan.adshield

import android.content.Intent
import android.provider.Settings
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AirplanemodeActive
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.kishan.adshield.accessibility.YouTubeAdSkipService
import com.kishan.adshield.network.AirplaneModeToggler
import com.kishan.adshield.network.NetworkResetMonitor
import com.kishan.adshield.shizuku.ShizukuManager
import com.kishan.adshield.ui.theme.AdShieldColors
import com.kishan.adshield.util.AdShieldPreferences
import java.text.SimpleDateFormat
import java.util.Date

/**
 * Settings card for "Auto reset network": toggles Airplane Mode ON/OFF automatically when
 * mobile network drops, with selectable wait and off durations (5, 10, 15, 20, 30, 45 sec).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AutoResetNetworkCard() {
    val context = LocalContext.current
    var enabled by remember { mutableStateOf(AdShieldPreferences.isAutoResetNetworkEnabled(context)) }
    var resetMode by remember { mutableStateOf(AdShieldPreferences.getAutoResetMode(context)) }
    var waitSec by remember { mutableIntStateOf(AdShieldPreferences.getAutoResetWaitSec(context)) }
    var offDelaySec by remember { mutableIntStateOf(AdShieldPreferences.getAutoResetOffDelaySec(context)) }
    var notifyOnReset by remember { mutableStateOf(AdShieldPreferences.isAutoResetNotifyEnabled(context)) }
    val status by NetworkResetMonitor.statusFlow.collectAsStateWithLifecycle()
    val isResetting by NetworkResetMonitor.isResettingFlow.collectAsStateWithLifecycle()
    val resetStats by NetworkResetMonitor.resetStatsFlow.collectAsStateWithLifecycle()
    val isAccessibilityOn by YouTubeAdSkipService.isServiceEnabledFlow.collectAsStateWithLifecycle()
    val shizukuState by ShizukuManager.stateFlow.collectAsStateWithLifecycle()
    var hasRoot by remember { mutableStateOf(AirplaneModeToggler.hasSuBinary()) }
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                hasRoot = AirplaneModeToggler.hasSuBinary()
                ShizukuManager.refreshState(context)
                NetworkResetMonitor.refreshStats(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    val activeMethod = remember(hasRoot, shizukuState, isAccessibilityOn) {
        when {
            hasRoot -> AirplaneModeToggler.Method.ROOT
            shizukuState == ShizukuManager.State.READY -> AirplaneModeToggler.Method.SHIZUKU
            isAccessibilityOn -> AirplaneModeToggler.Method.ACCESSIBILITY
            else -> AirplaneModeToggler.Method.UNAVAILABLE
        }
    }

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
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            Icons.Default.AirplanemodeActive,
                            contentDescription = null,
                            tint = AdShieldColors.Cyan,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            "Auto reset network",
                            fontWeight = FontWeight.Bold,
                            color = AdShieldColors.TextPrimary
                        )
                    }
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "When mobile network drops (no network), automatically toggles Airplane Mode ON and OFF to reconnect. Ignored while on Wi-Fi.",
                        style = MaterialTheme.typography.bodySmall,
                        color = AdShieldColors.TextMuted
                    )
                }
                Spacer(Modifier.width(12.dp))
                Switch(
                    checked = enabled,
                    onCheckedChange = {
                        enabled = it
                        AdShieldPreferences.setAutoResetNetworkEnabled(context, it)
                        NetworkResetMonitor.syncWithPreferences(context)
                    },
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = AdShieldColors.OnCyan,
                        checkedTrackColor = AdShieldColors.Cyan
                    )
                )
            }

            AnimatedVisibility(visible = enabled) {
                Column(modifier = Modifier.padding(top = 14.dp)) {
                    Box(modifier = Modifier.fillMaxWidth().height(1.dp).background(AdShieldColors.Divider))
                    Spacer(Modifier.height(12.dp))

                    if (hasRoot || shizukuState == ShizukuManager.State.READY) {
                        Text(
                            "Reset mode (Shizuku / Root)",
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.SemiBold,
                            color = AdShieldColors.TextPrimary
                        )
                        Spacer(Modifier.height(6.dp))
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            listOf(
                                AdShieldPreferences.AUTO_RESET_MODE_AIRPLANE to "Airplane",
                                AdShieldPreferences.AUTO_RESET_MODE_MOBILE_DATA to "Mobile Data",
                                AdShieldPreferences.AUTO_RESET_MODE_WIFI to "Wi-Fi"
                            ).forEach { (modeKey, label) ->
                                FilterChip(
                                    selected = resetMode == modeKey,
                                    onClick = {
                                        resetMode = modeKey
                                        AdShieldPreferences.setAutoResetMode(context, modeKey)
                                    },
                                    label = { Text(label, fontSize = 12.sp, fontWeight = FontWeight.Bold) },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = AdShieldColors.CyanContainer,
                                        selectedLabelColor = AdShieldColors.Cyan
                                    )
                                )
                            }
                        }
                        Spacer(Modifier.height(12.dp))
                    }

                    DurationSelector(
                        label = "Wait before Airplane Mode ON",
                        selectedSec = waitSec,
                        onSelect = {
                            waitSec = it
                            AdShieldPreferences.setAutoResetWaitSec(context, it)
                        }
                    )

                    Spacer(Modifier.height(12.dp))

                    DurationSelector(
                        label = "Turn Airplane Mode OFF after",
                        selectedSec = offDelaySec,
                        onSelect = {
                            offDelaySec = it
                            AdShieldPreferences.setAutoResetOffDelaySec(context, it)
                        }
                    )

                    Spacer(Modifier.height(10.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            "Quiet notification on reset",
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.SemiBold,
                            color = AdShieldColors.TextPrimary
                        )
                        Switch(
                            checked = notifyOnReset,
                            onCheckedChange = {
                                notifyOnReset = it
                                AdShieldPreferences.setAutoResetNotifyEnabled(context, it)
                            },
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = AdShieldColors.OnCyan,
                                checkedTrackColor = AdShieldColors.Cyan
                            )
                        )
                    }

                    Spacer(Modifier.height(10.dp))

                    // Live status strip
                    Surface(
                        color = Color(0xFF060B16),
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, Color(0xFF141F32)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
                            Text(
                                text = "STATUS: $status",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (isResetting) AdShieldColors.Cyan else AdShieldColors.TextPrimary
                            )
                            val (countToday, lastTs) = resetStats
                            if (countToday > 0 || lastTs > 0L) {
                                Spacer(Modifier.height(3.dp))
                                val platformLocale = LocalLocale.current.platformLocale
                                val timeFormat = remember(platformLocale) { SimpleDateFormat("HH:mm:ss", platformLocale) }
                                val lastFormatted = if (lastTs > 0L) timeFormat.format(Date(lastTs)) else "—"
                                Text(
                                    text = "Resets today: $countToday • Last: $lastFormatted",
                                    fontSize = 11.sp,
                                    color = AdShieldColors.TextMuted
                                )
                            }
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = when (activeMethod) {
                                    AirplaneModeToggler.Method.ROOT ->
                                        "Mode: Root (silent, works even when screen is off)."
                                    AirplaneModeToggler.Method.SHIZUKU ->
                                        "Mode: Shizuku (silent, no Settings popup, works even when screen is off)."
                                    AirplaneModeToggler.Method.ACCESSIBILITY ->
                                        "Mode: Accessibility Settings (opens Connection & sharing / Airplane mode setting; requires screen unlocked)."
                                    AirplaneModeToggler.Method.UNAVAILABLE ->
                                        "Setup needed: enable Shizuku Support below (recommended, silent & screen off) or enable Accessibility Service."
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = if (activeMethod == AirplaneModeToggler.Method.UNAVAILABLE) Color(0xFFFFB74D) else AdShieldColors.TextMuted
                            )
                        }
                    }

                    Spacer(Modifier.height(10.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (activeMethod == AirplaneModeToggler.Method.UNAVAILABLE) {
                            OutlinedButton(
                                onClick = {
                                    try {
                                        context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
                                    } catch (_: Exception) {}
                                },
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.weight(1f),
                                colors = ButtonDefaults.outlinedButtonColors(contentColor = Color(0xFFFFB74D)),
                                border = BorderStroke(1.dp, Color(0xFF5C3E18))
                            ) {
                                Text("Enable Accessibility", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                        OutlinedButton(
                            onClick = { NetworkResetMonitor.triggerManualTestReset(context) },
                            enabled = !isResetting && activeMethod != AirplaneModeToggler.Method.UNAVAILABLE,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.weight(1f),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = AdShieldColors.Cyan),
                            border = BorderStroke(1.dp, Color(0xFF1E3250))
                        ) {
                            Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(15.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Test reset", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DurationSelector(
    label: String,
    selectedSec: Int,
    onSelect: (Int) -> Unit
) {
    Column {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(label, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold, color = AdShieldColors.TextPrimary)
            Text("${selectedSec}s", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, color = AdShieldColors.Cyan)
        }
        Spacer(Modifier.height(6.dp))
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            AdShieldPreferences.AUTO_RESET_DURATION_OPTIONS.forEach { sec ->
                FilterChip(
                    selected = selectedSec == sec,
                    onClick = { onSelect(sec) },
                    label = { Text("${sec}s", fontSize = 12.sp, fontWeight = FontWeight.Bold) },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = AdShieldColors.CyanContainer,
                        selectedLabelColor = AdShieldColors.Cyan
                    )
                )
            }
        }
    }
}
