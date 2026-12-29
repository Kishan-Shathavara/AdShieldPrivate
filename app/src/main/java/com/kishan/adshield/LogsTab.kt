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
import androidx.compose.ui.platform.LocalLocale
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
fun LogsTab(
    logs: List<DnsLog>,
    aiLogs: List<DnsLog> = emptyList(),
    autoDetectedCount: Int = 0,
    onQuickToggleRule: (String, Boolean) -> Unit
) {
    var searchQuery by remember { mutableStateOf("") }
    var selectedFilter by remember { mutableStateOf("ALL") }
    val platformLocale = LocalLocale.current.platformLocale
    val timeFormatter = remember(platformLocale) { SimpleDateFormat("HH:mm:ss", platformLocale) }

    // Query AI-DETECTED rows directly from Room when the AI chip is selected so older
    // detections aren't hidden behind the 400-row mixed recent-logs window.
    val sourceLogs = if (selectedFilter == "AI") aiLogs else logs
    val filteredLogs = sourceLogs.filter {
        val matchesSearch = searchQuery.isBlank() || it.domain.contains(searchQuery, ignoreCase = true) || it.appName.contains(searchQuery, ignoreCase = true)
        val matchesFilter = when (selectedFilter) {
            "BLOCKED" -> it.isBlocked
            "AI" -> it.reason == "AI-DETECTED"
            "MEDIA" -> it.reason == "ACCESSIBILITY-SKIP"
            "ALLOWED" -> !it.isBlocked
            else -> true
        }
        matchesSearch && matchesFilter
    }

    Column(modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
        // Precision Search Bar
        OutlinedTextField(
            value = searchQuery,
            onValueChange = { searchQuery = it },
            placeholder = { Text("Filter domains, apps, or telemetry endpoints...", fontSize = 13.sp) },
            leadingIcon = { Icon(Icons.Default.Search, contentDescription = null, tint = Color(0xFF00E5FF), modifier = Modifier.size(18.dp)) },
            trailingIcon = {
                if (searchQuery.isNotEmpty()) {
                    IconButton(onClick = { searchQuery = "" }) {
                        Icon(Icons.Default.Close, contentDescription = "Clear", tint = Color(0xFF94A3B8), modifier = Modifier.size(16.dp))
                    }
                }
            },
            shape = RoundedCornerShape(14.dp),
            singleLine = true,
            modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
            colors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = Color(0xFF00E5FF),
                unfocusedBorderColor = Color(0xFF1B283E),
                focusedContainerColor = MaterialTheme.colorScheme.surfaceContainer,
                unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainer
            )
        )

        // Industrial Filter Chips
        Row(
            modifier = Modifier.fillMaxWidth().padding(vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            listOf("ALL", "BLOCKED", "AI", "MEDIA", "ALLOWED").forEach { filterTag ->
                val isSelected = selectedFilter == filterTag
                Surface(
                    onClick = { selectedFilter = filterTag },
                    shape = RoundedCornerShape(8.dp),
                    color = if (isSelected) Color(0xFF00E5FF) else Color(0xFF0E1628),
                    border = BorderStroke(1.dp, if (isSelected) Color(0xFF00E5FF) else Color(0xFF1F2D44))
                ) {
                    Text(
                        filterTag,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 0.5.sp,
                        color = if (isSelected) Color(0xFF030712) else Color(0xFF94A3B8),
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                    )
                }
            }
        }

        if (filteredLogs.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(horizontal = 24.dp)) {
                    Icon(Icons.Default.FilterList, contentDescription = null, tint = Color(0xFF334155), modifier = Modifier.size(36.dp))
                    Spacer(Modifier.height(8.dp))
                    Text(
                        if (selectedFilter == "AI") "NO RECENT AI-DETECTED LOGS" else "NO NETWORK ACTIVITY RECORDED",
                        color = Color(0xFF64748B),
                        fontWeight = FontWeight.Bold,
                        fontSize = 12.sp,
                        letterSpacing = 1.sp,
                        textAlign = TextAlign.Center
                    )
                    if (selectedFilter == "AI" && autoDetectedCount > 0) {
                        val ruleLabel = if (autoDetectedCount == 1) "rule" else "rules"
                        Spacer(Modifier.height(6.dp))
                        Text(
                            "$autoDetectedCount saved AI-detected $ruleLabel exist in the " +
                                "Rules tab (logs may have been cleared or pruned).",
                            color = Color(0xFF94A3B8),
                            fontSize = 11.sp,
                            textAlign = TextAlign.Center
                        )
                    }
                }
            }
        } else {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp), contentPadding = PaddingValues(bottom = 24.dp)) {
                items(filteredLogs, key = { it.id }) { log ->
                    Card(
                        shape = RoundedCornerShape(14.dp),
                        colors = CardDefaults.cardColors(
                            containerColor = when {
                                log.reason == "AI-DETECTED" -> Color(0xFF121E38)
                                log.isBlocked -> Color(0xFF200F14)
                                else -> MaterialTheme.colorScheme.surfaceContainer
                            }
                        ),
                        border = BorderStroke(
                            1.dp,
                            when {
                                log.reason == "AI-DETECTED" -> Color(0xFF1E3A66)
                                log.isBlocked -> Color(0xFF3D161B)
                                else -> Color(0xFF19253B)
                            }
                        ),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp).fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = log.domain,
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 13.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    color = Color(0xFFF1F5F9)
                                )
                                Spacer(Modifier.height(4.dp))
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        text = "${log.appName} • ${timeFormatter.format(Date(log.timestamp))}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = Color(0xFF94A3B8),
                                        fontSize = 11.sp
                                    )
                                    Spacer(Modifier.width(8.dp))
                                    Surface(
                                        color = when (log.reason) {
                                            "AI-DETECTED" -> Color(0xFF003844)
                                            "ACCESSIBILITY-SKIP" -> Color(0xFF28184C)
                                            "BLOCKLIST" -> Color(0xFF450D0A)
                                            else -> Color(0xFF003817)
                                        },
                                        shape = RoundedCornerShape(4.dp),
                                        border = BorderStroke(
                                            1.dp,
                                            when (log.reason) {
                                                "AI-DETECTED" -> Color(0xFF00E5FF)
                                                "ACCESSIBILITY-SKIP" -> Color(0xFF8B5CF6)
                                                "BLOCKLIST" -> Color(0xFFFF3B30)
                                                else -> Color(0xFF00E676)
                                            }
                                        )
                                    ) {
                                        Text(
                                            log.reason,
                                            fontSize = 9.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = when (log.reason) {
                                                "AI-DETECTED" -> Color(0xFF80F0FF)
                                                "ACCESSIBILITY-SKIP" -> Color(0xFFDDD6FE)
                                                "BLOCKLIST" -> Color(0xFFFFB4AB)
                                                else -> Color(0xFFA7F3D0)
                                            },
                                            modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                                        )
                                    }
                                }
                                if (log.reason == "AI-DETECTED") {
                                    val assessment = remember(log.domain) { OnDeviceRiskModel.scoreDomain(log.domain) }
                                    val detail = if (assessment.reasons.isNotEmpty()) {
                                        "ML Risk: ${assessment.riskScore}/100 • ${assessment.summary()}"
                                    } else {
                                        "Matched whole-label ad/telemetry heuristic"
                                    }
                                    Spacer(Modifier.height(3.dp))
                                    Text(
                                        text = detail,
                                        fontSize = 10.sp,
                                        color = Color(0xFF80F0FF),
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }

                            Spacer(Modifier.width(8.dp))

                            // Tactile Quick Block/Allow Switch
                            Surface(
                                onClick = {
                                    if (log.reason != "ACCESSIBILITY-SKIP") {
                                        onQuickToggleRule(log.domain, log.isBlocked)
                                    }
                                },
                                shape = RoundedCornerShape(8.dp),
                                color = if (log.isBlocked) Color(0xFF320E13) else Color(0xFF0A2B19),
                                border = BorderStroke(1.dp, if (log.isBlocked) Color(0xFFFF3B30) else Color(0xFF00E676))
                            ) {
                                Text(
                                    if (log.isBlocked) "BLOCK" else "ALLOW",
                                    fontWeight = FontWeight.Black,
                                    fontSize = 10.sp,
                                    letterSpacing = 0.5.sp,
                                    color = if (log.isBlocked) Color(0xFFFF3B30) else Color(0xFF00E676),
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

