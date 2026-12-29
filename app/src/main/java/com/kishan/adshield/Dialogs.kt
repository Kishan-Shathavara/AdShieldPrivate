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
fun AppBypassDialog(onDismiss: () -> Unit) {
    val context = LocalContext.current
    var searchQuery by remember { mutableStateOf("") }
    var bypassedSet by remember { mutableStateOf(AdShieldPreferences.getBypassedApps(context)) }
    var isLoading by remember { mutableStateOf(true) }
    var quickStatus by remember { mutableStateOf<String?>(null) }

    val installedApps by produceState<List<InstalledAppItem>>(initialValue = emptyList()) {
        withContext(Dispatchers.IO) {
            val pm = context.packageManager
            val launchIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
            val launchablePackages = try {
                pm.queryIntentActivities(launchIntent, 0).map { it.activityInfo.packageName }.toSet()
            } catch (_: Exception) {
                emptySet()
            }

            val packages = try {
                pm.getInstalledPackages(0)
            } catch (_: Exception) {
                emptyList()
            }

            val list = packages.mapNotNull { pkg ->
                val appInfo = pkg.applicationInfo ?: return@mapNotNull null
                val isSystem = (appInfo.flags and android.content.pm.ApplicationInfo.FLAG_SYSTEM) != 0
                val isUpdated = (appInfo.flags and android.content.pm.ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) != 0
                val isLaunchable = launchablePackages.contains(pkg.packageName)

                if (isLaunchable || !isSystem || isUpdated || bypassedSet.contains(pkg.packageName)) {
                    val appName = try {
                        pm.getApplicationLabel(appInfo).toString()
                    } catch (_: Exception) {
                        pkg.packageName
                    }
                    InstalledAppItem(
                        name = appName,
                        packageName = pkg.packageName,
                        isBypassed = bypassedSet.contains(pkg.packageName)
                    )
                } else null
            }.sortedWith(compareByDescending<InstalledAppItem> { it.isBypassed }.thenBy { it.name.lowercase() })

            value = list
            isLoading = false
        }
    }

    val filteredApps = installedApps.filter {
        searchQuery.isBlank() || it.name.contains(searchQuery, ignoreCase = true) || it.packageName.contains(searchQuery, ignoreCase = true)
    }
    val detectedBankingApps = remember(installedApps) {
        BankingApps.findInstalled(installedApps.map { it.packageName }.toSet())
    }
    val missingBankingCount = remember(detectedBankingApps, bypassedSet) {
        detectedBankingApps.count { it !in bypassedSet }
    }

    Dialog(onDismissRequest = onDismiss) {
        Card(
            modifier = Modifier.fillMaxWidth().fillMaxHeight(0.85f),
            shape = RoundedCornerShape(24.dp),
            border = BorderStroke(1.dp, Color(0xFF243656)),
            colors = CardDefaults.cardColors(containerColor = Color(0xFF090F1C))
        ) {
            Column(modifier = Modifier.fillMaxSize().padding(18.dp)) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Column {
                        Text("CONFIGURE BYPASSED APPS", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Black, letterSpacing = 0.8.sp, color = Color(0xFFF1F5F9))
                        Text("Exempt from VPN ad-blocking & auto-pause Accessibility", style = MaterialTheme.typography.bodySmall, color = Color(0xFF94A3B8))
                    }
                    IconButton(onClick = onDismiss, modifier = Modifier.size(32.dp)) {
                        Icon(Icons.Default.Close, contentDescription = "Close", tint = Color(0xFF94A3B8))
                    }
                }

                Spacer(Modifier.height(12.dp))

                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    placeholder = { Text("Search installed apps...", fontSize = 13.sp) },
                    leadingIcon = { Icon(Icons.Default.Search, contentDescription = null, tint = Color(0xFF00E5FF), modifier = Modifier.size(18.dp)) },
                    trailingIcon = {
                        if (searchQuery.isNotEmpty()) {
                            IconButton(onClick = { searchQuery = "" }) {
                                Icon(Icons.Default.Close, contentDescription = "Clear", tint = Color(0xFF94A3B8), modifier = Modifier.size(16.dp))
                            }
                        }
                    },
                    shape = RoundedCornerShape(12.dp),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = Color(0xFF00E5FF),
                        unfocusedBorderColor = Color(0xFF1B283E),
                        focusedContainerColor = Color(0xFF0D1526),
                        unfocusedContainerColor = Color(0xFF0D1526)
                    )
                )

                if (!isLoading && detectedBankingApps.isNotEmpty()) {
                    Spacer(Modifier.height(10.dp))
                    OutlinedButton(
                        onClick = {
                            val updated = bypassedSet + detectedBankingApps
                            AdShieldPreferences.setBypassedApps(context, updated)
                            val added = updated.size - bypassedSet.size
                            bypassedSet = updated
                            quickStatus = if (added > 0) {
                                "Added $added banking/UPI app(s). Close & tap Restart VPN to apply."
                            } else {
                                "All ${detectedBankingApps.size} detected banking/UPI app(s) are already bypassed."
                            }
                        },
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth(),
                        colors = ButtonDefaults.outlinedButtonColors(
                            contentColor = if (missingBankingCount > 0) Color(0xFF00E676) else Color(0xFF80F0FF)
                        ),
                        border = BorderStroke(
                            1.dp,
                            if (missingBankingCount > 0) Color(0xFF00E676).copy(alpha = 0.6f) else Color(0xFF1E3250)
                        )
                    ) {
                        Icon(Icons.Default.AccountBalance, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(
                            if (missingBankingCount > 0) {
                                "Bypass Banking & UPI Apps (+$missingBankingCount)"
                            } else {
                                "All Banking & UPI Apps Bypassed (${detectedBankingApps.size})"
                            },
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    quickStatus?.let {
                        Spacer(Modifier.height(4.dp))
                        Text(it, style = MaterialTheme.typography.labelSmall, color = Color(0xFF00E676))
                    }
                }

                Spacer(Modifier.height(12.dp))

                if (isLoading) {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(modifier = Modifier.size(28.dp), color = Color(0xFF00E5FF))
                    }
                } else if (filteredApps.isEmpty()) {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text(
                            text = if (searchQuery.isBlank()) "No apps found" else "No apps matching '$searchQuery'",
                            color = Color(0xFF94A3B8),
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                } else {
                    LazyColumn(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(filteredApps, key = { it.packageName }) { app ->
                            val isBypassed = bypassedSet.contains(app.packageName)
                            Card(
                                shape = RoundedCornerShape(12.dp),
                                colors = CardDefaults.cardColors(containerColor = Color(0xFF0D1526)),
                                border = BorderStroke(1.dp, if (isBypassed) Color(0xFF00E5FF).copy(alpha = 0.5f) else Color(0xFF1B283E)),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp).fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(app.name, fontWeight = FontWeight.Bold, color = Color(0xFFF1F5F9), fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        Text(app.packageName, style = MaterialTheme.typography.labelSmall, fontFamily = FontFamily.Monospace, color = Color(0xFF64748B), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    }
                                    Switch(
                                        checked = isBypassed,
                                        onCheckedChange = {
                                            AdShieldPreferences.toggleAppBypass(context, app.packageName)
                                            bypassedSet = AdShieldPreferences.getBypassedApps(context)
                                        },
                                        colors = SwitchDefaults.colors(checkedThumbColor = Color(0xFF030712), checkedTrackColor = Color(0xFF00E5FF))
                                    )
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
fun AddSourceDialog(onDismiss: () -> Unit, onAddSource: (String, String) -> Unit) {
    var name by remember { mutableStateOf("") }
    var url by remember { mutableStateOf("") }
    val urlValid = url.isBlank() || AdShieldPreferences.isValidHttpsUrl(url.trim())

    Dialog(onDismissRequest = onDismiss) {
        Card(
            shape = RoundedCornerShape(24.dp),
            colors = CardDefaults.cardColors(containerColor = Color(0xFF090F1C)),
            border = BorderStroke(1.dp, Color(0xFF243656)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Text("SUBSCRIBE TO THREAT FEED", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Black, letterSpacing = 0.8.sp, color = Color(0xFFF1F5F9))
                Text("Supports standard hosts format from GitHub, AdAway, OISD, Hagezi, or any plain-text domain URL.", style = MaterialTheme.typography.bodySmall, color = Color(0xFF94A3B8))

                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Feed Name (e.g. OISD Basic)") },
                    shape = RoundedCornerShape(12.dp),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = Color(0xFF00E5FF),
                        unfocusedBorderColor = Color(0xFF1B283E),
                        focusedContainerColor = Color(0xFF0D1526),
                        unfocusedContainerColor = Color(0xFF0D1526)
                    )
                )

                OutlinedTextField(
                    value = url,
                    onValueChange = { url = it },
                    label = { Text("Feed URL (https://...)") },
                    isError = !urlValid,
                    supportingText = { if (!urlValid) Text("Only https:// feeds are accepted") },
                    shape = RoundedCornerShape(12.dp),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = Color(0xFF00E5FF),
                        unfocusedBorderColor = Color(0xFF1B283E),
                        focusedContainerColor = Color(0xFF0D1526),
                        unfocusedContainerColor = Color(0xFF0D1526)
                    )
                )

                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = onDismiss) { Text("Cancel", color = Color(0xFF94A3B8)) }
                    Spacer(Modifier.width(8.dp))
                    Button(
                        onClick = {
                            if (name.isNotBlank() && url.isNotBlank() && urlValid) {
                                onAddSource(name, url)
                            }
                        },
                        shape = RoundedCornerShape(10.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF00E5FF), contentColor = Color(0xFF030712))
                    ) {
                        Text("Add Threat Feed", fontWeight = FontWeight.Black)
                    }
                }
            }
        }
    }
}

/**
 * Optional Shizuku-powered per-app background execution limiter (`RUN_ANY_IN_BACKGROUND`).
 * Only opened when Shizuku is ready; completely reversible per app.
 */
@Composable
fun BackgroundFirewallDialog(onDismiss: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var searchQuery by remember { mutableStateOf("") }
    var isLoading by remember { mutableStateOf(true) }
    var restrictedMap by remember { mutableStateOf<Map<String, Boolean>>(emptyMap()) }
    var statusText by remember { mutableStateOf<String?>(null) }

    val apps by produceState<List<InstalledAppItem>>(initialValue = emptyList()) {
        withContext(Dispatchers.IO) {
            val pm = context.packageManager
            val launchIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
            val launchable = try {
                pm.queryIntentActivities(launchIntent, 0).map { it.activityInfo.packageName }.toSet()
            } catch (_: Exception) {
                emptySet()
            }
            val list = launchable
                .filter { it != context.packageName }
                .mapNotNull { pkg ->
                    try {
                        val ai = pm.getApplicationInfo(pkg, 0)
                        InstalledAppItem(pm.getApplicationLabel(ai).toString(), pkg, false)
                    } catch (_: Exception) {
                        null
                    }
                }
                .sortedBy { it.name.lowercase() }
            value = list
            isLoading = false
        }
    }

    val filtered = apps.filter {
        searchQuery.isBlank() || it.name.contains(searchQuery, true) || it.packageName.contains(searchQuery, true)
    }

    Dialog(onDismissRequest = onDismiss) {
        Card(
            modifier = Modifier.fillMaxWidth().fillMaxHeight(0.85f),
            shape = RoundedCornerShape(24.dp),
            border = BorderStroke(1.dp, Color(0xFF243656)),
            colors = CardDefaults.cardColors(containerColor = Color(0xFF090F1C))
        ) {
            Column(modifier = Modifier.fillMaxSize().padding(18.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            "BACKGROUND FIREWALL",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Black,
                            letterSpacing = 0.8.sp,
                            color = Color(0xFFF1F5F9)
                        )
                        Text(
                            "Restrict noisy apps via Shizuku (RUN_ANY_IN_BACKGROUND)",
                            style = MaterialTheme.typography.bodySmall,
                            color = Color(0xFF94A3B8)
                        )
                    }
                    IconButton(onClick = onDismiss, modifier = Modifier.size(32.dp)) {
                        Icon(Icons.Default.Close, contentDescription = "Close", tint = Color(0xFF94A3B8))
                    }
                }

                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    placeholder = { Text("Search installed apps...", fontSize = 13.sp) },
                    leadingIcon = { Icon(Icons.Default.Search, contentDescription = null, tint = Color(0xFF00E5FF), modifier = Modifier.size(18.dp)) },
                    shape = RoundedCornerShape(12.dp),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = Color(0xFF00E5FF),
                        unfocusedBorderColor = Color(0xFF1B283E),
                        focusedContainerColor = Color(0xFF0D1526),
                        unfocusedContainerColor = Color(0xFF0D1526)
                    )
                )

                statusText?.let {
                    Spacer(Modifier.height(6.dp))
                    Text(it, style = MaterialTheme.typography.labelSmall, color = Color(0xFF80F0FF))
                }

                Spacer(Modifier.height(10.dp))
                if (isLoading) {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(modifier = Modifier.size(28.dp), color = Color(0xFF00E5FF))
                    }
                } else {
                    LazyColumn(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(filtered, key = { it.packageName }) { app ->
                            LaunchedEffect(app.packageName) {
                                if (!restrictedMap.containsKey(app.packageName)) {
                                    val r = ShizukuManager.isBackgroundRestricted(context, app.packageName)
                                    restrictedMap = restrictedMap + (app.packageName to r)
                                }
                            }
                            val restricted = restrictedMap[app.packageName] == true
                            Card(
                                shape = RoundedCornerShape(12.dp),
                                colors = CardDefaults.cardColors(containerColor = Color(0xFF0D1526)),
                                border = BorderStroke(1.dp, if (restricted) Color(0xFF00E5FF).copy(alpha = 0.5f) else Color(0xFF1B283E)),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp).fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(app.name, fontWeight = FontWeight.Bold, color = Color(0xFFF1F5F9), fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        Text(app.packageName, style = MaterialTheme.typography.labelSmall, fontFamily = FontFamily.Monospace, color = Color(0xFF64748B), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    }
                                    Switch(
                                        checked = restricted,
                                        onCheckedChange = { shouldRestrict ->
                                            scope.launch {
                                                val ok = ShizukuManager.setBackgroundRestricted(context, app.packageName, shouldRestrict)
                                                if (ok) {
                                                    restrictedMap = restrictedMap + (app.packageName to shouldRestrict)
                                                    statusText = "${app.name}: background ${if (shouldRestrict) "restricted" else "allowed"}"
                                                } else {
                                                    statusText = "Failed to update ${app.name}"
                                                }
                                            }
                                        },
                                        colors = SwitchDefaults.colors(checkedThumbColor = Color(0xFF030712), checkedTrackColor = Color(0xFF00E5FF))
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
