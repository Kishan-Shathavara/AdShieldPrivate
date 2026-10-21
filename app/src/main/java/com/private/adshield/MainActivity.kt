package com.private.adshield

import android.app.Activity
import android.content.Intent
import android.net.VpnService
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.private.adshield.accessibility.YouTubeAdSkipService
import com.private.adshield.data.AppDatabase
import com.private.adshield.data.BlocklistManager
import com.private.adshield.data.CustomRule
import com.private.adshield.data.DnsLog
import com.private.adshield.vpn.AdBlockVpnService
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.*

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            val darkTheme = isSystemInDarkTheme()
            val colorScheme = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val context = LocalContext.current
                if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
            } else {
                if (darkTheme) darkColorScheme() else lightColorScheme()
            }

            MaterialTheme(colorScheme = colorScheme) {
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

@OptIn(ExperimentalMaterial3Api::class)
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

    val toggleVpn = {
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
                title = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            Icons.Default.Shield,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary
                        )
                        Spacer(Modifier.width(8.dp))
                        Text("AdShield Private", fontWeight = FontWeight.Bold)
                    }
                },
                actions = {
                    if (selectedTab == 1) {
                        IconButton(onClick = { scope.launch { dao.clearLogs() } }) {
                            Icon(Icons.Default.DeleteSweep, contentDescription = "Clear Logs")
                        }
                    }
                }
            )
        },
        bottomBar = {
            NavigationBar {
                NavigationBarItem(
                    selected = selectedTab == 0,
                    onClick = { selectedTab = 0 },
                    icon = { Icon(Icons.Default.Dashboard, contentDescription = null) },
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
                    icon = { Icon(Icons.Default.Rule, contentDescription = null) },
                    label = { Text("Blocklists") }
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
                            dao.insertRule(CustomRule(domain, !currentlyBlocked))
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
                            dao.insertRule(CustomRule(domain.lowercase().trim(), isBlocked))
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
                    onSyncHosts = {
                        scope.launch {
                            isSyncing = true
                            try {
                                BlocklistManager.syncRemoteHosts(context)
                                ruleCount = BlocklistManager.getRuleCount()
                            } catch (_: Exception) {}
                            isSyncing = false
                        }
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
    ruleCount: Int,
    onToggleVpn: () -> Unit,
    onOpenAccessibility: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // Main DNS VPN Card
        ElevatedCard(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.elevatedCardColors(
                containerColor = if (isVpnRunning)
                    MaterialTheme.colorScheme.primaryContainer
                else
                    MaterialTheme.colorScheme.surfaceVariant
            )
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(24.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (isVpnRunning) "System Ad-Blocker Active" else "Protection Paused",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = if (isVpnRunning)
                            "Blocking ads across browsers & installed apps ($ruleCount domains loaded)"
                        else
                            "Tap switch to start local DNS filtering",
                        style = MaterialTheme.typography.bodyMedium
                    )
                }
                Switch(
                    checked = isVpnRunning,
                    onCheckedChange = { onToggleVpn() }
                )
            }
        }

        // Stats Row
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            OutlinedCard(modifier = Modifier.weight(1f)) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text("Ads Blocked", style = MaterialTheme.typography.labelMedium)
                    Text(
                        "$blockedCount",
                        style = MaterialTheme.typography.headlineMedium,
                        color = MaterialTheme.colorScheme.error,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
            OutlinedCard(modifier = Modifier.weight(1f)) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text("Allowed Queries", style = MaterialTheme.typography.labelMedium)
                    Text(
                        "$allowedCount",
                        style = MaterialTheme.typography.headlineMedium,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }

        // YouTube Auto-Skipper Card
        ElevatedCard(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(20.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            Icons.Default.SmartDisplay,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.error
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            "YouTube Ad Auto-Skipper",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                    Badge(
                        containerColor = if (isYtSkipEnabled)
                            MaterialTheme.colorScheme.primary
                        else
                            MaterialTheme.colorScheme.errorContainer
                    ) {
                        Text(
                            if (isYtSkipEnabled) "ACTIVE" else "INACTIVE",
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    "Automatically clicks 'Skip Ad' buttons in the official YouTube app within milliseconds and logs every skipped video ad.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(12.dp))
                FilledTonalButton(
                    onClick = onOpenAccessibility,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Default.SettingsAccessibility, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text(if (isYtSkipEnabled) "Manage Accessibility Service" else "Enable in Accessibility Settings")
                }
            }
        }
    }
}

@Composable
fun LogsTab(
    logs: List<DnsLog>,
    onQuickToggleRule: (String, Boolean) -> Unit
) {
    var searchQuery by remember { mutableStateOf("") }
    var filterBlockedOnly by remember { mutableStateOf(false) }
    val timeFormatter = remember { SimpleDateFormat("HH:mm:ss", Locale.getDefault()) }

    val filteredLogs = logs.filter {
        (!filterBlockedOnly || it.isBlocked) &&
            (searchQuery.isBlank() ||
                it.domain.contains(searchQuery, ignoreCase = true) ||
                it.appName.contains(searchQuery, ignoreCase = true))
    }

    Column(modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                placeholder = { Text("Search domain or app...") },
                leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                singleLine = true,
                modifier = Modifier.weight(1f)
            )
            FilterChip(
                selected = filterBlockedOnly,
                onClick = { filterBlockedOnly = !filterBlockedOnly },
                label = { Text("Blocked") }
            )
        }

        if (filteredLogs.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("No network logs recorded yet.", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        } else {
            LazyColumn(
                verticalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = PaddingValues(bottom = 16.dp)
            ) {
                items(filteredLogs, key = { it.id }) { log ->
                    Card(
                        colors = CardDefaults.cardColors(
                            containerColor = if (log.isBlocked)
                                MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.35f)
                            else
                                MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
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
                                    overflow = TextOverflow.Ellipsis
                                )
                                Spacer(Modifier.height(2.dp))
                                Text(
                                    text = "${log.appName} • ${timeFormatter.format(Date(log.timestamp))}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            AssistChip(
                                onClick = {
                                    if (log.type == "DNS") {
                                        onQuickToggleRule(log.domain, log.isBlocked)
                                    }
                                },
                                label = {
                                    Text(if (log.isBlocked) "BLOCKED" else "ALLOWED")
                                }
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
    onSyncHosts: () -> Unit
) {
    var domainInput by remember { mutableStateOf("") }

    Column(
        modifier = Modifier.fillMaxSize().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        ElevatedCard(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text(
                    "StevenBlack Unified Hosts List",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    "$ruleCount active ad & tracker domains in memory.",
                    style = MaterialTheme.typography.bodySmall
                )
                Spacer(Modifier.height(12.dp))
                Button(
                    onClick = onSyncHosts,
                    enabled = !isSyncing,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    if (isSyncing) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                        Spacer(Modifier.width(8.dp))
                        Text("Downloading & Parsing Hosts...")
                    } else {
                        Icon(Icons.Default.CloudDownload, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text("Update Global Blocklist (StevenBlack)")
                    }
                }
            }
        }

        // Custom Domain Input
        OutlinedTextField(
            value = domainInput,
            onValueChange = { domainInput = it },
            label = { Text("Add Custom Domain (e.g. ads.example.com)") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )

        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Button(
                onClick = {
                    if (domainInput.isNotBlank()) {
                        onAddRule(domainInput, true)
                        domainInput = ""
                    }
                },
                modifier = Modifier.weight(1f),
                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
            ) {
                Text("Block Domain")
            }
            OutlinedButton(
                onClick = {
                    if (domainInput.isNotBlank()) {
                        onAddRule(domainInput, false)
                        domainInput = ""
                    }
                },
                modifier = Modifier.weight(1f)
            ) {
                Text("Whitelist Domain")
            }
        }

        Text("Custom Rules (${customRules.size})", style = MaterialTheme.typography.titleSmall)

        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(customRules, key = { it.domain }) { rule ->
                OutlinedCard(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp).fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column {
                            Text(rule.domain, fontWeight = FontWeight.SemiBold)
                            Text(
                                if (rule.isBlocked) "Custom Blacklist" else "Custom Whitelist",
                                style = MaterialTheme.typography.labelSmall,
                                color = if (rule.isBlocked) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
                            )
                        }
                        IconButton(onClick = { onDeleteRule(rule) }) {
                            Icon(Icons.Default.Delete, contentDescription = "Remove")
                        }
                    }
                }
            }
        }
    }
}
