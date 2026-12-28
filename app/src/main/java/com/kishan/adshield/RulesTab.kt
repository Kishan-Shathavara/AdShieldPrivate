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
fun RulesTab(
    customRules: List<CustomRule>,
    blocklistSources: List<BlocklistSource>,
    isSyncing: Boolean,
    ruleCount: Int,
    onAddRule: (String, Boolean) -> Unit,
    onDeleteRule: (CustomRule) -> Unit,
    onClearAutoDetected: () -> Unit,
    onToggleSource: (BlocklistSource) -> Unit,
    onDeleteSource: (BlocklistSource) -> Unit,
    onOpenAddSourceDialog: () -> Unit,
    onSyncHosts: () -> Unit
) {
    var domainInput by remember { mutableStateOf("") }

    val infiniteTransition = rememberInfiniteTransition(label = "sync_spinner")
    val syncRotation by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(1000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "sync_rotation"
    )

    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp),
        contentPadding = PaddingValues(top = 16.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Multi-Source Sync Engine Card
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
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column {
                            Text("GLOBAL THREAT SIGNATURE DATABASE", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Black, letterSpacing = 0.8.sp, color = Color(0xFFF1F5F9))
                            Text("$ruleCount total ad, tracker, and telemetry domains active in RAM", style = MaterialTheme.typography.bodySmall, color = Color(0xFF94A3B8))
                        }
                    }
                    Spacer(Modifier.height(14.dp))
                    Button(
                        onClick = onSyncHosts,
                        enabled = !isSyncing,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth().height(48.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF00E5FF), contentColor = Color(0xFF030712))
                    ) {
                        Icon(
                            Icons.Default.Sync,
                            contentDescription = null,
                            modifier = Modifier
                                .size(18.dp)
                                .then(if (isSyncing) Modifier.rotate(syncRotation) else Modifier)
                        )
                        Spacer(Modifier.width(10.dp))
                        Text(
                            if (isSyncing) "FETCHING & COMPILING REMOTE HOSTS..." else "SYNC ALL THREAT SIGNATURE SOURCES NOW",
                            fontWeight = FontWeight.Black,
                            fontSize = 12.sp,
                            letterSpacing = 0.5.sp
                        )
                    }
                }
            }
        }

        // Subscribed Blocklist Sources Header
        item {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("// SUBSCRIBED HOST FEEDS (${blocklistSources.size})", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, letterSpacing = 1.sp, color = Color(0xFF64748B))
                Surface(
                    onClick = onOpenAddSourceDialog,
                    shape = RoundedCornerShape(8.dp),
                    color = Color(0xFF101B2E),
                    border = BorderStroke(1.dp, Color(0xFF1E3250))
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                    ) {
                        Icon(Icons.Default.Add, contentDescription = null, tint = Color(0xFF00E5FF), modifier = Modifier.size(14.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Add Custom Feed", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = Color(0xFF00E5FF))
                    }
                }
            }
        }

        items(blocklistSources, key = { it.url }) { source ->
            Card(
                shape = RoundedCornerShape(14.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                border = BorderStroke(1.dp, Color(0xFF19253B)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp).fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(source.name, fontWeight = FontWeight.Bold, color = Color(0xFFF1F5F9), fontSize = 13.sp)
                        Text(
                            text = if (source.ruleCount > 0) "${source.ruleCount} signatures active" else source.url,
                            style = MaterialTheme.typography.labelSmall,
                            color = Color(0xFF94A3B8),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Switch(
                            checked = source.isEnabled,
                            onCheckedChange = { onToggleSource(source) },
                            colors = SwitchDefaults.colors(checkedThumbColor = Color(0xFF030712), checkedTrackColor = Color(0xFF00E5FF))
                        )
                        Spacer(Modifier.width(4.dp))
                        IconButton(onClick = { onDeleteSource(source) }, modifier = Modifier.size(32.dp)) {
                            Icon(Icons.Default.DeleteOutline, contentDescription = "Delete Feed", tint = Color(0xFF64748B), modifier = Modifier.size(18.dp))
                        }
                    }
                }
            }
        }

        // Custom Rule Input
        item {
            Text("// MANUAL SIGNATURE INJECTION", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, letterSpacing = 1.sp, color = Color(0xFF64748B))
        }

        item {
            OutlinedTextField(
                value = domainInput,
                onValueChange = { domainInput = it },
                placeholder = { Text("domain.com or ads.tracker.net", fontSize = 13.sp, fontFamily = FontFamily.Monospace) },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth(),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = Color(0xFF00E5FF),
                    unfocusedBorderColor = Color(0xFF1B283E),
                    focusedContainerColor = MaterialTheme.colorScheme.surfaceContainer,
                    unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainer
                )
            )
        }

        item {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Button(
                    onClick = {
                        if (domainInput.isNotBlank()) {
                            onAddRule(domainInput, true)
                            domainInput = ""
                        }
                    },
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFFF3B30), contentColor = Color(0xFFFFFFFF))
                ) {
                    Icon(Icons.Default.Block, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Block Domain", fontWeight = FontWeight.Bold)
                }
                OutlinedButton(
                    onClick = {
                        if (domainInput.isNotBlank()) {
                            onAddRule(domainInput, false)
                            domainInput = ""
                        }
                    },
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = Color(0xFF00E676)),
                    border = BorderStroke(1.dp, Color(0xFF00E676))
                ) {
                    Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Whitelist", fontWeight = FontWeight.Bold)
                }
            }
        }

        // Custom & AI Rules Header
        item {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("// ENFORCED CUSTOM & AI RULES (${customRules.size})", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, letterSpacing = 1.sp, color = Color(0xFF64748B))
                if (customRules.any { it.source == "AUTO-DETECTED" }) {
                    TextButton(onClick = onClearAutoDetected) {
                        Text("Purge AI Rules", color = Color(0xFFFF3B30), fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }

        items(customRules, key = { it.domain }) { rule ->
            Card(
                shape = RoundedCornerShape(12.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                border = BorderStroke(1.dp, Color(0xFF19253B)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp).fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(rule.domain, fontWeight = FontWeight.SemiBold, fontFamily = FontFamily.Monospace, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, color = Color(0xFFF1F5F9))
                        Text(
                            text = "${rule.source} • " + if (rule.isBlocked) "QUARANTINE BLOCKED" else "EXEMPT WHITELIST",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = if (rule.isBlocked) Color(0xFFFF3B30) else Color(0xFF00E676)
                        )
                    }
                    IconButton(onClick = { onDeleteRule(rule) }, modifier = Modifier.size(32.dp)) {
                        Icon(Icons.Default.Delete, contentDescription = "Delete", tint = Color(0xFF64748B), modifier = Modifier.size(16.dp))
                    }
                }
            }
        }
    }
}

