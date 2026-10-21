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
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.isSystemInDarkTheme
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
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kishan.adshield.accessibility.YouTubeAdSkipService
import com.kishan.adshield.data.AppDatabase
import com.kishan.adshield.data.BlocklistManager
import com.kishan.adshield.data.CustomRule
import com.kishan.adshield.data.DnsLog
import com.kishan.adshield.util.AdShieldPreferences
import com.kishan.adshield.vpn.AdBlockVpnService
import com.kishan.adshield.worker.BlocklistSyncWorker
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.*

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Ensure 12-hour periodic sync is scheduled
        BlocklistSyncWorker.schedule12HourSync(applicationContext)

        setContent {
            val darkTheme = true // Advanced cyberpunk dark aesthetic by default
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

    var selectedTab by remember { mutableIntStateOf(0) }
    var ruleCount by remember { mutableIntStateOf(BlocklistManager.getRuleCount()) }
    var isSyncing by remember { mutableStateOf(false) }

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
                colors = TopAppBarDefaults.centerAlignedTopAppBarColors(
                    containerColor = Color(0xFF060B18)
                ),
                title = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(28.dp)
                                .clip(CircleShape)
                                .background(Brush.radialGradient(listOf(Color(0xFF00E5FF), Color(0xFF7C4DFF)))),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                Icons.Default.Shield,
                                contentDescription = null,
                                tint = Color(0xFF060B18),
                                modifier = Modifier.size(18.dp)
                            )
                        }
                        Spacer(Modifier.width(10.dp))
                        Text(
                            "AdShield Private v2.1",
                            fontWeight = FontWeight.ExtraBold,
                            letterSpacing = 0.5.sp,
                            color = Color(0xFFE2E8F0)
                        )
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
            NavigationBar(
                containerColor = Color(0xFF0A1024),
                tonalElevation = 8.dp
            ) {
                NavigationBarItem(
                    selected = selectedTab == 0,
                    onClick = { selectedTab = 0 },
                    icon = { Icon(Icons.Default.Shield, contentDescription = null) },
                    label = { Text("Shield") }
                )
                NavigationBarItem(
                    selected = selectedTab == 1,
                    onClick = { selectedTab = 1 },
                    icon = { Icon(Icons.Default.ListAlt, contentDescription = null) },
                    label = { Text("Live Logs") }
                )
                NavigationBarItem(
                    selected = selectedTab == 2,
                    onClick = { selectedTab = 2 },
                    icon = { Icon(Icons.Default.Storage, contentDescription = null) },
                    label = { Text("Hosts & AI") }
                )
                NavigationBarItem(
                    selected = selectedTab == 3,
                    onClick = { selectedTab = 3 },
                    icon = { Icon(Icons.Default.Settings, contentDescription = null) },
                    label = { Text("Settings") }
                )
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
                    onToggleVpn = toggleVpn,
                    onOpenAccessibility = {
                        context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
                    }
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
                    onSyncHosts = {
                        scope.launch {
                            isSyncing = true
                            try {
                                BlocklistManager.syncAllRemoteHosts(context)
                                ruleCount = BlocklistManager.getRuleCount()
                            } catch (_: Exception) {}
                            isSyncing = false
                        }
                    }
                )
                3 -> SettingsTab(
                    onRuleCountChange = {
                        ruleCount = BlocklistManager.getRuleCount()
                    }
                )
            }
        }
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
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // Futuristic Master Hero Card
        item {
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .border(
                        width = 1.dp,
                        brush = Brush.horizontalGradient(
                            if (isVpnRunning)
                                listOf(Color(0xFF00E5FF), Color(0xFF7C4DFF))
                            else
                                listOf(Color(0xFF334155), Color(0xFF1E293B))
                        ),
                        shape = RoundedCornerShape(24.dp)
                    ),
                shape = RoundedCornerShape(24.dp),
                colors = CardDefaults.cardColors(
                    containerColor = if (isVpnRunning) Color(0xFF0F1E38) else Color(0xFF0B1220)
                )
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Box(
                        modifier = Modifier
                            .scale(pulseScale)
                            .size(76.dp)
                            .clip(CircleShape)
                            .background(
                                Brush.radialGradient(
                                    if (isVpnRunning)
                                        listOf(Color(0xFF00E5FF).copy(alpha = 0.35f), Color(0xFF7C4DFF).copy(alpha = 0.1f))
                                    else
                                        listOf(Color(0xFF334155).copy(alpha = 0.3f), Color.Transparent)
                                )
                            )
                            .border(
                                2.dp,
                                if (isVpnRunning) Color(0xFF00E5FF) else Color(0xFF475569),
                                CircleShape
                            ),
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
                            "$ruleCount domains active • Background loopback filter active"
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
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                MetricCard(
                    title = "Ads Blocked",
                    value = "$blockedCount",
                    color = Color(0xFFFF5252),
                    icon = Icons.Default.Block,
                    modifier = Modifier.weight(1f)
                )
                MetricCard(
                    title = "AI Discovered",
                    value = "$autoDetectedCount",
                    color = Color(0xFF00E5FF),
                    icon = Icons.Default.Psychology,
                    modifier = Modifier.weight(1f)
                )
            }
        }

        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                MetricCard(
                    title = "YT Skipped",
                    value = "$ytSkippedCount",
                    color = Color(0xFF7C4DFF),
                    icon = Icons.Default.SmartDisplay,
                    modifier = Modifier.weight(1f)
                )
                MetricCard(
                    title = "Allowed Queries",
                    value = "$allowedCount",
                    color = Color(0xFF00F5D4),
                    icon = Icons.Default.CheckCircle,
                    modifier = Modifier.weight(1f)
                )
            }
        }

        // Background Battery Optimization Exemption Card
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
                        Text(
                            "To ensure AdShield continues running 24/7 without being killed by Android battery savers, allow background activity.",
                            style = MaterialTheme.typography.bodySmall,
                            color = Color(0xFFE2E8F0)
                        )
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

        // Active Protection Badges
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = Color(0xFF0E162C)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("ACTIVE DEFENSE SUBSYSTEMS", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, color = Color(0xFF94A3B8))
                    DefenseBadge(title = "Dual-Stack DNS Interception", subtitle = "IPv4 & IPv6 loopback prevents leaks", active = true)
                    DefenseBadge(title = "Heuristic AI Auto-Blocker", subtitle = "Intercepts unknown trackers dynamically", active = true)
                    DefenseBadge(title = "12-Hour Master Host Sync", subtitle = "StevenBlack + AdAway + Yoyo updater", active = true)
                }
            }
        }

        // YouTube Ad Auto-Skipper Card
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = Color(0xFF0E162C)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(20.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.SmartDisplay, contentDescription = null, tint = Color(0xFFFF5252))
                            Spacer(Modifier.width(10.dp))
                            Text("YouTube & Spotify Ad Skipper", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        }
                        Badge(
                            containerColor = if (isYtSkipEnabled) Color(0xFF00E5FF) else Color(0xFF334155),
                            contentColor = if (isYtSkipEnabled) Color(0xFF060B18) else Color(0xFF94A3B8)
                        ) {
                            Text(
                                if (isYtSkipEnabled) "ACTIVE" else "DISABLED",
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "Auto-clicks 'Skip Ad' buttons in YouTube, dismisses ad popups, and auto-mutes Spotify audio ads hands-free.",
                        style = MaterialTheme.typography.bodySmall,
                        color = Color(0xFF94A3B8)
                    )
                    Spacer(Modifier.height(14.dp))
                    FilledTonalButton(
                        onClick = onOpenAccessibility,
                        modifier = Modifier.fillMaxWidth(),
                        colors = ButtonDefaults.filledTonalButtonColors(
                            containerColor = Color(0xFF1E293B),
                            contentColor = Color(0xFF00E5FF)
                        )
                    ) {
                        Icon(Icons.Default.SettingsAccessibility, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text(if (isYtSkipEnabled) "Manage Accessibility Service" else "Enable YouTube & Spotify Auto-Skipper")
                    }
                }
            }
        }
    }
}

@Composable
fun MetricCard(
    title: String,
    value: String,
    color: Color,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    modifier: Modifier = Modifier
) {
    Card(
        modifier = modifier,
        colors = CardDefaults.cardColors(containerColor = Color(0xFF0E162C))
    ) {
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
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, color = Color(0xFFE2E8F0))
            Text(subtitle, style = MaterialTheme.typography.labelSmall, color = Color(0xFF64748B))
        }
        Icon(
            Icons.Default.CheckCircle,
            contentDescription = null,
            tint = if (active) Color(0xFF00F5D4) else Color(0xFF475569),
            modifier = Modifier.size(18.dp)
        )
    }
}

@Composable
fun LogsTab(
    logs: List<DnsLog>,
    onQuickToggleRule: (String, Boolean) -> Unit
) {
    var searchQuery by remember { mutableStateOf("") }
    var selectedFilter by remember { mutableStateOf("ALL") }
    val timeFormatter = remember { SimpleDateFormat("HH:mm:ss", Locale.getDefault()) }

    val filteredLogs = logs.filter {
        val matchesSearch = searchQuery.isBlank() ||
                it.domain.contains(searchQuery, ignoreCase = true) ||
                it.appName.contains(searchQuery, ignoreCase = true)

        val matchesFilter = when (selectedFilter) {
            "BLOCKED" -> it.isBlocked
            "AI" -> it.reason == "AI-DETECTED"
            "YT" -> it.reason == "ACCESSIBILITY-SKIP"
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

        Row(
            modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            listOf("ALL", "BLOCKED", "AI", "YT", "ALLOWED").forEach { filterTag ->
                FilterChip(
                    selected = selectedFilter == filterTag,
                    onClick = { selectedFilter = filterTag },
                    label = { Text(filterTag, fontSize = 11.sp, fontWeight = FontWeight.Bold) },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = Color(0xFF00E5FF),
                        selectedLabelColor = Color(0xFF070B19)
                    )
                )
            }
        }

        if (filteredLogs.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("No network activity matching filters.", color = Color(0xFF64748B))
            }
        } else {
            LazyColumn(
                verticalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = PaddingValues(bottom = 16.dp)
            ) {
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
                        Row(
                            modifier = Modifier.padding(12.dp).fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = log.domain,
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    color = Color(0xFFE2E8F0)
                                )
                                Spacer(Modifier.height(3.dp))
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        text = "${log.appName} • ${timeFormatter.format(Date(log.timestamp))}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = Color(0xFF94A3B8)
                                    )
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
                                label = {
                                    Text(
                                        if (log.isBlocked) "BLOCK" else "ALLOW",
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 11.sp
                                    )
                                },
                                colors = AssistChipDefaults.assistChipColors(
                                    labelColor = if (log.isBlocked) Color(0xFFFF5252) else Color(0xFF00F5D4)
                                )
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
    isSyncing: Boolean,
    ruleCount: Int,
    onAddRule: (String, Boolean) -> Unit,
    onDeleteRule: (CustomRule) -> Unit,
    onClearAutoDetected: () -> Unit,
    onSyncHosts: () -> Unit
) {
    val context = LocalContext.current
    var domainInput by remember { mutableStateOf("") }
    val lastSyncTime = remember(isSyncing) { AdShieldPreferences.getLastSyncTime(context) }
    val timeFormatter = remember { SimpleDateFormat("MMM dd, HH:mm", Locale.getDefault()) }

    Column(
        modifier = Modifier.fillMaxSize().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Multi-Host Master Card
        Card(
            colors = CardDefaults.cardColors(containerColor = Color(0xFF0E162C)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text(
                    "Multi-Source Global Database",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = Color(0xFFE2E8F0)
                )
                Text(
                    "$ruleCount active ad, tracker & malware domains loaded from StevenBlack, AdAway & Yoyo Adservers.",
                    style = MaterialTheme.typography.bodySmall,
                    color = Color(0xFF94A3B8)
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    text = if (lastSyncTime > 0)
                        "Last synced: ${timeFormatter.format(Date(lastSyncTime))} • Auto-updates every 12h"
                    else
                        "Scheduled 12-hour background updates active",
                    style = MaterialTheme.typography.labelSmall,
                    color = Color(0xFF00E5FF)
                )
                Spacer(Modifier.height(12.dp))
                Button(
                    onClick = onSyncHosts,
                    enabled = !isSyncing,
                    modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = Color(0xFF00E5FF),
                        contentColor = Color(0xFF070B19)
                    )
                ) {
                    if (isSyncing) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = Color(0xFF070B19))
                        Spacer(Modifier.width(8.dp))
                        Text("Syncing 3 Master Host Lists...")
                    } else {
                        Icon(Icons.Default.Sync, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text("Sync All Host Lists Now", fontWeight = FontWeight.Bold)
                    }
                }
            }
        }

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

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("AI-Discovered & Custom Rules (${customRules.size})", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
            if (customRules.any { it.source == "AUTO-DETECTED" }) {
                TextButton(onClick = onClearAutoDetected) {
                    Text("Clear AI Rules", color = Color(0xFFFF5252), fontSize = 12.sp)
                }
            }
        }

        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(customRules, key = { it.domain }) { rule ->
                Card(
                    colors = CardDefaults.cardColors(containerColor = Color(0xFF0E162C)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp).fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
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
}

@Composable
fun SettingsTab(
    onRuleCountChange: () -> Unit
) {
    val context = LocalContext.current
    val clipboardManager = LocalClipboardManager.current
    val scope = rememberCoroutineScope()
    val dao = remember { AppDatabase.getInstance(context).dao() }

    var selectedDns by remember { mutableStateOf(AdShieldPreferences.getUpstreamDns(context)) }
    var isHeuristicEnabled by remember { mutableStateOf(AdShieldPreferences.isHeuristicAiEnabled(context)) }
    var isYtMuteEnabled by remember { mutableStateOf(AdShieldPreferences.isYtAutoMuteEnabled(context)) }
    var customDnsIp by remember { mutableStateOf(AdShieldPreferences.getCustomDns(context)) }

    val dnsOptions = listOf(
        "AdGuard (94.140.14.14)",
        "Cloudflare (1.1.1.1)",
        "Quad9 (9.9.9.9)",
        "Google (8.8.8.8)",
        "Custom IP"
    )

    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // Upstream DNS Provider
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = Color(0xFF0E162C)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text("Upstream DNS Resolver", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = Color(0xFFE2E8F0))
                    Text("Allowed queries are forwarded securely to this DNS upstream.", style = MaterialTheme.typography.bodySmall, color = Color(0xFF94A3B8))
                    Spacer(Modifier.height(10.dp))

                    dnsOptions.forEach { dns ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)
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

        // Real-Time Intelligent Heuristic AI Toggle
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = Color(0xFF0E162C)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(16.dp).fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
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

        // YouTube Ad Auto-Mute Toggle
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = Color(0xFF0E162C)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(16.dp).fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Auto-Mute During Video Ads", fontWeight = FontWeight.Bold, color = Color(0xFFE2E8F0))
                        Spacer(Modifier.height(4.dp))
                        Text("Mutes media audio stream while video ads play, un-mutes once skipped.", style = MaterialTheme.typography.bodySmall, color = Color(0xFF94A3B8))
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

        // Security & Play Protect Status
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = Color(0xFF0E162C)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("SECURITY & PLAY PROTECT AUDIT", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, color = Color(0xFF00F5D4))
                    Text("• Version: 2.1.0-CyberShield (Android 10+ Compatible • API 29-34+)", style = MaterialTheme.typography.bodySmall, color = Color(0xFFCBD5E1), fontWeight = FontWeight.SemiBold)
                    Text("• 100% On-Device Local Processing (Zero External Telemetry)", style = MaterialTheme.typography.bodySmall, color = Color(0xFFCBD5E1))
                    Text("• Zero Sensitive Permissions (QUERY_ALL_PACKAGES removed)", style = MaterialTheme.typography.bodySmall, color = Color(0xFFCBD5E1))
                    Text("• Compliant with Google Play Protect PHA security policies", style = MaterialTheme.typography.bodySmall, color = Color(0xFFCBD5E1))
                }
            }
        }
    }
}
