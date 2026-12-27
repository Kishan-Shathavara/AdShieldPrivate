package com.kishan.adshield.browser

import android.net.Uri
import android.os.Bundle
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.lifecycle.lifecycleScope
import com.kishan.adshield.data.BlocklistManager
import com.kishan.adshield.security.LinkGuardianActivity
import kotlinx.coroutines.launch
import androidx.compose.animation.*
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import kotlinx.coroutines.delay

class WebShieldActivity : ComponentActivity(), TabManager.TabListener {

    private lateinit var tabManager: TabManager
    private var activeTabState by mutableStateOf<TabManager.TabItem?>(null)
    private var tabCountState by mutableIntStateOf(1)
    private var progressState by mutableIntStateOf(0)
    private var currentUrlState by mutableStateOf("")
    private var statusNotification by mutableStateOf<String?>(null)
    private var isSandboxMode = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        isSandboxMode = intent.getBooleanExtra(EXTRA_SANDBOX_MODE, false)
        tabManager = TabManager(this, this, sandboxMode = isSandboxMode)

        lifecycleScope.launch {
            if (!BlocklistManager.isInitialized()) BlocklistManager.initialize(applicationContext)
        }

        val rawUrl = intent.getStringExtra(EXTRA_URL)
        val defaultUrl = if (rawUrl != null && LinkGuardianActivity.isWebScheme(Uri.parse(rawUrl))) {
            rawUrl
        } else {
            "https://example.com"
        }
        currentUrlState = defaultUrl
        // createInitialTab triggers onTabCreated -> wireClients before loadUrl() runs.
        val initialTab = tabManager.createInitialTab(defaultUrl)

        setContent {
            WebShieldScreen(
                activeTab = activeTabState ?: initialTab,
                currentUrl = currentUrlState,
                isSandboxMode = isSandboxMode,
                tabCount = tabCountState,
                progress = progressState,
                notification = statusNotification,
                onDismissNotification = { statusNotification = null },
                onNavigate = { url ->
                    val trimmed = url.trim()
                    val finalUrl = if (!trimmed.startsWith("http://", true) && !trimmed.startsWith("https://", true)) {
                        "https://$trimmed"
                    } else trimmed
                    if (LinkGuardianActivity.isWebScheme(Uri.parse(finalUrl))) {
                        currentUrlState = finalUrl
                        activeTabState?.webView?.loadUrl(finalUrl)
                    } else {
                        statusNotification = "Invalid URL"
                    }
                },
                onBack = { if (activeTabState?.webView?.canGoBack() == true) activeTabState?.webView?.goBack() },
                onForward = { if (activeTabState?.webView?.canGoForward() == true) activeTabState?.webView?.goForward() },
                onReload = { activeTabState?.webView?.reload() },
                onClose = { finish() },
                onTestPopup = { simulatePopupAd() },
                onTestCleanTab = { simulateCleanTab() }
            )
        }
    }

    private fun wireClients(tab: TabManager.TabItem) {
        tab.webView.webChromeClient = ShieldWebChromeClient(
            context = this,
            currentTabId = tab.id,
            tabManager = tabManager,
            onProgressChanged = { p -> progressState = p }
        )
        tab.webView.webViewClient = ShieldWebViewClient(
            context = this,
            tabId = tab.id,
            tabManager = tabManager,
            isProvisionalProvider = { tabManager.isTabProvisional(tab.id) },
            onSameWindowRedirectBlocked = { domain, reason ->
                statusNotification = "Blocked same-window redirect to $domain ($reason)"
            },
            onUrlChanged = { url ->
                currentUrlState = url
            }
        )
    }

    private fun simulatePopupAd() {
        if (isSandboxMode) {
            statusNotification = "JavaScript is disabled in strict sandbox mode"
            return
        }
        // Injects JavaScript window.open() to a known pop-up ad network (e.g. admaven.com)
        activeTabState?.webView?.evaluateJavascript(
            "window.open('https://admaven.com/test-ad-redirect', '_blank');",
            null
        )
    }

    private fun simulateCleanTab() {
        if (isSandboxMode) {
            statusNotification = "JavaScript is disabled in strict sandbox mode"
            return
        }
        activeTabState?.webView?.evaluateJavascript(
            "window.open('https://wikipedia.org', '_blank');",
            null
        )
    }

    override fun onTabCreated(tab: TabManager.TabItem) {
        wireClients(tab)
        tabCountState = tabManager.tabCount
    }

    override fun onTabPromoted(tab: TabManager.TabItem) {
        activeTabState = tab
        tabCountState = tabManager.tabCount
    }

    override fun onTabClosed(tabId: String, reason: String, blockedUrl: String?) {
        tabCountState = tabManager.tabCount
        statusNotification = reason
    }

    override fun onActiveTabChanged(activeTab: TabManager.TabItem?) {
        activeTabState = activeTab
        activeTab?.webView?.url?.let { if (it.isNotBlank()) currentUrlState = it }
    }

    override fun onDestroy() {
        tabManager.destroyAll()
        super.onDestroy()
    }

    companion object {
        const val EXTRA_URL = "extra_target_url"
        const val EXTRA_SANDBOX_MODE = "extra_sandbox_mode"
    }
}

@Composable
fun WebShieldScreen(
    activeTab: TabManager.TabItem,
    currentUrl: String,
    isSandboxMode: Boolean,
    tabCount: Int,
    progress: Int,
    notification: String?,
    onDismissNotification: () -> Unit,
    onNavigate: (String) -> Unit,
    onBack: () -> Unit,
    onForward: () -> Unit,
    onReload: () -> Unit,
    onClose: () -> Unit,
    onTestPopup: () -> Unit,
    onTestCleanTab: () -> Unit
) {
    var urlInput by remember(currentUrl) { mutableStateOf(currentUrl) }
    val isHttps = currentUrl.startsWith("https://", ignoreCase = true)
    val focusManager = LocalFocusManager.current

    LaunchedEffect(notification) {
        if (notification != null) {
            delay(4000L)
            onDismissNotification()
        }
    }

    Scaffold(
        containerColor = Color(0xFF030712),
        topBar = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color(0xFF070E20))
                    .statusBarsPadding()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = onClose, modifier = Modifier.size(36.dp)) {
                        Icon(Icons.Default.Close, contentDescription = "Close", tint = Color(0xFF94A3B8))
                    }

                    OutlinedTextField(
                        value = urlInput,
                        onValueChange = { urlInput = it },
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp),
                        singleLine = true,
                        shape = RoundedCornerShape(24.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = Color(0xFF00E5FF),
                            unfocusedBorderColor = Color(0xFF1B3252),
                            focusedContainerColor = Color(0xFF040814),
                            unfocusedContainerColor = Color(0xFF040814),
                            focusedTextColor = Color(0xFFF1F5F9),
                            unfocusedTextColor = Color(0xFFCBD5E1)
                        ),
                        leadingIcon = {
                            Icon(
                                if (isHttps) Icons.Default.Lock else Icons.Default.LockOpen,
                                contentDescription = if (isHttps) "HTTPS" else "Insecure HTTP",
                                tint = when {
                                    isSandboxMode -> Color(0xFFFFB74D)
                                    isHttps -> Color(0xFF00E676)
                                    else -> Color(0xFFFF5252)
                                },
                                modifier = Modifier.size(16.dp)
                            )
                        },
                        trailingIcon = {
                            IconButton(onClick = {
                                focusManager.clearFocus()
                                onNavigate(urlInput)
                            }) {
                                Icon(Icons.AutoMirrored.Filled.ArrowForward, contentDescription = "Go", tint = Color(0xFF00E5FF), modifier = Modifier.size(18.dp))
                            }
                        },
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go),
                        keyboardActions = KeyboardActions(onGo = {
                            focusManager.clearFocus()
                            onNavigate(urlInput)
                        })
                    )

                    Spacer(Modifier.width(6.dp))

                    // Tab Count Chip
                    Surface(
                        color = Color(0xFF0B1C38),
                        shape = RoundedCornerShape(8.dp),
                        border = BorderStroke(1.dp, Color(0xFF00E5FF))
                    ) {
                        Text(
                            "$tabCount",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color(0xFF80F0FF),
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }
                }

                // Controls row
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        IconButton(onClick = onBack, modifier = Modifier.size(32.dp)) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = Color(0xFF94A3B8), modifier = Modifier.size(18.dp))
                        }
                        IconButton(onClick = onForward, modifier = Modifier.size(32.dp)) {
                            Icon(Icons.AutoMirrored.Filled.ArrowForward, contentDescription = "Forward", tint = Color(0xFF94A3B8), modifier = Modifier.size(18.dp))
                        }
                        IconButton(onClick = onReload, modifier = Modifier.size(32.dp)) {
                            Icon(Icons.Default.Refresh, contentDescription = "Reload", tint = Color(0xFF94A3B8), modifier = Modifier.size(18.dp))
                        }
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Button(
                            onClick = onTestPopup,
                            shape = RoundedCornerShape(6.dp),
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF3F1010))
                        ) {
                            Text("Test Ad Pop-up", fontSize = 10.sp, color = Color(0xFFFF8A80), fontWeight = FontWeight.Bold)
                        }
                        Button(
                            onClick = onTestCleanTab,
                            shape = RoundedCornerShape(6.dp),
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF082638))
                        ) {
                            Text("Test Clean Tab", fontSize = 10.sp, color = Color(0xFF80F0FF), fontWeight = FontWeight.Bold)
                        }
                    }
                }

                if (progress in 1..99) {
                    LinearProgressIndicator(
                        progress = { progress / 100f },
                        modifier = Modifier.fillMaxWidth().height(2.dp),
                        color = Color(0xFF00E5FF),
                        trackColor = Color.Transparent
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
            AndroidView(
                modifier = Modifier.fillMaxSize(),
                factory = {
                    FrameLayout(it).apply {
                        layoutParams = ViewGroup.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.MATCH_PARENT
                        )
                    }
                },
                update = { container ->
                    val webView = activeTab.webView
                    if (webView.parent != container) {
                        (webView.parent as? ViewGroup)?.removeView(webView)
                        container.removeAllViews()
                        container.addView(
                            webView,
                            ViewGroup.LayoutParams(
                                ViewGroup.LayoutParams.MATCH_PARENT,
                                ViewGroup.LayoutParams.MATCH_PARENT
                            )
                        )
                    }
                }
            )

            // Floating Pop-up Shield HUD / Notification Pill
            AnimatedVisibility(
                visible = notification != null,
                enter = fadeIn() + slideInVertically { it / 2 },
                exit = fadeOut() + slideOutVertically { it / 2 },
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(16.dp)
            ) {
                notification?.let { msg ->
                    Surface(
                        color = Color(0xFF0B1426),
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.dp, Color(0xFF00E5FF).copy(alpha = 0.8f)),
                        shadowElevation = 8.dp
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(24.dp)
                                    .clip(CircleShape)
                                    .background(Color(0xFF00E676)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    Icons.Default.Shield,
                                    contentDescription = null,
                                    tint = Color(0xFF030712),
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                            Text(
                                msg,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = Color(0xFFF1F5F9),
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false)
                            )
                            IconButton(
                                onClick = onDismissNotification,
                                modifier = Modifier.size(20.dp)
                            ) {
                                Icon(
                                    Icons.Default.Close,
                                    contentDescription = "Dismiss",
                                    tint = Color(0xFF94A3B8),
                                    modifier = Modifier.size(14.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
