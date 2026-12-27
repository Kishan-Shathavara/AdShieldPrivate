package com.kishan.adshield.security

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.animation.*
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kishan.adshield.browser.WebShieldActivity
import kotlinx.coroutines.delay

class QuarantineActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val targetUrl = intent.getStringExtra(EXTRA_URL) ?: "https://unknown"
        val threatType = intent.getStringExtra(EXTRA_THREAT_TYPE) ?: "Suspected Phishing"
        val details = intent.getStringExtra(EXTRA_DETAILS) ?: "Threat detected"
        val riskScore = intent.getIntExtra(EXTRA_RISK_SCORE, 90)

        setContent {
            QuarantineScreen(
                targetUrl = targetUrl,
                threatType = threatType,
                details = details,
                riskScore = riskScore,
                onReturnToSafety = { finish() },
                onOpenInSandbox = {
                    val uri = Uri.parse(targetUrl)
                    if (LinkGuardianActivity.isWebScheme(uri)) {
                        val sandboxIntent = Intent(this, WebShieldActivity::class.java).apply {
                            putExtra(WebShieldActivity.EXTRA_URL, targetUrl)
                            putExtra(WebShieldActivity.EXTRA_SANDBOX_MODE, true)
                        }
                        startActivity(sandboxIntent)
                    } else {
                        Toast.makeText(this, "Unsupported URL scheme", Toast.LENGTH_SHORT).show()
                    }
                    finish()
                },
                onBypass = {
                    proceedWithBypass(targetUrl)
                },
                onCopyUrl = {
                    val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                    clipboard.setPrimaryClip(ClipData.newPlainText("Quarantined Link", targetUrl))
                    Toast.makeText(this, "URL copied to clipboard", Toast.LENGTH_SHORT).show()
                }
            )
        }
    }

    private fun proceedWithBypass(url: String) {
        val uri = Uri.parse(url)
        if (!LinkGuardianActivity.isWebScheme(uri)) {
            finish()
            return
        }
        val browserIntent = Intent(Intent.ACTION_VIEW, uri).apply {
            addCategory(Intent.CATEGORY_BROWSABLE)
            val pm = packageManager
            val targets = pm.queryIntentActivities(this, 0)
            val realBrowser = targets.firstOrNull { it.activityInfo.packageName != packageName }
            if (realBrowser != null) {
                setClassName(realBrowser.activityInfo.packageName, realBrowser.activityInfo.name)
            }
        }
        try {
            startActivity(browserIntent)
        } catch (_: Exception) {}
        finish()
    }

    companion object {
        const val EXTRA_URL = "extra_quarantine_url"
        const val EXTRA_THREAT_TYPE = "extra_quarantine_threat_type"
        const val EXTRA_DETAILS = "extra_quarantine_details"
        const val EXTRA_RISK_SCORE = "extra_quarantine_risk_score"

        fun start(context: Context, uri: Uri, verdict: ThreatClassifier.ThreatVerdict) {
            val intent = Intent(context, QuarantineActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                putExtra(EXTRA_URL, uri.toString())
                putExtra(EXTRA_THREAT_TYPE, verdict.threatType)
                putExtra(EXTRA_DETAILS, verdict.details)
                putExtra(EXTRA_RISK_SCORE, verdict.riskScore)
            }
            context.startActivity(intent)
        }
    }
}

@Composable
fun QuarantineScreen(
    targetUrl: String,
    threatType: String,
    details: String,
    riskScore: Int,
    onReturnToSafety: () -> Unit,
    onOpenInSandbox: () -> Unit,
    onBypass: () -> Unit,
    onCopyUrl: () -> Unit
) {
    var countdown by remember { mutableIntStateOf(3) }
    var showAdvanced by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        while (countdown > 0) {
            delay(1000L)
            countdown--
        }
    }

    Scaffold(
        containerColor = Color(0xFF030712)
    ) { padding ->
        Column(
            modifier = Modifier
                .padding(padding)
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(18.dp)
        ) {
            Spacer(Modifier.height(12.dp))

            // Pulse Warning Icon Badge
            Box(
                modifier = Modifier
                    .size(72.dp)
                    .clip(CircleShape)
                    .background(Color(0xFF3B0B0B))
                    .border(2.dp, Color(0xFFFF3B30), CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    Icons.Default.Warning,
                    contentDescription = "Threat Alert",
                    tint = Color(0xFFFF453A),
                    modifier = Modifier.size(40.dp)
                )
            }

            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    "MALICIOUS LINK QUARANTINED",
                    fontWeight = FontWeight.Black,
                    fontSize = 20.sp,
                    letterSpacing = 1.2.sp,
                    color = Color(0xFFFF453A)
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    "AdShield Link Guardian intercepted a suspicious link before any browser opened.",
                    style = MaterialTheme.typography.bodySmall,
                    textAlign = TextAlign.Center,
                    color = Color(0xFF94A3B8)
                )
            }

            // Target Inspection Card
            Card(
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = Color(0xFF09101F)),
                border = BorderStroke(1.dp, Color(0xFF1B2C4B)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            "THREAT ASSESSMENT",
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 1.sp,
                            color = Color(0xFF80F0FF)
                        )
                        Surface(
                            color = Color(0xFF450D0A),
                            shape = RoundedCornerShape(6.dp),
                            border = BorderStroke(1.dp, Color(0xFFFF453A))
                        ) {
                            Text(
                                "RISK: $riskScore/100",
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Black,
                                color = Color(0xFFFF8A80),
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                            )
                        }
                    }

                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .background(Color(0xFF040814))
                            .border(1.dp, Color(0xFF14243D), RoundedCornerShape(8.dp))
                            .padding(12.dp)
                    ) {
                        Text(
                            targetUrl,
                            fontSize = 12.sp,
                            fontFamily = FontFamily.Monospace,
                            color = Color(0xFFE2E8F0),
                            maxLines = 3,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    Column {
                        Text(threatType, fontWeight = FontWeight.Bold, fontSize = 14.sp, color = Color(0xFFF1F5F9))
                        Spacer(Modifier.height(2.dp))
                        Text(details, fontSize = 12.sp, color = Color(0xFF94A3B8))
                    }
                }
            }

            // Primary Safe Action
            Button(
                onClick = onReturnToSafety,
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF00E676)),
                modifier = Modifier.fillMaxWidth().height(52.dp)
            ) {
                Icon(Icons.Default.Shield, contentDescription = null, tint = Color(0xFF01240F), modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(8.dp))
                Text(
                    "RETURN TO SAFETY (ABORT)",
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Black,
                    color = Color(0xFF01240F)
                )
            }

            // Isolated Sandbox Action
            OutlinedButton(
                onClick = onOpenInSandbox,
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, Color(0xFF00E5FF)),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = Color(0xFF00E5FF)),
                modifier = Modifier.fillMaxWidth().height(48.dp)
            ) {
                Icon(Icons.Default.Language, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("Inspect in Isolated Web Shield Sandbox", fontSize = 12.sp, fontWeight = FontWeight.Bold)
            }

            // Advanced Controls Toggle
            TextButton(onClick = { showAdvanced = !showAdvanced }) {
                Text(
                    if (showAdvanced) "Hide Advanced Options" else "Show Advanced Options",
                    fontSize = 12.sp,
                    color = Color(0xFF64748B)
                )
            }

            AnimatedVisibility(visible = showAdvanced) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = onCopyUrl,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth(),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = Color(0xFF94A3B8)),
                        border = BorderStroke(1.dp, Color(0xFF1E293B))
                    ) {
                        Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Copy Quarantined URL", fontSize = 12.sp)
                    }

                    Button(
                        onClick = onBypass,
                        enabled = countdown == 0,
                        shape = RoundedCornerShape(10.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = Color(0xFF5E1715),
                            disabledContainerColor = Color(0xFF2B1213)
                        ),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            if (countdown > 0) "Proceed Anyway (${countdown}s)" else "Proceed Anyway with Risk (Bypass)",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (countdown > 0) Color(0xFF7E4A48) else Color(0xFFFF8A80)
                        )
                    }
                }
            }
        }
    }
}
