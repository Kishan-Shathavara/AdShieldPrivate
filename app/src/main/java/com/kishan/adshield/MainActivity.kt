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
            // High-End Industrial Cyber-Security Dark Theme Palette
            val industrialDarkColorScheme = darkColorScheme(
                primary = Color(0xFF00E5FF),             // Precision Cyber Cyan
                onPrimary = Color(0xFF030712),           // Deep Black
                primaryContainer = Color(0xFF082638),    // Muted Cyan Container
                onPrimaryContainer = Color(0xFF80F0FF),  // High-contrast Cyan
                secondary = Color(0xFF8B5CF6),           // Hyper Violet Accent
                onSecondary = Color(0xFFFFFFFF),
                secondaryContainer = Color(0xFF241548),
                onSecondaryContainer = Color(0xFFDDD6FE),
                tertiary = Color(0xFF00E676),            // Active LED Emerald Mint
                onTertiary = Color(0xFF01240F),
                tertiaryContainer = Color(0xFF003817),
                onTertiaryContainer = Color(0xFFA7F3D0),
                background = Color(0xFF050811),          // OLED Carbon Black
                onBackground = Color(0xFFF1F5F9),        // Crisp Platinum Text
                surface = Color(0xFF0A0F1D),             // Base Surface
                onSurface = Color(0xFFF1F5F9),
                surfaceVariant = Color(0xFF101828),      // Subtle Card Surface
                onSurfaceVariant = Color(0xFF94A3B8),    // Muted Secondary Slate
                surfaceContainerLowest = Color(0xFF03050A),
                surfaceContainerLow = Color(0xFF070B14),
                surfaceContainer = Color(0xFF0D1424),    // Industrial Card Surface
                surfaceContainerHigh = Color(0xFF131E34),
                surfaceContainerHighest = Color(0xFF1A2744),
                outline = Color(0xFF1C283E),             // Precision 1dp Border
                outlineVariant = Color(0xFF283854),
                error = Color(0xFFFF3B30),               // Laser Warning Red
                onError = Color(0xFFFFFFFF),
                errorContainer = Color(0xFF450D0A),
                onErrorContainer = Color(0xFFFFB4AB)
            )

            MaterialTheme(colorScheme = industrialDarkColorScheme) {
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

    var selectedTab by rememberSaveable { mutableStateOf(0) }
    var ruleCount by remember { mutableIntStateOf(BlocklistManager.getRuleCount()) }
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
                    onOpenAppBypass = { showBypassDialog = true }
                )
            }
            PrivateDnsWarning(isVpnRunning = isVpnRunning, modifier = Modifier.align(Alignment.TopCenter))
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
                    BlocklistSyncWorker.runImmediateSync(context) // download the new feed right away
                    showAddSourceDialog = false
                }
            }
        )
    }
}

// -----------------------------------------------------------------------------
// TAB 0: DASHBOARD / CONSOLE
// -----------------------------------------------------------------------------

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
    val isIgnoringBattery = remember {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            powerManager.isIgnoringBatteryOptimizations(context.packageName)
        } else true
    }

    // High-tech radar pulse animation
    val pulseTransition = rememberInfiniteTransition(label = "industrial_radar_pulse")
    val pulseScale1 by pulseTransition.animateFloat(
        initialValue = 1.0f,
        targetValue = if (isVpnRunning) 1.25f else 1.0f,
        animationSpec = infiniteRepeatable(
            animation = tween(2200, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "radar_ring_1"
    )
    val pulseAlpha1 by pulseTransition.animateFloat(
        initialValue = if (isVpnRunning) 0.6f else 0.0f,
        targetValue = 0.0f,
        animationSpec = infiniteRepeatable(
            animation = tween(2200, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "radar_alpha_1"
    )

    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp),
        contentPadding = PaddingValues(top = 16.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // Master Industrial Hero Console
        item {
            Card(
                shape = RoundedCornerShape(24.dp),
                border = BorderStroke(
                    1.dp,
                    if (isVpnRunning) Brush.horizontalGradient(listOf(Color(0xFF00E5FF), Color(0xFF8B5CF6)))
                    else Brush.horizontalGradient(listOf(Color(0xFF1E283E), Color(0xFF111726)))
                ),
                colors = CardDefaults.cardColors(
                    containerColor = if (isVpnRunning) Color(0xFF0B1426) else Color(0xFF090D1A)
                ),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    // Radar Console Emblem
                    Box(
                        modifier = Modifier.size(110.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        // Expanding sonar ring 1
                        if (isVpnRunning) {
                            Box(
                                modifier = Modifier
                                    .size(110.dp)
                                    .scale(pulseScale1)
                                    .clip(CircleShape)
                                    .border(1.5.dp, Color(0xFF00E5FF).copy(alpha = pulseAlpha1), CircleShape)
                            )
                        }

                        // Inner glowing core
                        Box(
                            modifier = Modifier
                                .size(88.dp)
                                .clip(CircleShape)
                                .background(
                                    Brush.radialGradient(
                                        if (isVpnRunning) listOf(Color(0xFF00E5FF).copy(alpha = 0.25f), Color(0xFF8B5CF6).copy(alpha = 0.08f), Color.Transparent)
                                        else listOf(Color(0xFF1A263D).copy(alpha = 0.3f), Color.Transparent)
                                    )
                                )
                                .border(
                                    2.dp,
                                    if (isVpnRunning) Color(0xFF00E5FF) else Color(0xFF334155),
                                    CircleShape
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = if (isVpnRunning) Icons.Default.Shield else Icons.Default.ShieldMoon,
                                contentDescription = null,
                                tint = if (isVpnRunning) Color(0xFF00E5FF) else Color(0xFF64748B),
                                modifier = Modifier.size(46.dp)
                            )
                        }
                    }

                    Spacer(Modifier.height(18.dp))

                    // Tactical Status Pill
                    Surface(
                        color = if (isVpnRunning) Color(0xFF002A1E) else Color(0xFF171E2D),
                        shape = RoundedCornerShape(20.dp),
                        border = BorderStroke(1.dp, if (isVpnRunning) Color(0xFF00E676).copy(alpha = 0.5f) else Color(0xFF28364D))
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(7.dp)
                                    .clip(CircleShape)
                                    .background(if (isVpnRunning) Color(0xFF00E676) else Color(0xFF94A3B8))
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = if (isVpnRunning) "SYSTEM FIREWALL // ARMED & ACTIVE" else "SHIELD DISARMED // TAP TO ENGAGE",
                                fontWeight = FontWeight.Bold,
                                fontSize = 11.sp,
                                letterSpacing = 0.8.sp,
                                color = if (isVpnRunning) Color(0xFF00E676) else Color(0xFF94A3B8)
                            )
                        }
                    }

                    Spacer(Modifier.height(10.dp))

                    Text(
                        text = if (isVpnRunning)
                            "$ruleCount ACTIVE THREAT SIGNATURES ENFORCED"
                        else
                            "INTERCEPTOR STANDBY • DUAL-STACK DNS READY",
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 12.sp,
                        letterSpacing = 0.5.sp,
                        color = Color(0xFFCBD5E1),
                        textAlign = TextAlign.Center
                    )

                    Spacer(Modifier.height(20.dp))

                    // High-tech Tactical Master Switch
                    Button(
                        onClick = onToggleVpn,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(52.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (isVpnRunning) Color(0xFF122238) else Color(0xFF00E5FF),
                            contentColor = if (isVpnRunning) Color(0xFF00E5FF) else Color(0xFF030712)
                        ),
                        border = if (isVpnRunning) BorderStroke(1.dp, Color(0xFF00E5FF)) else null
                    ) {
                        Icon(
                            if (isVpnRunning) Icons.Default.PowerSettingsNew else Icons.Default.Shield,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(10.dp))
                        Text(
                            text = if (isVpnRunning) "DISENGAGE SYSTEM FIREWALL" else "ENGAGE ADSHIELD FIREWALL",
                            fontWeight = FontWeight.Black,
                            fontSize = 13.sp,
                            letterSpacing = 1.sp
                        )
                    }

                    Spacer(Modifier.height(18.dp))

                    // 3-Metric Industrial Telemetry Strip
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(Color(0xFF060B16))
                            .border(1.dp, Color(0xFF141F32), RoundedCornerShape(12.dp))
                            .padding(vertical = 10.dp, horizontal = 12.dp),
                        horizontalArrangement = Arrangement.SpaceAround,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        TelemetryStripItem(label = "DNS CACHE", value = "< 1ms", tint = Color(0xFF00E5FF))
                        Box(modifier = Modifier.height(24.dp).width(1.dp).background(Color(0xFF1B2A42)))
                        TelemetryStripItem(label = "ENCRYPTION", value = "TLS 1.3", tint = Color(0xFF8B5CF6))
                        Box(modifier = Modifier.height(24.dp).width(1.dp).background(Color(0xFF1B2A42)))
                        TelemetryStripItem(label = "LEAK SHIELD", value = "IPv4/IPv6", tint = Color(0xFF00E676))
                    }
                }
            }
        }

        // Section Title: Telemetry Grid
        item {
            Text(
                "// REAL-TIME TRAFFIC COUNTERS",
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 1.2.sp,
                color = Color(0xFF64748B)
            )
        }

        // Metrics 4-Grid
        item {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                IndustrialMetricCard(
                    title = "ADS BLOCKED",
                    value = "$blockedCount",
                    color = Color(0xFFFF3B30),
                    icon = Icons.Default.Block,
                    trend = "Port 53 UDP Intercept",
                    modifier = Modifier.weight(1f)
                )
                IndustrialMetricCard(
                    title = "AI DETECTED",
                    value = "$autoDetectedCount",
                    color = Color(0xFF00E5FF),
                    icon = Icons.Default.Psychology,
                    trend = "Zero-Day Quarantine",
                    modifier = Modifier.weight(1f)
                )
            }
        }

        item {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                IndustrialMetricCard(
                    title = "MEDIA SKIPPED",
                    value = "$ytSkippedCount",
                    color = Color(0xFF8B5CF6),
                    icon = Icons.Default.SmartDisplay,
                    trend = "YouTube / Spotify",
                    modifier = Modifier.weight(1f)
                )
                IndustrialMetricCard(
                    title = "CLEAN TRAFFIC",
                    value = "$allowedCount",
                    color = Color(0xFF00E676),
                    icon = Icons.Default.CheckCircle,
                    trend = "Pass-Through Queries",
                    modifier = Modifier.weight(1f)
                )
            }
        }

        // Visual Privacy Analytics: Top Blocked Domains
        if (topBlockedDomains.isNotEmpty()) {
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                    shape = RoundedCornerShape(20.dp),
                    border = BorderStroke(1.dp, Color(0xFF19253B)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Default.BarChart, contentDescription = null, tint = Color(0xFF00E5FF), modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(8.dp))
                                Text("TOP BLOCKED NETWORK TARGETS", fontWeight = FontWeight.Bold, color = Color(0xFFF1F5F9), fontSize = 12.sp, letterSpacing = 0.8.sp)
                            }
                            Text("HITS", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = Color(0xFF64748B), letterSpacing = 1.sp)
                        }

                        val maxCount = topBlockedDomains.maxOfOrNull { it.count }?.toFloat() ?: 1f
                        topBlockedDomains.forEach { stat ->
                            Column {
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Text(
                                        stat.domain,
                                        style = MaterialTheme.typography.bodySmall,
                                        fontFamily = FontFamily.Monospace,
                                        fontSize = 12.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        color = Color(0xFFCBD5E1),
                                        modifier = Modifier.weight(1f)
                                    )
                                    Text(
                                        "${stat.count}",
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Black,
                                        fontFamily = FontFamily.Monospace,
                                        color = Color(0xFFFF3B30)
                                    )
                                }
                                Spacer(Modifier.height(6.dp))
                                LinearProgressIndicator(
                                    progress = { (stat.count / maxCount).coerceIn(0f, 1f) },
                                    modifier = Modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(2.dp)),
                                    color = Color(0xFF00E5FF),
                                    trackColor = Color(0xFF141F32)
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
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                    shape = RoundedCornerShape(20.dp),
                    border = BorderStroke(1.dp, Color(0xFF19253B)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Default.Warning, contentDescription = null, tint = Color(0xFF8B5CF6), modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(8.dp))
                                Text("MOST INTRUSIVE INSTALLED APPS", fontWeight = FontWeight.Bold, color = Color(0xFFF1F5F9), fontSize = 12.sp, letterSpacing = 0.8.sp)
                            }
                            Text("ATTEMPTS", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = Color(0xFF64748B), letterSpacing = 1.sp)
                        }

                        val maxAppCount = topTrackingApps.maxOfOrNull { it.count }?.toFloat() ?: 1f
                        topTrackingApps.forEach { stat ->
                            Column {
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Text(
                                        stat.appName,
                                        style = MaterialTheme.typography.bodySmall,
                                        fontWeight = FontWeight.SemiBold,
                                        color = Color(0xFFCBD5E1)
                                    )
                                    Text(
                                        "${stat.count} blocked",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = Color(0xFF8B5CF6),
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                                Spacer(Modifier.height(6.dp))
                                LinearProgressIndicator(
                                    progress = { (stat.count / maxAppCount).coerceIn(0f, 1f) },
                                    modifier = Modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(2.dp)),
                                    color = Color(0xFF8B5CF6),
                                    trackColor = Color(0xFF141F32)
                                )
                            }
                        }
                    }
                }
            }
        }

        // Active Subsystems Checklist
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                shape = RoundedCornerShape(20.dp),
                border = BorderStroke(1.dp, Color(0xFF19253B)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("// ACTIVE DEFENSE SUBSYSTEMS", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, letterSpacing = 1.sp, color = Color(0xFF64748B))
                    IndustrialDefenseRow(title = "Dual-Stack DNS Interception", subtitle = "IPv4 (10.111.222.1) + IPv6 loopback guarantees zero leak", active = true)
                    IndustrialDefenseRow(title = "In-Memory DNS TTL Micro-Cache", subtitle = "Sub-millisecond resolution (<1ms) without network calls", active = true)
                    IndustrialDefenseRow(title = "DNS-over-HTTPS (DoH)", subtitle = "TLS 1.3 encrypted upstream forwarding to ISP-proof resolvers", active = AdShieldPreferences.isDohEnabled(context))
                    IndustrialDefenseRow(title = "Android Quick Settings Shade Tile", subtitle = "Instant 1-tap firewall toggle from notification bar", active = true)
                }
            }
        }

        // Streaming Ad Auto-Skipper & Muter Card
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                shape = RoundedCornerShape(20.dp),
                border = BorderStroke(1.dp, Color(0xFF19253B)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(20.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.weight(1f)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(36.dp)
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(Color(0xFF2C1014)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(Icons.Default.SmartDisplay, contentDescription = null, tint = Color(0xFFFF3B30), modifier = Modifier.size(20.dp))
                            }
                            Spacer(Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    "Streaming Ad Auto-Skipper",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 15.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Spacer(Modifier.height(2.dp))
                                Text(
                                    "YouTube, Spotify, Twitch & SoundCloud",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = Color(0xFF64748B),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                        Spacer(Modifier.width(12.dp))
                        Surface(
                            color = if (isYtSkipEnabled) Color(0xFF002A1E) else Color(0xFF1A2234),
                            shape = RoundedCornerShape(8.dp),
                            border = BorderStroke(1.dp, if (isYtSkipEnabled) Color(0xFF00E676) else Color(0xFF334155))
                        ) {
                            Text(
                                if (isYtSkipEnabled) "ACTIVE" else "OFFLINE",
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                fontWeight = FontWeight.Bold,
                                fontSize = 10.sp,
                                letterSpacing = 0.8.sp,
                                maxLines = 1,
                                softWrap = false,
                                color = if (isYtSkipEnabled) Color(0xFF00E676) else Color(0xFF94A3B8)
                            )
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    Text(
                        "Auto-clicks 'Skip' and auto-dismisses 'My Ad Center' on YouTube in <400ms. Mutes device volume during audio/video ads in Spotify and Twitch, restoring original volume the instant music resumes.",
                        style = MaterialTheme.typography.bodySmall,
                        color = Color(0xFF94A3B8)
                    )
                    Spacer(Modifier.height(14.dp))
                    FilledTonalButton(
                        onClick = onOpenAccessibility,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth(),
                        colors = ButtonDefaults.filledTonalButtonColors(containerColor = Color(0xFF131F34), contentColor = Color(0xFF00E5FF)),
                        border = BorderStroke(1.dp, Color(0xFF1F3252))
                    ) {
                        Icon(Icons.Default.SettingsAccessibility, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(if (isYtSkipEnabled) "Configure Accessibility Service" else "Enable Streaming Auto-Skipper", fontWeight = FontWeight.Bold)
                    }
                }
            }
        }

        // Battery Optimization Warning Card (if needed)
        if (!isIgnoringBattery) {
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = Color(0xFF26190B)),
                    shape = RoundedCornerShape(20.dp),
                    border = BorderStroke(1.dp, Color(0xFFF59E0B)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(18.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.BatterySaver, contentDescription = null, tint = Color(0xFFF59E0B))
                            Spacer(Modifier.width(8.dp))
                            Text("UNRESTRICTED BACKGROUND EXECUTION", fontWeight = FontWeight.Bold, color = Color(0xFFF59E0B), fontSize = 12.sp, letterSpacing = 0.8.sp)
                        }
                        Spacer(Modifier.height(6.dp))
                        Text("Grant battery optimization exemption so OEM task managers (MIUI, One UI, ColorOS) do not terminate AdShield during deep sleep.", style = MaterialTheme.typography.bodySmall, color = Color(0xFFF1F5F9))
                        Spacer(Modifier.height(12.dp))
                        Button(
                            onClick = {
                                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                                    val intent = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS).apply {
                                        data = Uri.parse("package:${context.packageName}")
                                    }
                                    context.startActivity(intent)
                                }
                            },
                            shape = RoundedCornerShape(10.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFF59E0B), contentColor = Color(0xFF050B14))
                        ) {
                            Text("Exempt from Battery Optimization", fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun TelemetryStripItem(label: String, value: String, tint: Color) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(label, fontSize = 9.sp, fontWeight = FontWeight.Bold, color = Color(0xFF64748B), letterSpacing = 0.8.sp)
        Spacer(Modifier.height(2.dp))
        Text(value, fontSize = 12.sp, fontWeight = FontWeight.Black, color = tint, letterSpacing = 0.5.sp)
    }
}

@Composable
fun IndustrialMetricCard(
    title: String,
    value: String,
    color: Color,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    trend: String,
    modifier: Modifier = Modifier
) {
    Card(
        modifier = modifier,
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        border = BorderStroke(1.dp, Color(0xFF19253B))
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(title, style = MaterialTheme.typography.labelSmall, color = Color(0xFF64748B), fontWeight = FontWeight.Bold, letterSpacing = 0.8.sp)
                Box(
                    modifier = Modifier
                        .size(24.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .background(color.copy(alpha = 0.12f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(icon, contentDescription = null, tint = color, modifier = Modifier.size(14.dp))
                }
            }
            Spacer(Modifier.height(6.dp))
            Text(value, style = MaterialTheme.typography.headlineSmall, color = color, fontWeight = FontWeight.Black, letterSpacing = 0.5.sp)
            Spacer(Modifier.height(2.dp))
            Text(trend, style = MaterialTheme.typography.labelSmall, color = Color(0xFF94A3B8), fontSize = 10.sp)
        }
    }
}

@Composable
fun IndustrialDefenseRow(title: String, subtitle: String, active: Boolean) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, color = Color(0xFFF1F5F9))
            Text(subtitle, style = MaterialTheme.typography.labelSmall, color = Color(0xFF64748B))
        }
        Spacer(Modifier.width(10.dp))
        Box(
            modifier = Modifier
                .size(22.dp)
                .clip(CircleShape)
                .background(if (active) Color(0xFF003817) else Color(0xFF161F2E))
                .border(1.dp, if (active) Color(0xFF00E676) else Color(0xFF334155), CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                Icons.Default.Check,
                contentDescription = null,
                tint = if (active) Color(0xFF00E676) else Color(0xFF475569),
                modifier = Modifier.size(12.dp)
            )
        }
    }
}

// -----------------------------------------------------------------------------
// TAB 1: LIVE TRAFFIC / LOGS
// -----------------------------------------------------------------------------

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
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(Icons.Default.FilterList, contentDescription = null, tint = Color(0xFF334155), modifier = Modifier.size(36.dp))
                    Spacer(Modifier.height(8.dp))
                    Text("NO NETWORK ACTIVITY RECORDED", color = Color(0xFF64748B), fontWeight = FontWeight.Bold, fontSize = 12.sp, letterSpacing = 1.sp)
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

// -----------------------------------------------------------------------------
// TAB 2: RULES & AI DATABASE
// -----------------------------------------------------------------------------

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

// -----------------------------------------------------------------------------
// TAB 3: SETTINGS / ENGINE
// -----------------------------------------------------------------------------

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
    var customDnsValid by remember { mutableStateOf(true) }
    val bypassedAppsCount = remember { AdShieldPreferences.getBypassedApps(context).size }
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
                            Text("Intelligent AI Tracker Detection", fontWeight = FontWeight.Bold, color = Color(0xFFF1F5F9))
                            Spacer(Modifier.height(4.dp))
                            Text("Inspects unknown endpoints for telemetry beacon signatures in real-time, auto-quarantining zero-day ad hosts.", style = MaterialTheme.typography.bodySmall, color = Color(0xFF94A3B8))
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
                    Text("• Target Platform: Android 10+ Compatible (API 29–34+)", style = MaterialTheme.typography.bodySmall, color = Color(0xFFCBD5E1))
                    Text("• Google Play Protect: 100% Compliant (Zero PHA flags, zero remote execution)", style = MaterialTheme.typography.bodySmall, color = Color(0xFFCBD5E1))
                    Text("• Network Interception: Dual-Stack IPv4 (10.111.222.1) + IPv6 Loopback", style = MaterialTheme.typography.bodySmall, color = Color(0xFFCBD5E1))
                    Text("• Privacy Guarantee: 100% Local On-Device Filtering (Zero External Telemetry)", style = MaterialTheme.typography.bodySmall, color = Color(0xFFCBD5E1))
                }
            }
        }
    }
}

// -----------------------------------------------------------------------------
// INDUSTRIAL DIALOGS
// -----------------------------------------------------------------------------

@Composable
fun AppBypassDialog(onDismiss: () -> Unit) {
    val context = LocalContext.current
    var searchQuery by remember { mutableStateOf("") }
    var bypassedSet by remember { mutableStateOf(AdShieldPreferences.getBypassedApps(context)) }
    var isLoading by remember { mutableStateOf(true) }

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
    val urlValid = url.isBlank() || url.trim().startsWith("https://")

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
