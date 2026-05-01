package com.example.screensemanticscanner.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.screensemanticscanner.accessibility.ScreenAccessibilityService
import com.example.screensemanticscanner.model.ScanResult
import com.example.screensemanticscanner.overlay.FloatingBubbleService
import com.example.screensemanticscanner.scanner.ScannerCommandBus

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MainScreen() {
    val context = LocalContext.current
    var accessibilityEnabled by remember { mutableStateOf(isAccessibilityServiceEnabled(context)) }
    var overlayPermissionEnabled by remember { mutableStateOf(Settings.canDrawOverlays(context)) }

    val connected by ScannerCommandBus.accessibilityServiceConnected.collectAsStateWithLifecycle()
    val overlayRunning by ScannerCommandBus.overlayRunning.collectAsStateWithLifecycle()
    val scannerPaused by ScannerCommandBus.scannerPaused.collectAsStateWithLifecycle()
    val scanInProgress by ScannerCommandBus.scanInProgress.collectAsStateWithLifecycle()
    val currentPackage by ScannerCommandBus.currentPackageName.collectAsStateWithLifecycle()
    val lastResult by ScannerCommandBus.lastResult.collectAsStateWithLifecycle()

    fun refreshPermissions() {
        accessibilityEnabled = isAccessibilityServiceEnabled(context)
        overlayPermissionEnabled = Settings.canDrawOverlays(context)
    }

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        refreshPermissions()
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Screen Semantic Scanner") },
            )
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            StatusCard(
                accessibilityEnabled = accessibilityEnabled || connected,
                overlayPermissionEnabled = overlayPermissionEnabled,
                overlayRunning = overlayRunning,
                scannerPaused = scannerPaused,
                scanInProgress = scanInProgress,
                currentPackage = currentPackage,
            )

            if (!accessibilityEnabled && !connected) {
                WarningCard("Accessibility permission is disabled. Enable the service before scanning.")
            }
            if (!overlayPermissionEnabled) {
                WarningCard("Overlay permission is disabled. Grant it before starting the floating bubble.")
            }

            PermissionActions(
                context = context,
                overlayPermissionEnabled = overlayPermissionEnabled,
                overlayRunning = overlayRunning,
                onRefresh = { refreshPermissions() },
            )

            OverlayControls(
                context = context,
                overlayPermissionEnabled = overlayPermissionEnabled,
                overlayRunning = overlayRunning,
                scannerPaused = scannerPaused,
            )

            ResultCard(
                result = lastResult,
                onCopy = { json -> copyToClipboard(context, json) },
                onClear = { ScannerCommandBus.clearLastResult() },
            )
        }
    }
}

@Composable
private fun StatusCard(
    accessibilityEnabled: Boolean,
    overlayPermissionEnabled: Boolean,
    overlayRunning: Boolean,
    scannerPaused: Boolean,
    scanInProgress: Boolean,
    currentPackage: String?,
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text("Status", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            StatusLine("Accessibility", if (accessibilityEnabled) "Enabled" else "Disabled")
            StatusLine("Overlay permission", if (overlayPermissionEnabled) "Enabled" else "Disabled")
            StatusLine("Floating bubble", if (overlayRunning) "Running" else "Stopped")
            StatusLine("Scanner", if (scannerPaused) "Paused" else "Ready")
            StatusLine("Scan worker", if (scanInProgress) "Scanning" else "Idle")
            StatusLine("Current package", currentPackage ?: "Unknown")
        }
    }
}

@Composable
private fun StatusLine(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(0.45f),
        )
        Text(
            text = value,
            fontWeight = FontWeight.Medium,
            textAlign = TextAlign.End,
            modifier = Modifier.weight(0.55f),
        )
    }
}

@Composable
private fun WarningCard(message: String) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
    ) {
        Text(
            text = message,
            modifier = Modifier.padding(14.dp),
            color = MaterialTheme.colorScheme.onErrorContainer,
        )
    }
}

@Composable
private fun PermissionActions(
    context: Context,
    overlayPermissionEnabled: Boolean,
    overlayRunning: Boolean,
    onRefresh: () -> Unit,
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text("Permissions", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            Button(
                onClick = { context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) },
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text("Open Accessibility Settings")
            }
            OutlinedButton(
                onClick = {
                    context.startActivity(
                        Intent(
                            Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                            Uri.parse("package:${context.packageName}"),
                        ),
                    )
                },
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text("Request Overlay Permission")
            }
            Button(
                onClick = {
                    startFloatingBubble(context)
                    onRefresh()
                },
                enabled = overlayPermissionEnabled,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text("Start Floating Bubble")
            }
            OutlinedButton(
                onClick = {
                    context.stopService(Intent(context, FloatingBubbleService::class.java))
                    onRefresh()
                },
                enabled = overlayRunning,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text("Stop Floating Bubble")
            }
        }
    }
}

@Composable
private fun OverlayControls(
    context: Context,
    overlayPermissionEnabled: Boolean,
    overlayRunning: Boolean,
    scannerPaused: Boolean,
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text("Scanner controls", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("Floating overlay")
                Switch(
                    checked = overlayRunning,
                    enabled = overlayPermissionEnabled,
                    onCheckedChange = { checked ->
                        if (checked) {
                            startFloatingBubble(context)
                        } else {
                            context.stopService(Intent(context, FloatingBubbleService::class.java))
                        }
                    },
                )
            }
            Button(
                onClick = { ScannerCommandBus.setPaused(!scannerPaused) },
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(if (scannerPaused) "Resume Scanner" else "Pause Scanner")
            }
        }
    }
}

@Composable
private fun ResultCard(
    result: ScanResult?,
    onCopy: (String) -> Unit,
    onClear: () -> Unit,
) {
    val json = (result as? ScanResult.Success)?.json
    val error = (result as? ScanResult.Error)?.message
    val displayText = json ?: error?.let { "Error: $it" } ?: "No scan result yet."

    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text("Last scan result", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            SelectionContainer {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 180.dp, max = 420.dp)
                        .background(MaterialTheme.colorScheme.surfaceVariant)
                        .padding(12.dp)
                        .verticalScroll(rememberScrollState())
                        .horizontalScroll(rememberScrollState()),
                ) {
                    Text(
                        text = displayText,
                        fontFamily = FontFamily.Monospace,
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
            Button(
                onClick = { if (json != null) onCopy(json) },
                enabled = json != null,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text("Copy JSON")
            }
            OutlinedButton(
                onClick = onClear,
                enabled = result != null,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text("Clear Last Result")
            }
            Spacer(modifier = Modifier.height(2.dp))
        }
    }
}

private fun startFloatingBubble(context: Context) {
    if (Settings.canDrawOverlays(context)) {
        context.startService(Intent(context, FloatingBubbleService::class.java))
    }
}

private fun copyToClipboard(context: Context, json: String) {
    val clipboard = context.getSystemService(ClipboardManager::class.java)
    clipboard.setPrimaryClip(ClipData.newPlainText("Screen Semantic Scanner JSON", json))
}

private fun isAccessibilityServiceEnabled(context: Context): Boolean {
    val expected = ComponentName(context, ScreenAccessibilityService::class.java)
    val enabledServices = Settings.Secure.getString(
        context.contentResolver,
        Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES,
    ) ?: return false

    return enabledServices
        .split(':')
        .mapNotNull(ComponentName::unflattenFromString)
        .any { it == expected }
}
