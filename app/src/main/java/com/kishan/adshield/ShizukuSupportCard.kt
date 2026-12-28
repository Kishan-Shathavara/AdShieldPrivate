package com.kishan.adshield

import android.content.Intent
import android.net.Uri
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Security
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.kishan.adshield.shizuku.ShizukuManager
import com.kishan.adshield.ui.theme.AdShieldColors
import com.kishan.adshield.util.AdShieldPreferences

/**
 * Single master switch for optional Shizuku support across all supported features:
 *  - Silent Auto reset network (Airplane / Mobile Data / Wi-Fi, works screen off)
 *  - Disable/enable OEM ad system apps
 *  - Auto-grant WRITE_SECURE_SETTINGS for the Ad Skipper tile
 *  - One-tap Private DNS conflict fix
 *  - Silent Battery Optimization exemption
 *  - Per-app Background Firewall (RUN_ANY_IN_BACKGROUND)
 *
 * When OFF or when the Shizuku app is not installed/running, AdShield operates 100% normally.
 */
@Composable
fun ShizukuSupportCard() {
    val context = LocalContext.current
    var enabled by remember { mutableStateOf(AdShieldPreferences.isShizukuSupportEnabled(context)) }
    val shizukuState by ShizukuManager.stateFlow.collectAsStateWithLifecycle()
    val isInstalled by ShizukuManager.installedFlow.collectAsStateWithLifecycle()
    val autoApplyStatus by ShizukuManager.autoApplyStatusFlow.collectAsStateWithLifecycle()

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                ShizukuManager.refreshState(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(Unit) {
        ShizukuManager.refreshState(context)
    }

    LaunchedEffect(enabled, shizukuState) {
        if (enabled && shizukuState == ShizukuManager.State.READY) {
            ShizukuManager.autoApplyRecommendedFixes(context)
        } else if (!enabled) {
            ShizukuManager.resetAutoApplyFlag()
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
                            Icons.Default.Security,
                            contentDescription = null,
                            tint = AdShieldColors.Cyan,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            "Shizuku Support (Optional)",
                            fontWeight = FontWeight.Bold,
                            color = AdShieldColors.TextPrimary
                        )
                    }
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "One switch for all privileged features (silent Auto reset network, OEM ad app disabler, Private DNS fix, battery exemption, WRITE_SECURE_SETTINGS, and background firewall). Without Shizuku, everything works normally.",
                        style = MaterialTheme.typography.bodySmall,
                        color = AdShieldColors.TextMuted
                    )
                }
                Spacer(Modifier.width(12.dp))
                Switch(
                    checked = enabled,
                    onCheckedChange = { turnOn ->
                        enabled = turnOn
                        AdShieldPreferences.setShizukuSupportEnabled(context, turnOn)
                        val state = ShizukuManager.refreshState(context)
                        if (turnOn && state == ShizukuManager.State.NEEDS_PERMISSION) {
                            ShizukuManager.requestPermission()
                        }
                    },
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = AdShieldColors.OnCyan,
                        checkedTrackColor = AdShieldColors.Cyan
                    )
                )
            }

            AnimatedVisibility(visible = enabled) {
                Column(modifier = Modifier.padding(top = 12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Box(modifier = Modifier.fillMaxWidth().height(1.dp).background(AdShieldColors.Divider))

                    val (statusText, statusColor) = when {
                        !isInstalled -> "Shizuku app is not installed — operating in normal mode." to Color(0xFFFFB74D)
                        shizukuState == ShizukuManager.State.READY -> "Shizuku connected & active — privileged features enabled." to AdShieldColors.Emerald
                        shizukuState == ShizukuManager.State.NEEDS_PERMISSION -> "Shizuku is running — grant permission to activate." to AdShieldColors.Cyan
                        else -> "Shizuku is installed but not running — operating in normal mode." to Color(0xFFFFB74D)
                    }

                    Surface(
                        color = Color(0xFF060B16),
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, Color(0xFF141F32)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(
                                text = "STATUS: $statusText",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                color = statusColor
                            )
                            autoApplyStatus?.let {
                                Text(
                                    text = it,
                                    fontSize = 11.sp,
                                    color = AdShieldColors.Emerald
                                )
                            }
                            Text(
                                text = "How to set up (Android 11+, no root or PC):\n" +
                                    "1. Install the official Shizuku app.\n" +
                                    "2. Enable Developer Options → Wireless debugging.\n" +
                                    "3. Start Shizuku using Wireless debugging pairing.\n" +
                                    "4. Return here and tap Grant Shizuku Permission.\n" +
                                    "(After a reboot, restart Shizuku; until then AdShield falls back to normal mode automatically.)",
                                style = MaterialTheme.typography.bodySmall,
                                color = AdShieldColors.TextMuted
                            )
                        }
                    }

                    when {
                        !isInstalled -> {
                            OutlinedButton(
                                onClick = {
                                    try {
                                        context.startActivity(
                                            Intent(Intent.ACTION_VIEW, Uri.parse(ShizukuManager.SHIZUKU_DOWNLOAD_URL))
                                        )
                                    } catch (_: Exception) {}
                                },
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.fillMaxWidth(),
                                colors = ButtonDefaults.outlinedButtonColors(contentColor = Color(0xFFFFB74D)),
                                border = BorderStroke(1.dp, Color(0xFF5C3E18))
                            ) {
                                Text("Get Shizuku App (GitHub)", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                        shizukuState == ShizukuManager.State.NEEDS_PERMISSION -> {
                            Button(
                                onClick = { ShizukuManager.requestPermission() },
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.fillMaxWidth(),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = AdShieldColors.Emerald,
                                    contentColor = AdShieldColors.OnEmerald
                                )
                            ) {
                                Text("Grant Shizuku Permission", fontSize = 12.sp, fontWeight = FontWeight.Black)
                            }
                        }
                        shizukuState == ShizukuManager.State.NOT_RUNNING -> {
                            OutlinedButton(
                                onClick = {
                                    try {
                                        val launch = context.packageManager.getLaunchIntentForPackage(ShizukuManager.SHIZUKU_PACKAGE)
                                        if (launch != null) context.startActivity(launch)
                                    } catch (_: Exception) {}
                                },
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.fillMaxWidth(),
                                colors = ButtonDefaults.outlinedButtonColors(contentColor = AdShieldColors.Cyan),
                                border = BorderStroke(1.dp, Color(0xFF1E3250))
                            ) {
                                Text("Open Shizuku App", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }
        }
    }
}
