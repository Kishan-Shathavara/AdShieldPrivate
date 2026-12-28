package com.kishan.adshield

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.kishan.adshield.accessibility.AccessibilityToggler
import com.kishan.adshield.data.AppDatabase
import com.kishan.adshield.data.BlocklistManager
import com.kishan.adshield.data.OemAdPackages
import com.kishan.adshield.data.OemLists
import com.kishan.adshield.shizuku.ShizukuManager
import com.kishan.adshield.ui.theme.AdShieldColors
import com.kishan.adshield.util.AdShieldPreferences
import com.kishan.adshield.util.SettingsBackup
import com.kishan.adshield.vpn.AdBlockVpnService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val Muted = AdShieldColors.TextMuted
private val Strong = AdShieldColors.TextPrimary
private val Accent = AdShieldColors.Cyan

@Composable
private fun ToggleRow(title: String, desc: String, checked: Boolean, onChecked: (Boolean) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, fontWeight = FontWeight.Bold, color = Strong)
            Spacer(Modifier.height(2.dp))
            Text(desc, style = MaterialTheme.typography.bodySmall, color = Muted)
        }
        Spacer(Modifier.width(12.dp))
        Switch(
            checked = checked,
            onCheckedChange = onChecked,
            colors = SwitchDefaults.colors(checkedThumbColor = AdShieldColors.OnCyan, checkedTrackColor = Accent)
        )
    }
}

@Composable
private fun Divider() {
    Spacer(Modifier.height(12.dp))
    Box(modifier = Modifier.fillMaxWidth().height(1.dp).background(AdShieldColors.Divider))
    Spacer(Modifier.height(12.dp))
}

/** Privacy controls, pause, settings backup, selectors URL and the one-time adb self-toggle hint. */
@Composable
fun PrivacyToolsCard() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val running by AdBlockVpnService.isRunningFlow.collectAsStateWithLifecycle()
    val paused by AdBlockVpnService.isPausedFlow.collectAsStateWithLifecycle()

    var strictDoh by remember { mutableStateOf(AdShieldPreferences.isStrictDohEnabled(context)) }
    var logAllowed by remember { mutableStateOf(AdShieldPreferences.isLogAllowedEnabled(context)) }
    var retention by remember { mutableIntStateOf(AdShieldPreferences.getLogRetentionDays(context)) }
    var shortsSkip by remember { mutableStateOf(AdShieldPreferences.isYtShortsSkipEnabled(context)) }
    var companionClose by remember { mutableStateOf(AdShieldPreferences.isYtCompanionCloseEnabled(context)) }
    var centerAdCloser by remember { mutableStateOf(AdShieldPreferences.isCenterAdCloserEnabled(context)) }
    var browserPopupShield by remember { mutableStateOf(AdShieldPreferences.isBrowserPopupShieldEnabled(context)) }
    var linkGuardian by remember { mutableStateOf(AdShieldPreferences.isLinkGuardianEnabled(context)) }
    var metaSkip by remember { mutableStateOf(AdShieldPreferences.isMetaSkipEnabled(context)) }
    var selectorDump by remember { mutableStateOf(AdShieldPreferences.isSelectorDumpEnabled(context)) }
    var selectorsUrl by remember { mutableStateOf(AdShieldPreferences.getSelectorsUrl(context)) }
    var selectorsValid by remember { mutableStateOf(true) }
    var status by remember { mutableStateOf<String?>(null) }
    var showBgFirewallDialog by remember { mutableStateOf(false) }
    val shizukuState by ShizukuManager.stateFlow.collectAsStateWithLifecycle()
    var canSelfToggle by remember { mutableStateOf(AccessibilityToggler.canWriteSecureSettings(context)) }
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                canSelfToggle = AccessibilityToggler.canWriteSecureSettings(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val exportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri: Uri? ->
        if (uri != null) scope.launch(Dispatchers.IO) {
            status = try {
                val json = SettingsBackup.export(context)
                context.contentResolver.openOutputStream(uri)?.use { it.write(json.toByteArray()) }
                "Settings exported."
            } catch (e: Exception) {
                "Export failed: ${e.message}"
            }
        }
    }
    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) scope.launch(Dispatchers.IO) {
            status = try {
                val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: ByteArray(0)
                if (bytes.size > 2_000_000) throw IllegalArgumentException("File too large")
                SettingsBackup.import(context, String(bytes))
            } catch (e: Exception) {
                "Import failed: ${e.message}"
            }
        }
    }

    Card(
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        border = BorderStroke(1.dp, Color(0xFF19253B)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(18.dp)) {
            Text("Privacy, Pause & Backup", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = Strong)
            Spacer(Modifier.height(10.dp))

            // Pause
            if (running) {
                OutlinedButton(
                    onClick = {
                        val i = Intent(context, AdBlockVpnService::class.java).apply {
                            action = if (paused) AdBlockVpnService.ACTION_RESUME else AdBlockVpnService.ACTION_PAUSE
                            putExtra(AdBlockVpnService.EXTRA_PAUSE_MINUTES, AdBlockVpnService.DEFAULT_PAUSE_MINUTES)
                        }
                        context.startService(i)
                    },
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = Accent),
                    border = BorderStroke(1.dp, Color(0xFF1E3250))
                ) {
                    Text(if (paused) "Resume blocking now" else "Pause blocking for ${AdBlockVpnService.DEFAULT_PAUSE_MINUTES} min", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }
                Divider()
            }

            Text("Ad skipper & protection extras", fontWeight = FontWeight.Bold, color = Strong)
            Spacer(Modifier.height(8.dp))
            ToggleRow(
                "Auto-dismiss center-screen & interstitial ads (opt-in)",
                "Automatically detects and dismisses full-screen interstitial and center-screen ad dialogs across apps and games once their skip or close timer expires. Warning: expands accessibility scope beyond media apps (system and bypassed apps remain excluded).",
                centerAdCloser
            ) { centerAdCloser = it; AdShieldPreferences.setCenterAdCloserEnabled(context, it) }
            Spacer(Modifier.height(10.dp))
            ToggleRow(
                "Browser pop-up & redirect shield",
                "Blocks intrusive mobile pop-under networks, clickjacking redirects, and ad tabs across web browsers at the DNS and script filter level.",
                browserPopupShield
            ) { browserPopupShield = it; AdShieldPreferences.setBrowserPopupShieldEnabled(context, it) }

            if (browserPopupShield) {
                Spacer(Modifier.height(4.dp))
                OutlinedButton(
                    onClick = {
                        val intent = Intent(context, com.kishan.adshield.browser.WebShieldActivity::class.java)
                        context.startActivity(intent)
                    },
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = Color(0xFF00E5FF)),
                    border = BorderStroke(1.dp, Color(0xFF1E3250))
                ) {
                    Text("Launch Web Shield Sandbox & Pop-up Tester", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }
            }
            Spacer(Modifier.height(10.dp))
            ToggleRow(
                "Link Guardian & Phishing Shield",
                "Intercepts link clicks system-wide from any app (SMS, WhatsApp, emails) to detect and quarantine phishing, typosquatting, and malware links before opening.",
                linkGuardian
            ) { linkGuardian = it; AdShieldPreferences.setLinkGuardianEnabled(context, it) }

            if (linkGuardian) {
                Spacer(Modifier.height(4.dp))
                OutlinedButton(
                    onClick = {
                        try {
                            val roleManager = context.getSystemService(android.app.role.RoleManager::class.java)
                            if (roleManager?.isRoleAvailable(android.app.role.RoleManager.ROLE_BROWSER) == true) {
                                val intent = roleManager.createRequestRoleIntent(android.app.role.RoleManager.ROLE_BROWSER)
                                context.startActivity(intent)
                            } else {
                                context.startActivity(Intent(Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS))
                            }
                        } catch (_: Exception) {
                            try { context.startActivity(Intent(Settings.ACTION_SETTINGS)) } catch (_: Exception) {}
                        }
                    },
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = Color(0xFF00E676)),
                    border = BorderStroke(1.dp, Color(0xFF1B432E))
                ) {
                    Text("Set AdShield as Default Link Interceptor", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }
            }
            Spacer(Modifier.height(10.dp))
            ToggleRow(
                "Auto-swipe Shorts ads",
                "Swipes to the next Short when a sponsored Short is on screen (limited to 8 swipes per minute as a safety valve).",
                shortsSkip
            ) { shortsSkip = it; AdShieldPreferences.setYtShortsSkipEnabled(context, it) }
            Spacer(Modifier.height(10.dp))
            ToggleRow(
                "Close companion ad banners",
                "Dismisses the banner / shopping card shown under the video player when it has a close button.",
                companionClose
            ) { companionClose = it; AdShieldPreferences.setYtCompanionCloseEnabled(context, it) }
            Spacer(Modifier.height(10.dp))
            ToggleRow(
                "Skip Facebook & Instagram sponsored posts (experimental)",
                "Scrolls past a post/Reel marked \"Sponsored\". Extends the accessibility service to the Facebook, Facebook Lite and Instagram apps (it can see what is on their screens, including messages, but stores and sends nothing). Scrolling only - it never taps. Meta's terms restrict automation, so use at your own risk. Stories ads are not handled.",
                metaSkip
            ) { metaSkip = it; AdShieldPreferences.setMetaSkipEnabled(context, it) }
            Spacer(Modifier.height(10.dp))
            ToggleRow(
                "Selector discovery (diagnostic)",
                "Logs visible view ids to logcat (adb logcat -s AdShieldDump) so you can fix selectors.json after a YouTube/Facebook/Instagram update. YouTube output includes on-screen text; Facebook/Instagram output is limited to ids and \"Sponsored\" labels. Leave off normally.",
                selectorDump
            ) { selectorDump = it; AdShieldPreferences.setSelectorDumpEnabled(context, it) }
            Divider()

            ToggleRow(
                "Strict DoH",
                "Never fall back to plaintext DNS if the encrypted lookup fails (blocks downgrade attacks; DNS may fail on networks that block DoH).",
                strictDoh
            ) { strictDoh = it; AdShieldPreferences.setStrictDohEnabled(context, it) }
            Divider()

            ToggleRow(
                "Log allowed queries",
                "Off = only blocked queries are written to the on-device log (smaller database, less browsing history stored).",
                logAllowed
            ) { logAllowed = it; AdShieldPreferences.setLogAllowedEnabled(context, it) }
            Spacer(Modifier.height(8.dp))
            Text("Keep logs for", style = MaterialTheme.typography.bodySmall, color = Muted)
            Spacer(Modifier.height(4.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(1, 7, 30).forEach { d ->
                    FilterChip(
                        selected = retention == d,
                        onClick = { retention = d; AdShieldPreferences.setLogRetentionDays(context, d) },
                        label = { Text(if (d == 1) "1 day" else "$d days") }
                    )
                }
            }
            Divider()

            // Backup
            Text("Settings backup", fontWeight = FontWeight.Bold, color = Strong)
            Text("Cloud backup is disabled for privacy. Export your rules, feeds and settings to a file instead.", style = MaterialTheme.typography.bodySmall, color = Muted)
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    onClick = { exportLauncher.launch("adshield-settings.json") },
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.weight(1f)
                ) { Text("Export", fontSize = 12.sp) }
                OutlinedButton(
                    onClick = { importLauncher.launch(arrayOf("application/json", "text/plain", "application/octet-stream")) },
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.weight(1f)
                ) { Text("Import", fontSize = 12.sp) }
            }
            status?.let {
                Spacer(Modifier.height(6.dp))
                Text(it, style = MaterialTheme.typography.bodySmall, color = Accent)
            }
            Divider()

            // Selectors URL
            Text("Skipper selectors URL (optional)", fontWeight = FontWeight.Bold, color = Strong)
            Text("An https:// link to a selectors.json lets you fix YouTube/Spotify UI changes without rebuilding the APK. It can only change what is matched inside YouTube, YouTube Music, Spotify, Twitch and SoundCloud.", style = MaterialTheme.typography.bodySmall, color = Muted)
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                value = selectorsUrl,
                onValueChange = {
                    selectorsUrl = it
                    selectorsValid = AdShieldPreferences.setSelectorsUrl(context, it)
                },
                label = { Text("https://…/selectors.json") },
                isError = !selectorsValid,
                supportingText = { if (!selectorsValid) Text("Must start with https://") },
                singleLine = true,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth()
            )
            Divider()

            // Self toggle
            Text("One-tap Ad Skipper switch", fontWeight = FontWeight.Bold, color = Strong)
            Text(
                if (canSelfToggle) "Enabled: use the 'Ad Skipper' Quick Settings tile to turn the accessibility service on/off instantly (e.g. off for banking apps)."
                else "Run this once from a computer (USB debugging on) to allow the 'Ad Skipper' Quick Settings tile and the notification to switch the accessibility service on/off for you:",
                style = MaterialTheme.typography.bodySmall, color = Muted
            )
            if (!canSelfToggle) {
                if (shizukuState == ShizukuManager.State.READY) {
                    Spacer(Modifier.height(8.dp))
                    OutlinedButton(
                        onClick = {
                            scope.launch {
                                val ok = ShizukuManager.grantWriteSecureSettings(context)
                                canSelfToggle = AccessibilityToggler.canWriteSecureSettings(context)
                                status = if (ok && canSelfToggle) {
                                    "WRITE_SECURE_SETTINGS granted via Shizuku!"
                                } else {
                                    "Could not grant permission via Shizuku."
                                }
                            }
                        },
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth(),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = AdShieldColors.Emerald),
                        border = BorderStroke(1.dp, Color(0xFF1B432E))
                    ) {
                        Text("Grant automatically via Shizuku", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                    Spacer(Modifier.height(6.dp))
                }
                Spacer(Modifier.height(6.dp))
                Text(AccessibilityToggler.ADB_COMMAND, fontFamily = FontFamily.Monospace, fontSize = 11.sp, color = Color(0xFF80F0FF),
                    modifier = Modifier.clickable {
                        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                        cm.setPrimaryClip(ClipData.newPlainText("adb", AccessibilityToggler.ADB_COMMAND))
                        status = "Command copied."
                    })
                Text("(tap the command to copy it)", style = MaterialTheme.typography.bodySmall, color = Muted)
            }

            if (shizukuState == ShizukuManager.State.READY) {
                Divider()
                Text("Per-app Background Firewall (Shizuku)", fontWeight = FontWeight.Bold, color = Strong)
                Spacer(Modifier.height(4.dp))
                Text(
                    "Restrict noisy tracker apps from running in the background (reversible RUN_ANY_IN_BACKGROUND appops toggle).",
                    style = MaterialTheme.typography.bodySmall,
                    color = Muted
                )
                Spacer(Modifier.height(8.dp))
                OutlinedButton(
                    onClick = { showBgFirewallDialog = true },
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = Accent),
                    border = BorderStroke(1.dp, Color(0xFF1E3250))
                ) {
                    Text("Manage Background Restrictions", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }
            }
        }
    }

    if (showBgFirewallDialog) {
        BackgroundFirewallDialog(onDismiss = { showBgFirewallDialog = false })
    }
}

/** Shown while the VPN runs and Android's Private DNS is set to a fixed hostname: that setting bypasses AdShield's DNS filter. */
@Composable
fun PrivateDnsWarning(isVpnRunning: Boolean, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val shizukuState by ShizukuManager.stateFlow.collectAsStateWithLifecycle()
    var dismissed by remember { mutableStateOf(false) }
    var fixed by remember { mutableStateOf(false) }
    val mode = remember(isVpnRunning, fixed) {
        try { Settings.Global.getString(context.contentResolver, "private_dns_mode") } catch (_: Exception) { null }
    }
    if (isVpnRunning && mode == "hostname" && !dismissed) {
        Surface(
            color = Color(0xFF3B1A0A),
            shape = RoundedCornerShape(12.dp),
            border = BorderStroke(1.dp, Color(0xFFFF8A3D)),
            modifier = modifier.padding(12.dp).fillMaxWidth().clickable { dismissed = true }
        ) {
            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    "Private DNS is set to a fixed provider, so Android sends DNS around AdShield and ads are NOT filtered. " +
                        "Set Settings → Network → Private DNS to Off or Automatic. (Tap to dismiss)",
                    color = Color(0xFFFFD2B0), fontSize = 12.sp
                )
                if (shizukuState == ShizukuManager.State.READY) {
                    OutlinedButton(
                        onClick = {
                            scope.launch {
                                if (ShizukuManager.setPrivateDnsMode(context, "opportunistic")) {
                                    fixed = true
                                }
                            }
                        },
                        shape = RoundedCornerShape(8.dp),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = AdShieldColors.Emerald),
                        border = BorderStroke(1.dp, AdShieldColors.Emerald)
                    ) {
                        Text("Fix via Shizuku (Set Automatic)", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}

/**
 * Optional phone-maker ad/telemetry feeds. Detects the brand, shows only the matching list by default and
 * NEVER enables anything on its own. Switching on adds the feed and downloads it immediately.
 */
@Composable
fun OemAdsCard() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val sources by AppDatabase.getInstance(context).dao().getAllSources()
        .collectAsStateWithLifecycle(initialValue = emptyList())
    val detected = remember { OemLists.detect(Build.MANUFACTURER, Build.BRAND) }
    val noList = remember { OemLists.hasNoDedicatedList(Build.MANUFACTURER, Build.BRAND) }
    var showAll by remember { mutableStateOf(false) }
    val presets = if (showAll || detected == null) OemLists.ALL else listOf(detected)

    Card(
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        border = BorderStroke(1.dp, Color(0xFF19253B)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(18.dp)) {
            Text("Phone-maker ads & telemetry", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = Strong)
            Spacer(Modifier.height(6.dp))
            Text(
                "Detected: ${Build.MANUFACTURER.replaceFirstChar { it.uppercase() }} (${Build.BRAND}). " + when {
                    detected != null -> "A dedicated list is available - it is OFF until you switch it on."
                    noList -> "No dedicated list exists for this brand; the built-in list and the generic feeds already cover what is known."
                    else -> "No dedicated list for this brand (stock Android/Pixel phones have no maker ad system). Other brands' lists are below if you want them."
                },
                style = MaterialTheme.typography.bodySmall, color = Muted
            )
            Spacer(Modifier.height(4.dp))
            Text(
                "These lists block ad and telemetry servers used by system apps. They cannot remove ads drawn by the system UI itself " +
                    "(lock screen, folders, notification-shade promos) - turn off \"personalized ads / recommendations\" in your phone's own settings for those.",
                style = MaterialTheme.typography.bodySmall, color = Muted
            )

            for (p in presets) {
                Divider()
                val on = sources.any { it.url == p.url && it.isEnabled }
                ToggleRow(
                    "${p.label} - about ${p.approxDomains} domains",
                    p.note,
                    on
                ) { enable -> scope.launch { BlocklistManager.setPresetEnabled(context, p.url, p.label, enable) } }
            }

            if (detected != null) {
                Spacer(Modifier.height(8.dp))
                TextButton(onClick = { showAll = !showAll }) {
                    Text(if (showAll) "Show only my phone's list" else "Show all phone-maker lists", fontSize = 12.sp, color = Accent)
                }
            }

            // Optional Shizuku feature: disable/re-enable installed OEM ad/telemetry system apps directly
            val shizukuState by ShizukuManager.stateFlow.collectAsStateWithLifecycle()
            if (shizukuState == ShizukuManager.State.READY) {
                val installedOemApps = remember {
                    OemAdPackages.forDevice(Build.MANUFACTURER, Build.BRAND).filter { oem ->
                        try {
                            context.packageManager.getPackageInfo(oem.packageName, 0)
                            true
                        } catch (_: Exception) {
                            false
                        }
                    }
                }
                if (installedOemApps.isNotEmpty()) {
                    var disabledMap by remember { mutableStateOf<Map<String, Boolean>>(emptyMap()) }
                    var oemStatus by remember { mutableStateOf<String?>(null) }
                    LaunchedEffect(installedOemApps) {
                        val map = mutableMapOf<String, Boolean>()
                        for (app in installedOemApps) {
                            map[app.packageName] = ShizukuManager.isPackageDisabled(context, app.packageName)
                        }
                        disabledMap = map
                    }
                    Divider()
                    Text("System ad packages (via Shizuku)", fontWeight = FontWeight.Bold, color = Strong)
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "Reversibly disables manufacturer ad/telemetry apps using pm disable-user (no PC needed).",
                        style = MaterialTheme.typography.bodySmall,
                        color = Muted
                    )
                    installedOemApps.forEach { oem ->
                        Spacer(Modifier.height(8.dp))
                        val isDisabled = disabledMap[oem.packageName] == true
                        ToggleRow(
                            "${oem.label} (${if (isDisabled) "Disabled" else "Enabled"})",
                            "${oem.packageName} — ${oem.note}",
                            isDisabled
                        ) { shouldDisable ->
                            scope.launch {
                                val ok = ShizukuManager.setPackageEnabled(context, oem.packageName, !shouldDisable)
                                if (ok) {
                                    disabledMap = disabledMap + (oem.packageName to shouldDisable)
                                    oemStatus = "${oem.label} ${if (shouldDisable) "disabled" else "re-enabled"}."
                                } else {
                                    oemStatus = "Failed to change ${oem.label}."
                                }
                            }
                        }
                    }
                    oemStatus?.let {
                        Spacer(Modifier.height(6.dp))
                        Text(it, style = MaterialTheme.typography.bodySmall, color = Accent)
                    }
                }
            }
        }
    }
}
