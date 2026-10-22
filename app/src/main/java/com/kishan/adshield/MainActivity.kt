@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
package com.kishan.adshield

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.net.VpnService
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.kishan.adshield.accessibility.YouTubeAdSkipService
import com.kishan.adshield.data.*
import com.kishan.adshield.util.AdShieldPreferences
import com.kishan.adshield.util.AutoStartHelper
import com.kishan.adshield.vpn.AdBlockVpnService
import com.kishan.adshield.vpn.DnsCache
import com.kishan.adshield.worker.BlocklistSyncWorker
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.*

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        BlocklistSyncWorker.schedule12HourSync(applicationContext)

        setContent {
            val cyberDarkColorScheme = darkColorScheme(
                primary = Color(0xFF00E5FF),
                onPrimary = Color(0xFF070B19),
                primaryContainer = Color(0xFF0D253A),
                onPrimaryContainer = Color(0xFF80F0FF),
                secondary = Color(0xFF7C4DFF),
                onSecondary = Color(0xFFFFFFFF),
                secondaryContainer = Color(0xFF221545),
                onSecondaryContainer = Color(0xFFD1BFFF),
                tertiary = Color(0xFF00F5D4),
                background = Color(0xFF060B18),
                surface = Color(0xFF0D152B),
                surfaceVariant = Color(0xFF14203D),
                error = Color(0xFFFF5252),
                errorContainer = Color(0xFF451111)
            )

            MaterialTheme(colorScheme = cyberDarkColorScheme) {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background
                ) {
                    AdShieldApp()
                }
            }
        }
    }
}

data class InstalledAppItem(
    val name: String,
    val packageName: String,
    val isBypassed: Boolean
)

@Composable
fun AdShieldApp() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val dao = remember { AppDatabase.getInstance(context).dao() }

    val isVpnRunning by AdBlockVpnService.isRunningFlow.collectAsState()
    val isYtSkipEnabled by YouTubeAdSkipService.isServiceEnabledFlow.collectAsState()
    val logs by dao.getRecentLogs().collectAsState(initial = emptyList())
    val blockedCount by dao.getBlockedCount().collectAsState(initial = 0)
    val allowedCount by dao.getAllowedCount().collectAsState(initial = 0)
    val autoDetectedCount by dao.getAutoDetectedCount().collectAsState(initial = 0)
    val ytSkippedCount by dao.getYtSkippedCount().collectAsState(initial = 0)
    val customRules by dao.getAllRules().collectAsState(initial = emptyList())
    val blocklistSources by dao.getAllSources().collectAsState(initial = emptyList())
    val topBlockedDomains by dao.getTopBlockedDomains().collectAsState(initial = emptyList())
    val topTrackingApps by dao.getTopTrackingApps().collectAsState(initial = emptyList())

    var selectedTab by remember { mutableIntStateOf(0) }
    var ruleCount by remember { mutableIntStateOf(BlocklistManager.getRuleCount()) }
    var isSyncing by remember { mutableStateOf(false) }
    var showBypassDialog by remember { mutableStateOf(false) }
    var showAddSourceDialog by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        BlocklistManager.initialize(context)
        ruleCount = BlocklistManager.getRuleCount()
    }

    val vpnPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val intent = Intent(context, AdBlockVpnService::class.java).apply {
                action = AdBlockVpnService.ACTION_START
            }
            context.startForegroundService(intent)
        }
    }

    val toggleVpn: () -> Unit = {
        if (isVpnRunning) {
            val intent = Intent(context, AdBlockVpnService::class.java).apply {
                action = AdBlockVpnService.ACTION_STOP
            }
            context.startService(intent)
        } else {
            val prepareIntent = VpnService.prepare(context)
            if (prepareIntent != null) {
                vpnPermissionLauncher.launch(prepareIntent)
            } else {
                val intent = Intent(context, AdBlockVpnService::class.java).apply {
                    action = AdBlockVpnService.ACTION_START
                }
                context.startForegroundService(intent)
            }
        }
    }

    Scaffold(
        topBar = {
            CenterAlignedTopAppBar(
                colors = TopAppBarDefaults.centerAlignedTopAppBarColors(containerColor = Color(0xFF060B18)),
                title = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(28.dp)
                                .clip(CircleShape)
                                .background(Brush.radialGradient(listOf(Color(0xFF00E5FF), Color(0xFF7C4DFF)))),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Default.Shield, contentDescription = null, tint = Color(0xFF060B18), modifier = Modifier.size(18.dp))
                        }
                        Spacer(Modifier.width(10.dp))
                        Text("AdShield Private v2.2", fontWeight = FontWeight.ExtraBold, letterSpacing = 0.5.sp, color = Color(0xFFE2E8F0))
                    }
                },
                actions = {
                    if (selectedTab == 1) {
                        IconButton(onClick = { scope.launch { dao.clearLogs() } }) {
                            Icon(Icons.Default.DeleteSweep, contentDescription = "Clear Logs", tint = Color(0xFF94A3B8))
                        }
                    }
                }
            )
        },
        bottomBar = {
            NavigationBar(containerColor = Color(0xFF0A1024), tonalElevation = 8.dp) {
                NavigationBarItem(selected = selectedTab == 0, onClick = { selectedTab = 0 }, icon = { Icon(Icons.Default.Shield, contentDescription = null) }, label = { Text("Shield") })
                NavigationBarItem(selected = selectedTab == 1, onClick = { selectedTab = 1 }, icon = { Icon(Icons.Default.ListAlt, contentDescription = null) }, label = { Text("Live Logs") })
                NavigationBarItem(selected = selectedTab == 2, onClick = { selectedTab = 2 }, icon = { Icon(Icons.Default.Storage, contentDescription = null) }, label = { Text("Hosts & AI") })
                NavigationBarItem(selected = selectedTab == 3, onClick = { selectedTab = 3 }, icon = { Icon(Icons.Default.Settings, contentDescription = null) }, label = { Text("Settings") })
            }
        }
    ) { padding ->
        Box(modifier = Modifier.padding(padding).fillMaxSize()) {
            when (selectedTab) {
                0 -> DashboardTab(
                    isVpnRunning = isVpnRunning,
                    isYtSkipEnabled = isYtSkipEnabled,
                    blockedCount = blockedCount,
                    allowedCount = allowedCount,
                    autoDetectedCount = autoDetectedCount,
                    ytSkippedCount = ytSkippedCount,
                    ruleCount = ruleCount,
                    topBlockedDomains = topBlockedDomains,
                    topTrackingApps = topTrackingApps,
                    onToggleVpn = toggleVpn,
                    onOpenAccessibility = { context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }
                )
                1 -> LogsTab(
                    logs = logs,
                    onQuickToggleRule = { domain, currentlyBlocked ->
                        scope.launch {
                            dao.insertRule(CustomRule(domain, !currentlyBlocked, "USER"))
                            BlocklistManager.reloadCustomRules(context)
                        }
                    }
                )
                2 -> RulesTab(
                    customRules = customRules,
                    blocklistSources = blocklistSources,
                    isSyncing = isSyncing,
                    ruleCount = ruleCount,
                    onAddRule = { domain, isBlocked ->
                        scope.launch {
                            dao.insertRule(CustomRule(domain.lowercase().trim(), isBlocked, "USER"))
                            BlocklistManager.reloadCustomRules(context)
                            ruleCount = BlocklistManager.getRuleCount()
                        }
                    },
                    onDeleteRule = { rule ->
                        scope.launch {
                            dao.deleteRule(rule)
                            BlocklistManager.reloadCustomRules(context)
                        }
                    },
                    onClearAutoDetected = {
                        scope.launch {
                            dao.deleteAutoDetectedRules()
                            BlocklistManager.reloadCustomRules(context)
                            ruleCount = BlocklistManager.getRuleCount()
                        }
                    },
                    onToggleSource = { source ->
                        scope.launch {
                            dao.insertSource(source.copy(isEnabled = !source.isEnabled))
                        }
                    },
                    onDeleteSource = { source ->
                        scope.launch {
                            dao.deleteSource(source)
                        }
                    },
                    onOpenAddSourceDialog = { showAddSourceDialog = true },
                    onSyncHosts = {
                        scope.launch {
                            isSyncing = true
                            try {
                                BlocklistManager.syncAllRemoteHosts(context)
                                ruleCount = BlocklistManager.getRuleCount()
                            } catch (e: Exception) {}
                            isSyncing = false
                        }
                    }
                )
                3 -> SettingsTab(
                    onOpenAppBypass = { showBypassDialog = true }
                )
            }
        }
    }

    if (showBypassDialog) {
        AppBypassDialog(onDismiss = { showBypassDialog = false })
    }

    if (showAddSourceDialog) {
        AddSourceDialog(
            onDismiss = { showAddSourceDialog = false },
            onAddSource = { name, url ->
                scope.launch {
                    dao.insertSource(BlocklistSource(url = url.trim(), name = name.trim()))
                    showAddSourceDialog = false
                }
            }
        )
    }
}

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
    val powerManager = remember { context.getSystemService(Context.POWER_SERVICE) as PowerManager }
    var isIgnoringBattery by remember {
        mutableStateOf(
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                powerManager.isIgnoringBatteryOptimizations(context.packageName)
            } else true
        )
    }

    val pulseTransition = rememberInfiniteTransition(label = "pulse")
    val pulseScale by pulseTransition.animateFloat(
        initialValue = 1.0f,
        targetValue = if (isVpnRunning) 1.08f else 1.0f,
        animationSpec = infiniteRepeatable(
            animation = tween(1400, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulseScale"
    )

    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // Master Hero Card
        item {
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .border(
                        1.dp,
                        Brush.horizontalGradient(
                            if (isVpnRunning) listOf(Color(0xFF00E5FF), Color(0xFF7C4DFF))
                            else listOf(Color(0xFF334155), Color(0xFF1E293B))
                        ),
                        RoundedCornerShape(24.dp)
                    ),
                shape = RoundedCornerShape(24.dp),
                colors = CardDefaults.cardColors(containerColor = if (isVpnRunning) Color(0xFF0F1E38) else Color(0xFF0B1220))
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Box(
                        modifier = Modifier
                            .scale(pulseScale)
                            .size(76.dp)
                            .clip(CircleShape)
                            .background(
                                Brush.radialGradient(
                                    if (isVpnRunning) listOf(Color(0xFF00E5FF).copy(alpha = 0.35f), Color(0xFF7C4DFF).copy(alpha = 0.1f))
                                    else listOf(Color(0xFF334155).copy(alpha = 0.3f), Color.Transparent)
                                )
                            )
                            .border(2.dp, if (isVpnRunning) Color(0xFF00E5FF) else Color(0xFF475569), CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = if (isVpnRunning) Icons.Default.Shield else Icons.Default.Security,
                            contentDescription = null,
                            tint = if (isVpnRunning) Color(0xFF00E5FF) else Color(0xFF64748B),
                            modifier = Modifier.size(40.dp)
                        )
                    }

                    Spacer(Modifier.height(16.dp))
                    Text(
                        text = if (isVpnRunning) "SYSTEM FIREWALL ACTIVE" else "PROTECTION PAUSED",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Black,
                        color = if (isVpnRunning) Color(0xFF00E5FF) else Color(0xFF94A3B8),
                        letterSpacing = 1.sp
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = if (isVpnRunning)
                            "$ruleCount domains loaded • In-Memory DNS Cache & DoH Active"
                        else
                            "Tap switch below to activate personal ad & tracker shield",
                        style = MaterialTheme.typography.bodyMedium,
                        color = Color(0xFFCBD5E1)
                    )

                    Spacer(Modifier.height(20.dp))
                    Switch(
                        checked = isVpnRunning,
                        onCheckedChange = { onToggleVpn() },
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = Color(0xFF070B19),
                            checkedTrackColor = Color(0xFF00E5FF),
                            uncheckedThumbColor = Color(0xFF64748B),
                            uncheckedTrackColor = Color(0xFF1E293B)
                        )
                    )
                }
            }
        }

        // Metrics 4-Grid
        item {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                MetricCard(title = "Ads Blocked", value = "$blockedCount", color = Color(0xFFFF5252), icon = Icons.Default.Block, modifier = Modifier.weight(1f))
                MetricCard(title = "AI Discovered", value = "$autoDetectedCount", color = Color(0xFF00E5FF), icon = Icons.Default.Psychology, modifier = Modifier.weight(1f))
            }
        }

        item {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                MetricCard(title = "Media Skipped", value = "$ytSkippedCount", color = Color(0xFF7C4DFF), icon = Icons.Default.SmartDisplay, modifier = Modifier.weight(1f))
                MetricCard(title = "Allowed Queries", value = "$allowedCount", color = Color(0xFF00F5D4), icon = Icons.Default.CheckCircle, modifier = Modifier.weight(1f))
            }
        }

        // Visual Privacy Analytics: Top Blocked Domains
        if (topBlockedDomains.isNotEmpty()) {
            item {
                Card(colors = CardDefaults.cardColors(containerColor = Color(0xFF0E162C)), modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.BarChart, contentDescription = null, tint = Color(0xFF00E5FF), modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("Top Blocked Ad & Telemetry Endpoints", fontWeight = FontWeight.Bold, color = Color(0xFFE2E8F0), style = MaterialTheme.typography.titleSmall)
                        }
                        val maxCount = topBlockedDomains.maxOfOrNull { it.count }?.toFloat() ?: 1f
                        topBlockedDomains.forEach { stat ->
                            Column {
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Text(stat.domain, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis, color = Color(0xFFCBD5E1), modifier = Modifier.weight(1f))
                                    Text("${stat.count}", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, color = Color(0xFFFF5252))
                                }
                                Spacer(Modifier.height(4.dp))
                                LinearProgressIndicator(
                                    progress = (stat.count / maxCount).coerceIn(0f, 1f),
                                    modifier = Modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(2.dp)),
                                    color = Color(0xFF00E5FF),
                                    trackColor = Color(0xFF1E293B)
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
                Card(colors = CardDefaults.cardColors(containerColor = Color(0xFF0E162C)), modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.Warning, contentDescription = null, tint = Color(0xFF7C4DFF), modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("Most Intrusive Apps on Device", fontWeight = FontWeight.Bold, color = Color(0xFFE2E8F0), style = MaterialTheme.typography.titleSmall)
                        }
                        val maxAppCount = topTrackingApps.maxOfOrNull { it.count }?.toFloat() ?: 1f
                        topTrackingApps.forEach { stat ->
                            Column {
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Text(stat.appName, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold, color = Color(0xFFCBD5E1))
                                    Text("${stat.count} blocked", style = MaterialTheme.typography.labelSmall, color = Color(0xFF7C4DFF), fontWeight = FontWeight.Bold)
                                }
                                Spacer(Modifier.height(4.dp))
                                LinearProgressIndicator(
                                    progress = (stat.count / maxAppCount).coerceIn(0f, 1f),
                                    modifier = Modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(2.dp)),
                                    color = Color(0xFF7C4DFF),
                                    trackColor = Color(0xFF1E293B)
                                )
                            }
                        }
                    }
                }
            }
        }

        // Background Battery Exemption Card
        if (!isIgnoringBattery) {
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = Color(0xFF23180D)),
                    border = CardDefaults.outlinedCardBorder().copy(brush = Brush.horizontalGradient(listOf(Color(0xFFFFB300), Color(0xFFFF8F00)))),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.BatterySaver, contentDescription = null, tint = Color(0xFFFFB300))
                            Spacer(Modifier.width(8.dp))
                            Text("Uninterrupted Background Guard", fontWeight = FontWeight.Bold, color = Color(0xFFFFB300))
                        }
                        Spacer(Modifier.height(6.dp))
                        Text("Allow AdShield to run in background without being killed by Android battery optimization.", style = MaterialTheme.typography.bodySmall, color = Color(0xFFE2E8F0))
                        Spacer(Modifier.height(10.dp))
                        Button(
                            onClick = {
                                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                                    val intent = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS).apply {
                                        data = Uri.parse("package:${context.packageName}")
                                    }
                                    context.startActivity(intent)
                                }
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFFFB300), contentColor = Color(0xFF070B19))
                        ) {
                            Text("Allow Background Running", fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }

        // Active Subsystems
        item {
            Card(colors = CardDefaults.cardColors(containerColor = Color(0xFF0E162C)), modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("ACTIVE DEFENSE SUBSYSTEMS", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, color = Color(0xFF94A3B8))
                    DefenseBadge(title = "Dual-Stack DNS Interception", subtitle = "IPv4 & IPv6 loopback prevents leaks", active = true)
                    DefenseBadge(title = "In-Memory DNS TTL Cache", subtitle = "Zero-latency repeated resolution (<1ms)", active = true)
                    DefenseBadge(title = "DNS-over-HTTPS (DoH)", subtitle = "Encrypted TLS 1.3 upstream forwarding", active = AdShieldPreferences.isDohEnabled(context))
                    DefenseBadge(title = "Quick Settings Shade Tile", subtitle = "1-tap toggle from Android notification bar", active = true)
                }
            }
        }

        // Streaming Ad Auto-Skipper Card
        item {
            Card(colors = CardDefaults.cardColors(containerColor = Color(0xFF0E162C)), modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(20.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.SmartDisplay, contentDescription = null, tint = Color(0xFFFF5252))
                            Spacer(Modifier.width(10.dp))
                            Text("Streaming Ad Auto-Skipper & Muter", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        }
                        Badge(
                            containerColor = if (isYtSkipEnabled) Color(0xFF00E5FF) else Color(0xFF334155),
                            contentColor = if (isYtSkipEnabled) Color(0xFF060B18) else Color(0xFF94A3B8)
                        ) {
                            Text(if (isYtSkipEnabled) "ACTIVE" else "DISABLED", modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp), fontWeight = FontWeight.Bold)
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    Text("Auto-clicks Skip buttons on YouTube, and auto-mutes audio/video ads in Spotify, Twitch, and SoundCloud.", style = MaterialTheme.typography.bodySmall, color = Color(0xFF94A3B8))
                    Spacer(Modifier.height(14.dp))
                    FilledTonalButton(
                        onClick = onOpenAccessibility,
                        modifier = Modifier.fillMaxWidth(),
                        colors = ButtonDefaults.filledTonalButtonColors(containerColor = Color(0xFF1E293B), contentColor = Color(0xFF00E5FF))
                    ) {
                        Icon(Icons.Default.SettingsAccessibility, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text(if (isYtSkipEnabled) "Manage Accessibility Service" else "Enable Streaming Auto-Skipper")
                    }
                }
            }
        }
    }
}

@Composable
fun MetricCard(title: String, value: String, color: Color, icon: androidx.compose.ui.graphics.vector.ImageVector, modifier: Modifier = Modifier) {
    Card(modifier = modifier, colors = CardDefaults.cardColors(containerColor = Color(0xFF0E162C))) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(icon, contentDescription = null, tint = color, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text(title, style = MaterialTheme.typography.labelSmall, color = Color(0xFF94A3B8))
            }
            Spacer(Modifier.height(4.dp))
            Text(value, style = MaterialTheme.typography.headlineSmall, color = color, fontWeight = FontWeight.ExtraBold)
        }
    }
}

@Composable
fun DefenseBadge(title: String, subtitle: String, active: Boolean) {
    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, color = Color(0xFFE2E8F0))
            Text(subtitle, style = MaterialTheme.typography.labelSmall, color = Color(0xFF64748B))
        }
        Icon(Icons.Default.CheckCircle, contentDescription = null, tint = if (active) Color(0xFF00F5D4) else Color(0xFF475569), modifier = Modifier.size(18.dp))
    }
}

@Composable
fun LogsTab(logs: List<DnsLog>, onQuickToggleRule: (String, Boolean) -> Unit) {
    var searchQuery by remember { mutableStateOf("") }
    var selectedFilter by remember { mutableStateOf("ALL") }
    val timeFormatter = remember { SimpleDateFormat("HH:mm:ss", Locale.getDefault()) }

    val filteredLogs = logs.filter {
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
        OutlinedTextField(
            value = searchQuery,
            onValueChange = { searchQuery = it },
            placeholder = { Text("Search domain, tracker or app...") },
            leadingIcon = { Icon(Icons.Default.Search, contentDescription = null, tint = Color(0xFF00E5FF)) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
            colors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = Color(0xFF00E5FF),
                unfocusedBorderColor = Color(0xFF1E293B),
                focusedContainerColor = Color(0xFF0E162C),
                unfocusedContainerColor = Color(0xFF0E162C)
            )
        )

        Row(modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf("ALL", "BLOCKED", "AI", "MEDIA", "ALLOWED").forEach { filterTag ->
                FilterChip(
                    selected = selectedFilter == filterTag,
                    onClick = { selectedFilter = filterTag },
                    label = { Text(filterTag, fontSize = 11.sp, fontWeight = FontWeight.Bold) },
                    colors = FilterChipDefaults.filterChipColors(selectedContainerColor = Color(0xFF00E5FF), selectedLabelColor = Color(0xFF070B19))
                )
            }
        }

        if (filteredLogs.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("No network activity matching filters.", color = Color(0xFF64748B))
            }
        } else {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp), contentPadding = PaddingValues(bottom = 16.dp)) {
                items(filteredLogs, key = { it.id }) { log ->
                    Card(
                        colors = CardDefaults.cardColors(
                            containerColor = when {
                                log.reason == "AI-DETECTED" -> Color(0xFF1A1F3B)
                                log.isBlocked -> Color(0xFF241014)
                                else -> Color(0xFF0E162C)
                            }
                        ),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(modifier = Modifier.padding(12.dp).fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(text = log.domain, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis, color = Color(0xFFE2E8F0))
                                Spacer(Modifier.height(3.dp))
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(text = "${log.appName} • ${timeFormatter.format(Date(log.timestamp))}", style = MaterialTheme.typography.labelSmall, color = Color(0xFF94A3B8))
                                    Spacer(Modifier.width(6.dp))
                                    Badge(
                                        containerColor = when (log.reason) {
                                            "AI-DETECTED" -> Color(0xFF00E5FF)
                                            "ACCESSIBILITY-SKIP" -> Color(0xFF7C4DFF)
                                            "BLOCKLIST" -> Color(0xFFFF5252)
                                            else -> Color(0xFF00F5D4)
                                        },
                                        contentColor = Color(0xFF070B19)
                                    ) {
                                        Text(log.reason, fontSize = 9.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 4.dp))
                                    }
                                }
                            }
                            AssistChip(
                                onClick = {
                                    if (log.reason != "ACCESSIBILITY-SKIP") {
                                        onQuickToggleRule(log.domain, log.isBlocked)
                                    }
                                },
                                label = { Text(if (log.isBlocked) "BLOCK" else "ALLOW", fontWeight = FontWeight.Bold, fontSize = 11.sp) },
                                colors = AssistChipDefaults.assistChipColors(labelColor = if (log.isBlocked) Color(0xFFFF5252) else Color(0xFF00F5D4))
                            )
                        }
                    }
                }
            }
        }
    }
}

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

    LazyColumn(modifier = Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        // Multi-Source Sync Card
        item {
            Card(colors = CardDefaults.cardColors(containerColor = Color(0xFF0E162C)), modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text("Multi-Source Global Blocklists", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = Color(0xFFE2E8F0))
                    Text("$ruleCount active ad, tracker & malware domains loaded into memory.", style = MaterialTheme.typography.bodySmall, color = Color(0xFF94A3B8))
                    Spacer(Modifier.height(12.dp))
                    Button(
                        onClick = onSyncHosts,
                        enabled = !isSyncing,
                        modifier = Modifier.fillMaxWidth(),
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF00E5FF), contentColor = Color(0xFF070B19))
                    ) {
                        if (isSyncing) {
                            CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = Color(0xFF070B19))
                            Spacer(Modifier.width(8.dp))
                            Text("Syncing All Enabled Sources...")
                        } else {
                            Icon(Icons.Default.Sync, contentDescription = null)
                            Spacer(Modifier.width(8.dp))
                            Text("Sync All Blocklist Sources Now", fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }

        // Subscribed Blocklist Sources List
        item {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("Subscribed Sources (${blocklistSources.size})", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                FilledTonalButton(onClick = onOpenAddSourceDialog, colors = ButtonDefaults.filledTonalButtonColors(containerColor = Color(0xFF1E293B), contentColor = Color(0xFF00E5FF))) {
                    Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Add Source", fontSize = 12.sp)
                }
            }
        }

        items(blocklistSources, key = { it.url }) { source ->
            Card(colors = CardDefaults.cardColors(containerColor = Color(0xFF0E162C)), modifier = Modifier.fillMaxWidth()) {
                Row(modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp).fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(source.name, fontWeight = FontWeight.SemiBold, color = Color(0xFFE2E8F0))
                        Text(text = if (source.ruleCount > 0) "${source.ruleCount} domains" else source.url, style = MaterialTheme.typography.labelSmall, color = Color(0xFF94A3B8), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    Switch(
                        checked = source.isEnabled,
                        onCheckedChange = { onToggleSource(source) },
                        colors = SwitchDefaults.colors(checkedThumbColor = Color(0xFF070B19), checkedTrackColor = Color(0xFF00E5FF))
                    )
                }
            }
        }

        // Custom Rule Input
        item {
            OutlinedTextField(
                value = domainInput,
                onValueChange = { domainInput = it },
                placeholder = { Text("Add custom domain (e.g. ads.example.com)") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = Color(0xFF00E5FF),
                    unfocusedBorderColor = Color(0xFF1E293B),
                    focusedContainerColor = Color(0xFF0E162C),
                    unfocusedContainerColor = Color(0xFF0E162C)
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
                    modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFFF5252))
                ) {
                    Text("Block Domain", fontWeight = FontWeight.Bold)
                }
                OutlinedButton(
                    onClick = {
                        if (domainInput.isNotBlank()) {
                            onAddRule(domainInput, false)
                            domainInput = ""
                        }
                    },
                    modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = Color(0xFF00F5D4))
                ) {
                    Text("Whitelist", fontWeight = FontWeight.Bold)
                }
            }
        }

        // Custom & AI Rules Header
        item {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("AI-Discovered & Custom Rules (${customRules.size})", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                if (customRules.any { it.source == "AUTO-DETECTED" }) {
                    TextButton(onClick = onClearAutoDetected) {
                        Text("Clear AI Rules", color = Color(0xFFFF5252), fontSize = 12.sp)
                    }
                }
            }
        }

        items(customRules, key = { it.domain }) { rule ->
            Card(colors = CardDefaults.cardColors(containerColor = Color(0xFF0E162C)), modifier = Modifier.fillMaxWidth()) {
                Row(modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp).fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(rule.domain, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis, color = Color(0xFFE2E8F0))
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = "${rule.source} • " + if (rule.isBlocked) "Blocked" else "Whitelisted",
                            style = MaterialTheme.typography.labelSmall,
                            color = if (rule.isBlocked) Color(0xFFFF5252) else Color(0xFF00F5D4)
                        )
                    }
                    IconButton(onClick = { onDeleteRule(rule) }) {
                        Icon(Icons.Default.Delete, contentDescription = "Delete", tint = Color(0xFF64748B))
                    }
                }
            }
        }
    }
}

@Composable
fun SettingsTab(onOpenAppBypass: () -> Unit) {
    val context = LocalContext.current
    var selectedDns by remember { mutableStateOf(AdShieldPreferences.getUpstreamDns(context)) }
    var isDohEnabled by remember { mutableStateOf(AdShieldPreferences.isDohEnabled(context)) }
    var isHeuristicEnabled by remember { mutableStateOf(AdShieldPreferences.isHeuristicAiEnabled(context)) }
    var isYtMuteEnabled by remember { mutableStateOf(AdShieldPreferences.isYtAutoMuteEnabled(context)) }
    var isYtAdCenterBlockEnabled by remember { mutableStateOf(AdShieldPreferences.isYtAdCenterBlockEnabled(context)) }
    var isAutoStartEnabled by remember { mutableStateOf(AdShieldPreferences.isAutoStartEnabled(context)) }
    var isNotificationEnabled by remember { mutableStateOf(AdShieldPreferences.isNotificationEnabled(context)) }
    var isAutoDisableAccessibilityEnabled by remember { mutableStateOf(AdShieldPreferences.isAutoDisableAccessibilityEnabled(context)) }
    var customDnsIp by remember { mutableStateOf(AdShieldPreferences.getCustomDns(context)) }
    val bypassedAppsCount = remember { AdShieldPreferences.getBypassedApps(context).size }
    var cacheCount by remember { mutableIntStateOf(DnsCache.size()) }

    val dnsOptions = listOf(
        "AdGuard (DoH/UDP)",
        "Cloudflare (1.1.1.1)",
        "Quad9 (9.9.9.9)",
        "Google (8.8.8.8)",
        "Custom IP"
    )

    LazyColumn(modifier = Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        // Upstream DNS Resolver
        item {
            Card(colors = CardDefaults.cardColors(containerColor = Color(0xFF0E162C)), modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text("Upstream DNS Resolver", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = Color(0xFFE2E8F0))
                    Text("Select your preferred privacy-preserving upstream DNS.", style = MaterialTheme.typography.bodySmall, color = Color(0xFF94A3B8))
                    Spacer(Modifier.height(10.dp))

                    dnsOptions.forEach { dns ->
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                            RadioButton(
                                selected = selectedDns == dns,
                                onClick = {
                                    selectedDns = dns
                                    AdShieldPreferences.setUpstreamDns(context, dns)
                                },
                                colors = RadioButtonDefaults.colors(selectedColor = Color(0xFF00E5FF))
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(dns, color = Color(0xFFCBD5E1))
                        }
                    }

                    if (selectedDns == "Custom IP") {
                        Spacer(Modifier.height(8.dp))
                        OutlinedTextField(
                            value = customDnsIp,
                            onValueChange = {
                                customDnsIp = it
                                AdShieldPreferences.setCustomDns(context, it)
                            },
                            label = { Text("Custom DNS IPv4") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }
        }

        // DNS-over-HTTPS (DoH) Toggle
        item {
            Card(colors = CardDefaults.cardColors(containerColor = Color(0xFF0E162C)), modifier = Modifier.fillMaxWidth()) {
                Row(modifier = Modifier.padding(16.dp).fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                    Column(modifier = Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("DNS-over-HTTPS (DoH)", fontWeight = FontWeight.Bold, color = Color(0xFFE2E8F0))
                            Spacer(Modifier.width(6.dp))
                            Badge(containerColor = Color(0xFF00E5FF), contentColor = Color(0xFF070B19)) {
                                Text("TLS 1.3", fontSize = 9.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                        Spacer(Modifier.height(4.dp))
                        Text("Encrypts upstream DNS queries so your ISP and local Wi-Fi cannot snoop on requests.", style = MaterialTheme.typography.bodySmall, color = Color(0xFF94A3B8))
                    }
                    Switch(
                        checked = isDohEnabled,
                        onCheckedChange = {
                            isDohEnabled = it
                            AdShieldPreferences.setDohEnabled(context, it)
                        },
                        colors = SwitchDefaults.colors(checkedThumbColor = Color(0xFF070B19), checkedTrackColor = Color(0xFF00E5FF))
                    )
                }
            }
        }

        // Per-App Whitelist / Bypass Screen Launcher
        item {
            Card(colors = CardDefaults.cardColors(containerColor = Color(0xFF0E162C)), modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text("Per-App Whitelist & Bypass", fontWeight = FontWeight.Bold, color = Color(0xFFE2E8F0))
                    Spacer(Modifier.height(4.dp))
                    Text("Exempt specific banking or streaming apps from ad-blocking if they have anti-VPN checks ($bypassedAppsCount apps currently bypassed).", style = MaterialTheme.typography.bodySmall, color = Color(0xFF94A3B8))
                    Spacer(Modifier.height(10.dp))
                    Button(
                        onClick = onOpenAppBypass,
                        modifier = Modifier.fillMaxWidth(),
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF1E293B), contentColor = Color(0xFF00E5FF))
                    ) {
                        Icon(Icons.Default.Apps, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text("Configure App Bypass List", fontWeight = FontWeight.Bold)
                    }

                    Spacer(Modifier.height(14.dp))
                    Box(modifier = Modifier.fillMaxWidth().height(1.dp).background(Color(0xFF1E293B)))
                    Spacer(Modifier.height(14.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text("Auto-Pause Accessibility for Bypassed Apps", fontWeight = FontWeight.SemiBold, fontSize = 14.sp, color = Color(0xFFE2E8F0))
                                Spacer(Modifier.width(6.dp))
                                Badge(containerColor = Color(0xFF00E5FF), contentColor = Color(0xFF070B19)) {
                                    Text("BANKING FIX", fontSize = 9.sp, fontWeight = FontWeight.Bold)
                                }
                            }
                            Spacer(Modifier.height(4.dp))
                            Text(
                                "Automatically turns off the YouTube Auto-Skipper Accessibility service when opening any bypassed app (e.g. iMobile, banking apps) so anti-accessibility security scans pass. A notification is posted to re-enable it when you're done.",
                                style = MaterialTheme.typography.bodySmall,
                                color = Color(0xFF94A3B8)
                            )
                        }
                        Switch(
                            checked = isAutoDisableAccessibilityEnabled,
                            onCheckedChange = {
                                isAutoDisableAccessibilityEnabled = it
                                AdShieldPreferences.setAutoDisableAccessibilityEnabled(context, it)
                            },
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = Color(0xFF070B19),
                                checkedTrackColor = Color(0xFF00E5FF)
                            )
                        )
                    }
                }
            }
        }

        // In-Memory DNS Cache Status
        item {
            Card(colors = CardDefaults.cardColors(containerColor = Color(0xFF0E162C)), modifier = Modifier.fillMaxWidth()) {
                Row(modifier = Modifier.padding(16.dp).fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("In-Memory DNS Cache", fontWeight = FontWeight.Bold, color = Color(0xFFE2E8F0))
                        Spacer(Modifier.height(4.dp))
                        Text("$cacheCount active cached query answers in RAM (serves repeated lookups in <1ms).", style = MaterialTheme.typography.bodySmall, color = Color(0xFF94A3B8))
                    }
                    TextButton(onClick = {
                        DnsCache.clear()
                        cacheCount = 0
                    }) {
                        Text("Flush Cache", color = Color(0xFFFF5252))
                    }
                }
            }
        }

        // Intelligent Heuristic AI Toggle
        item {
            Card(colors = CardDefaults.cardColors(containerColor = Color(0xFF0E162C)), modifier = Modifier.fillMaxWidth()) {
                Row(modifier = Modifier.padding(16.dp).fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Intelligent AI Tracker Detection", fontWeight = FontWeight.Bold, color = Color(0xFFE2E8F0))
                        Spacer(Modifier.height(4.dp))
                        Text("Detects zero-day ad endpoints and telemetry beacons in real-time, auto-adds them to blocklist.", style = MaterialTheme.typography.bodySmall, color = Color(0xFF94A3B8))
                    }
                    Switch(
                        checked = isHeuristicEnabled,
                        onCheckedChange = {
                            isHeuristicEnabled = it
                            AdShieldPreferences.setHeuristicAiEnabled(context, it)
                        },
                        colors = SwitchDefaults.colors(checkedThumbColor = Color(0xFF070B19), checkedTrackColor = Color(0xFF00E5FF))
                    )
                }
            }
        }

        // Media Auto-Mute Toggle
        item {
            Card(colors = CardDefaults.cardColors(containerColor = Color(0xFF0E162C)), modifier = Modifier.fillMaxWidth()) {
                Row(modifier = Modifier.padding(16.dp).fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Auto-Mute Media Streaming Ads", fontWeight = FontWeight.Bold, color = Color(0xFFE2E8F0))
                        Spacer(Modifier.height(4.dp))
                        Text("Mutes media audio stream when ads play in Spotify, Twitch, SoundCloud & YouTube.", style = MaterialTheme.typography.bodySmall, color = Color(0xFF94A3B8))
                    }
                    Switch(
                        checked = isYtMuteEnabled,
                        onCheckedChange = {
                            isYtMuteEnabled = it
                            AdShieldPreferences.setYtAutoMuteEnabled(context, it)
                        },
                        colors = SwitchDefaults.colors(checkedThumbColor = Color(0xFF070B19), checkedTrackColor = Color(0xFF7C4DFF))
                    )
                }
            }
        }

        // YouTube My Ad Center Auto-Blocker
        item {
            Card(colors = CardDefaults.cardColors(containerColor = Color(0xFF0E162C)), modifier = Modifier.fillMaxWidth()) {
                Row(modifier = Modifier.padding(16.dp).fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                    Column(modifier = Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("YouTube 'My Ad Center' Auto-Blocker", fontWeight = FontWeight.Bold, color = Color(0xFFE2E8F0))
                            Spacer(Modifier.width(6.dp))
                            Badge(containerColor = Color(0xFF00E5FF), contentColor = Color(0xFF070B19)) {
                                Text("NEW", fontSize = 9.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                        Spacer(Modifier.height(4.dp))
                        Text("Automatically clicks 'Block' -> 'Continue' -> 'Close' when My Ad Center is open to dismiss unskippable ads.", style = MaterialTheme.typography.bodySmall, color = Color(0xFF94A3B8))
                    }
                    Switch(
                        checked = isYtAdCenterBlockEnabled,
                        onCheckedChange = {
                            isYtAdCenterBlockEnabled = it
                            AdShieldPreferences.setYtAdCenterBlockEnabled(context, it)
                        },
                        colors = SwitchDefaults.colors(checkedThumbColor = Color(0xFF070B19), checkedTrackColor = Color(0xFF00E5FF))
                    )
                }
            }
        }

        // Auto-start on Boot Toggle
        item {
            Card(colors = CardDefaults.cardColors(containerColor = Color(0xFF0E162C)), modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text("Auto-start on Boot", fontWeight = FontWeight.Bold, color = Color(0xFFE2E8F0))
                                Spacer(Modifier.width(6.dp))
                                Icon(Icons.Default.PowerSettingsNew, contentDescription = null, tint = Color(0xFF00E5FF), modifier = Modifier.size(14.dp))
                            }
                            Spacer(Modifier.height(4.dp))
                            Text(
                                "Automatically starts AdShield AI Firewall when your phone boots or restarts.",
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
                            colors = SwitchDefaults.colors(checkedThumbColor = Color(0xFF070B19), checkedTrackColor = Color(0xFF00E5FF))
                        )
                    }

                    if (isAutoStartEnabled) {
                        Spacer(Modifier.height(10.dp))
                        OutlinedButton(
                            onClick = {
                                AutoStartHelper.openAutoStartPermission(context)
                            },
                            modifier = Modifier.fillMaxWidth(),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = Color(0xFF00E5FF)),
                            border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFF1E293B))
                        ) {
                            Icon(Icons.Default.Security, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("Grant ${AutoStartHelper.getOemName()} Autostart Permission", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                        }
                        Spacer(Modifier.height(4.dp))
                        Text(
                            "Xiaomi / MIUI / Vivo / OPPO: Enable 'Autostart' & set Battery Saver to 'No restrictions' so the OS allows launching on boot.",
                            style = MaterialTheme.typography.labelSmall,
                            color = Color(0xFF64748B)
                        )
                    }
                }
            }
        }

        // Static Firewall Status Notification Toggle
        item {
            Card(colors = CardDefaults.cardColors(containerColor = Color(0xFF0E162C)), modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text("Firewall Status Notification", fontWeight = FontWeight.Bold, color = Color(0xFFE2E8F0))
                                Spacer(Modifier.width(6.dp))
                                Icon(
                                    Icons.Default.Notifications,
                                    contentDescription = null,
                                    tint = Color(0xFF00E5FF),
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                            Spacer(Modifier.height(4.dp))
                            Text(
                                "Show persistent 'AdShield AI Firewall Active' notification in status bar with live blocked stats and Pause Shield button.",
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
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = Color(0xFF070B19),
                                checkedTrackColor = Color(0xFF00E5FF)
                            )
                        )
                    }

                    Spacer(Modifier.height(10.dp))
                    OutlinedButton(
                        onClick = {
                            try {
                                val intent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                                    Intent(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS).apply {
                                        putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                                        putExtra(Settings.EXTRA_CHANNEL_ID, AdBlockVpnService.CHANNEL_ID)
                                    }
                                } else {
                                    Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
                                        putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                                    }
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
                        modifier = Modifier.fillMaxWidth(),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = Color(0xFF00E5FF)),
                        border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFF1E293B))
                    ) {
                        Icon(Icons.Default.Settings, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("System Notification Settings", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }

        // Notification Bar VPN Quick Settings Tile Info
        item {
            Card(colors = CardDefaults.cardColors(containerColor = Color(0xFF0D1A0D)), modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.Tune, contentDescription = null, tint = Color(0xFF00E5FF), modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Quick Settings Shade Tile", fontWeight = FontWeight.Bold, color = Color(0xFFE2E8F0))
                    }
                    Spacer(Modifier.height(2.dp))
                    Text(
                        "AdShield also provides a Quick Settings tile for one-tap VPN control directly from your notification shade:",
                        style = MaterialTheme.typography.bodySmall, color = Color(0xFF94A3B8)
                    )
                    Text("1. Swipe down twice to open the full Quick Settings panel.", style = MaterialTheme.typography.bodySmall, color = Color(0xFFCBD5E1))
                    Text("2. Tap the pencil / edit icon to enter tile edit mode.", style = MaterialTheme.typography.bodySmall, color = Color(0xFFCBD5E1))
                    Text("3. Drag the \"AdShield\" tile into your active tiles row.", style = MaterialTheme.typography.bodySmall, color = Color(0xFFCBD5E1))
                    Text(
                        "Once added, tap the tile anytime to instantly pause or resume the firewall without opening the app.",
                        style = MaterialTheme.typography.bodySmall, color = Color(0xFF00E5FF), fontWeight = FontWeight.Medium
                    )
                }
            }
        }

        // Security & Play Protect Status
        item {
            Card(colors = CardDefaults.cardColors(containerColor = Color(0xFF0E162C)), modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("SECURITY & PLAY PROTECT AUDIT", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, color = Color(0xFF00F5D4))
                    Text("• Version: 2.2.0-CyberShield (Android 10+ Compatible • API 29-34+)", style = MaterialTheme.typography.bodySmall, color = Color(0xFFCBD5E1), fontWeight = FontWeight.SemiBold)
                    Text("• Quick Settings Shade Tile: Available (swipe down notification bar)", style = MaterialTheme.typography.bodySmall, color = Color(0xFFCBD5E1))
                    Text("• 100% On-Device Local Processing (Zero External Telemetry)", style = MaterialTheme.typography.bodySmall, color = Color(0xFFCBD5E1))
                    Text("• Local Per-App Firewall (QUERY_ALL_PACKAGES for App Whitelist)", style = MaterialTheme.typography.bodySmall, color = Color(0xFFCBD5E1))
                }
            }
        }
    }
}


@Composable
fun AppBypassDialog(onDismiss: () -> Unit) {
    val context = LocalContext.current
    var searchQuery by remember { mutableStateOf("") }
    var bypassedSet by remember { mutableStateOf(AdShieldPreferences.getBypassedApps(context)) }
    var isLoading by remember { mutableStateOf(true) }

    val installedApps by produceState<List<InstalledAppItem>>(initialValue = emptyList()) {
        withContext(Dispatchers.IO) {
            val pm = context.packageManager

            // Fast 1-shot batch query for all apps that have a launcher activity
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

                // Show all launchable apps, user-installed apps, updated system apps, or currently bypassed apps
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

    Dialog(onDismissRequest = onDismiss) {
        Card(
            modifier = Modifier.fillMaxWidth().fillMaxHeight(0.85f),
            shape = RoundedCornerShape(20.dp),
            colors = CardDefaults.cardColors(containerColor = Color(0xFF0A1024))
        ) {
            Column(modifier = Modifier.fillMaxSize().padding(16.dp)) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("Bypass AdShield for Apps", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = Color(0xFFE2E8F0))
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Default.Close, contentDescription = "Close", tint = Color(0xFF94A3B8))
                    }
                }
                Text("Bypassed apps route directly without ad-blocking and auto-pause Accessibility to pass banking app security scans.", style = MaterialTheme.typography.bodySmall, color = Color(0xFF94A3B8))

                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    placeholder = { Text("Search installed apps...") },
                    leadingIcon = { Icon(Icons.Default.Search, contentDescription = null, tint = Color(0xFF00E5FF)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                Spacer(Modifier.height(10.dp))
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
                            Card(colors = CardDefaults.cardColors(containerColor = Color(0xFF0E162C)), modifier = Modifier.fillMaxWidth()) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp).fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(app.name, fontWeight = FontWeight.SemiBold, color = Color(0xFFE2E8F0), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        Text(app.packageName, style = MaterialTheme.typography.labelSmall, color = Color(0xFF64748B), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    }
                                    Switch(
                                        checked = isBypassed,
                                        onCheckedChange = {
                                            AdShieldPreferences.toggleAppBypass(context, app.packageName)
                                            bypassedSet = AdShieldPreferences.getBypassedApps(context)
                                        },
                                        colors = SwitchDefaults.colors(checkedThumbColor = Color(0xFF070B19), checkedTrackColor = Color(0xFF00E5FF))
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

    Dialog(onDismissRequest = onDismiss) {
        Card(
            shape = RoundedCornerShape(20.dp),
            colors = CardDefaults.cardColors(containerColor = Color(0xFF0A1024)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("Add Custom Blocklist URL", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = Color(0xFFE2E8F0))
                Text("Supports hosts format from GitHub, AdAway, OISD, or any raw plain-text URL.", style = MaterialTheme.typography.bodySmall, color = Color(0xFF94A3B8))

                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("List Name (e.g. OISD Basic)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                OutlinedTextField(
                    value = url,
                    onValueChange = { url = it },
                    label = { Text("URL (https://...)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = onDismiss) { Text("Cancel", color = Color(0xFF94A3B8)) }
                    Spacer(Modifier.width(8.dp))
                    Button(
                        onClick = {
                            if (name.isNotBlank() && url.isNotBlank()) {
                                onAddSource(name, url)
                            }
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF00E5FF), contentColor = Color(0xFF070B19))
                    ) {
                        Text("Add Source", fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}
