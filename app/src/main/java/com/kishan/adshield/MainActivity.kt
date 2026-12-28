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
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.*
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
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
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.kishan.adshield.accessibility.YouTubeAdSkipService
import com.kishan.adshield.data.*
import com.kishan.adshield.network.AirplaneModeToggler
import com.kishan.adshield.network.NetworkResetMonitor
import com.kishan.adshield.ui.theme.AdShieldTheme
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
    companion object {
        const val EXTRA_OPEN_TAB = "extra_open_tab"
    }

    private var requestedTabState = mutableIntStateOf(-1)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        BlocklistSyncWorker.schedule12HourSync(applicationContext)
        com.kishan.adshield.shizuku.ShizukuManager.initialize(applicationContext)
        NetworkResetMonitor.syncWithPreferences(applicationContext)
        handleOpenTabIntent(intent)

        setContent {
            AdShieldTheme {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background
                ) {
                    AdShieldApp(
                        requestedTab = requestedTabState.intValue,
                        onRequestedTabConsumed = { requestedTabState.intValue = -1 }
                    )
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleOpenTabIntent(intent)
    }

    private fun handleOpenTabIntent(intent: Intent?) {
        val tab = intent?.getIntExtra(EXTRA_OPEN_TAB, -1) ?: -1
        if (tab in 0..3) {
            requestedTabState.intValue = tab
        }
    }
}

data class InstalledAppItem(
    val name: String,
    val packageName: String,
    val isBypassed: Boolean
)

@Composable
fun AdShieldApp(
    requestedTab: Int = -1,
    onRequestedTabConsumed: () -> Unit = {}
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val dao = remember { AppDatabase.getInstance(context).dao() }

    val isVpnRunning by AdBlockVpnService.isRunningFlow.collectAsStateWithLifecycle()
    val isYtSkipEnabled by YouTubeAdSkipService.isServiceEnabledFlow.collectAsStateWithLifecycle()
    val logs by dao.getRecentLogs().collectAsStateWithLifecycle(initialValue = emptyList())
    val blockedCount by dao.getBlockedCount().collectAsStateWithLifecycle(initialValue = 0)
    val allowedCount by dao.getAllowedCount().collectAsStateWithLifecycle(initialValue = 0)
    val autoDetectedCount by dao.getAutoDetectedCount().collectAsStateWithLifecycle(initialValue = 0)
    val ytSkippedCount by dao.getYtSkippedCount().collectAsStateWithLifecycle(initialValue = 0)
    val customRules by dao.getAllRules().collectAsStateWithLifecycle(initialValue = emptyList())
    val blocklistSources by dao.getAllSources().collectAsStateWithLifecycle(initialValue = emptyList())
    val topBlockedDomains by dao.getTopBlockedDomains().collectAsStateWithLifecycle(initialValue = emptyList())
    val topTrackingApps by dao.getTopTrackingApps().collectAsStateWithLifecycle(initialValue = emptyList())

    var selectedTab by rememberSaveable { mutableIntStateOf(0) }
    LaunchedEffect(requestedTab) {
        if (requestedTab in 0..3) {
            selectedTab = requestedTab
            onRequestedTabConsumed()
        }
    }
    var ruleCount by remember { mutableIntStateOf(BlocklistManager.getRuleCount()) }
    var bypassedAppsCount by remember { mutableIntStateOf(AdShieldPreferences.getBypassedApps(context).size) }
    var bypassDirty by remember { mutableStateOf(false) }
    var bypassBeforeDialog by remember { mutableStateOf<Set<String>>(emptySet()) }
    var isSyncing by remember { mutableStateOf(false) }
    var showBypassDialog by remember { mutableStateOf(false) }
    var showAddSourceDialog by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        BlocklistManager.initialize(context)
        ruleCount = BlocklistManager.getRuleCount()
    }

    // Android 13+: without this the status / "skipper paused" notifications are silently suppressed.
    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { }
    LaunchedEffect(Unit) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            androidx.core.content.ContextCompat.checkSelfPermission(context, android.Manifest.permission.POST_NOTIFICATIONS)
            != android.content.pm.PackageManager.PERMISSION_GRANTED
        ) {
            notificationPermissionLauncher.launch(android.Manifest.permission.POST_NOTIFICATIONS)
        }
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
            Surface(
                color = MaterialTheme.colorScheme.background,
                modifier = Modifier
                    .fillMaxWidth()
                    .drawBehind {
                        // High-end precision industrial bottom separator line
                        drawLine(
                            color = Color(0xFF152033),
                            start = Offset(0f, size.height),
                            end = Offset(size.width, size.height),
                            strokeWidth = 1.dp.toPx()
                        )
                    }
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .statusBarsPadding()
                        .padding(horizontal = 20.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(Color(0xFF070E20))
                                .border(1.dp, Color(0xFF1B3252), RoundedCornerShape(10.dp)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                painter = painterResource(R.drawable.ic_adshield_logo),
                                contentDescription = "AdShield Logo",
                                tint = Color.Unspecified,
                                modifier = Modifier.size(30.dp)
                            )
                        }

                        Spacer(Modifier.width(12.dp))

                        Column {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    "ADSHIELD",
                                    fontWeight = FontWeight.Black,
                                    fontSize = 17.sp,
                                    letterSpacing = 1.2.sp,
                                    color = MaterialTheme.colorScheme.onBackground
                                )
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    "PRIVATE",
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 13.sp,
                                    letterSpacing = 0.8.sp,
                                    color = Color(0xFF00E5FF)
                                )
                                Spacer(Modifier.width(6.dp))
                                Surface(
                                    color = Color(0xFF132338),
                                    shape = RoundedCornerShape(6.dp),
                                    border = BorderStroke(1.dp, Color(0xFF1B3857))
                                ) {
                                    Text(
                                        "v3.4",
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = Color(0xFF80F0FF),
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp)
                                    )
                                }
                            }
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Box(
                                    modifier = Modifier
                                        .size(6.dp)
                                        .clip(CircleShape)
                                        .background(if (isVpnRunning) Color(0xFF00E676) else Color(0xFF64748B))
                                )
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    if (isVpnRunning) "SYSTEM PROTECTED // ZERO LEAKS" else "FIREWALL DISARMED // STANDBY",
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold,
                                    letterSpacing = 0.6.sp,
                                    color = if (isVpnRunning) Color(0xFF00E676) else Color(0xFF94A3B8)
                                )
                            }
                        }
                    }

                    if (selectedTab == 1) {
                        IconButton(
                            onClick = { scope.launch { dao.clearLogs() } },
                            modifier = Modifier
                                .size(36.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(Color(0xFF10192A))
                                .border(1.dp, Color(0xFF1F2C44), RoundedCornerShape(8.dp))
                        ) {
                            Icon(
                                Icons.Default.DeleteSweep,
                                contentDescription = "Purge Logs",
                                tint = Color(0xFF94A3B8),
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            }
        },
        bottomBar = {
            Surface(
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                modifier = Modifier
                    .fillMaxWidth()
                    .drawBehind {
                        drawLine(
                            color = Color(0xFF152033),
                            start = Offset(0f, 0f),
                            end = Offset(size.width, 0f),
                            strokeWidth = 1.dp.toPx()
                        )
                    }
            ) {
                NavigationBar(
                    containerColor = Color.Transparent,
                    tonalElevation = 0.dp,
                    modifier = Modifier.navigationBarsPadding()
                ) {
                    NavigationBarItem(
                        selected = selectedTab == 0,
                        onClick = { selectedTab = 0 },
                        icon = { Icon(Icons.Default.Shield, contentDescription = null, modifier = Modifier.size(22.dp)) },
                        label = { Text("CONSOLE", fontWeight = FontWeight.Bold, fontSize = 10.sp, letterSpacing = 0.5.sp) },
                        colors = NavigationBarItemDefaults.colors(
                            indicatorColor = Color(0xFF0C2438),
                            selectedIconColor = Color(0xFF00E5FF),
                            selectedTextColor = Color(0xFF00E5FF),
                            unselectedIconColor = Color(0xFF64748B),
                            unselectedTextColor = Color(0xFF64748B)
                        )
                    )
                    NavigationBarItem(
                        selected = selectedTab == 1,
                        onClick = { selectedTab = 1 },
                        icon = { Icon(Icons.AutoMirrored.Filled.ListAlt, contentDescription = null, modifier = Modifier.size(22.dp)) },
                        label = { Text("TRAFFIC", fontWeight = FontWeight.Bold, fontSize = 10.sp, letterSpacing = 0.5.sp) },
                        colors = NavigationBarItemDefaults.colors(
                            indicatorColor = Color(0xFF0C2438),
                            selectedIconColor = Color(0xFF00E5FF),
                            selectedTextColor = Color(0xFF00E5FF),
                            unselectedIconColor = Color(0xFF64748B),
                            unselectedTextColor = Color(0xFF64748B)
                        )
                    )
                    NavigationBarItem(
                        selected = selectedTab == 2,
                        onClick = { selectedTab = 2 },
                        icon = { Icon(Icons.Default.Dns, contentDescription = null, modifier = Modifier.size(22.dp)) },
                        label = { Text("RULES & AI", fontWeight = FontWeight.Bold, fontSize = 10.sp, letterSpacing = 0.5.sp) },
                        colors = NavigationBarItemDefaults.colors(
                            indicatorColor = Color(0xFF0C2438),
                            selectedIconColor = Color(0xFF00E5FF),
                            selectedTextColor = Color(0xFF00E5FF),
                            unselectedIconColor = Color(0xFF64748B),
                            unselectedTextColor = Color(0xFF64748B)
                        )
                    )
                    NavigationBarItem(
                        selected = selectedTab == 3,
                        onClick = { selectedTab = 3 },
                        icon = { Icon(Icons.Default.Tune, contentDescription = null, modifier = Modifier.size(22.dp)) },
                        label = { Text("ENGINE", fontWeight = FontWeight.Bold, fontSize = 10.sp, letterSpacing = 0.5.sp) },
                        colors = NavigationBarItemDefaults.colors(
                            indicatorColor = Color(0xFF0C2438),
                            selectedIconColor = Color(0xFF00E5FF),
                            selectedTextColor = Color(0xFF00E5FF),
                            unselectedIconColor = Color(0xFF64748B),
                            unselectedTextColor = Color(0xFF64748B)
                        )
                    )
                }
            }
        }
    ) { padding ->
        Box(
            modifier = Modifier
                .padding(padding)
                .fillMaxSize()
        ) {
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
                        val normalized = HostsParser.normalize(domain)
                        if (normalized != null) {
                            scope.launch {
                                dao.insertRule(CustomRule(normalized, isBlocked, "USER"))
                                BlocklistManager.reloadCustomRules(context)
                                ruleCount = BlocklistManager.getRuleCount()
                            }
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
                            BlocklistManager.rebuildFeeds(context)
                            ruleCount = BlocklistManager.getRuleCount()
                        }
                    },
                    onDeleteSource = { source ->
                        scope.launch {
                            dao.deleteSource(source)
                            BlocklistManager.deleteSourceData(context, source.url) // its domains leave memory immediately
                            ruleCount = BlocklistManager.getRuleCount()
                        }
                    },
                    onOpenAddSourceDialog = { showAddSourceDialog = true },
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
                    bypassedAppsCount = bypassedAppsCount,
                    onOpenAppBypass = {
                        bypassBeforeDialog = AdShieldPreferences.getBypassedApps(context)
                        showBypassDialog = true
                    }
                )
            }
            PrivateDnsWarning(isVpnRunning = isVpnRunning, modifier = Modifier.align(Alignment.TopCenter))
            if (bypassDirty && isVpnRunning) {
                Surface(
                    color = Color(0xFF0A2438),
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, Color(0xFF00E5FF)),
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(12.dp)
                        .fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            "Bypassed apps changed. Restart VPN to apply.",
                            color = Color(0xFFE0F7FA),
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.weight(1f)
                        )
                        Spacer(Modifier.width(10.dp))
                        Button(
                            onClick = {
                                bypassDirty = false
                                val i = Intent(context, AdBlockVpnService::class.java).apply {
                                    action = AdBlockVpnService.ACTION_RESTART
                                }
                                context.startForegroundService(i)
                            },
                            shape = RoundedCornerShape(8.dp),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = Color(0xFF00E5FF),
                                contentColor = Color(0xFF030712)
                            )
                        ) {
                            Text("Restart VPN", fontSize = 11.sp, fontWeight = FontWeight.Black)
                        }
                    }
                }
            }
        }
    }

    if (showBypassDialog) {
        AppBypassDialog(onDismiss = {
            showBypassDialog = false
            val after = AdShieldPreferences.getBypassedApps(context)
            bypassedAppsCount = after.size
            if (after != bypassBeforeDialog && isVpnRunning) {
                bypassDirty = true
            }
        })
    }

    if (showAddSourceDialog) {
        AddSourceDialog(
            onDismiss = { showAddSourceDialog = false },
            onAddSource = { name, url ->
                val cleanUrl = url.trim()
                if (AdShieldPreferences.isValidHttpsUrl(cleanUrl)) {
                    scope.launch {
                        dao.insertSource(BlocklistSource(url = cleanUrl, name = name.trim()))
                        BlocklistSyncWorker.runImmediateSync(context) // download the new feed right away
                        showAddSourceDialog = false
                    }
                }
            }
        )
    }
}

// -----------------------------------------------------------------------------
