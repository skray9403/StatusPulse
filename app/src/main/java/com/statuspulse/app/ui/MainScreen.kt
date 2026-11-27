package com.statuspulse.app.ui

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.Error
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Radar
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.statuspulse.app.data.StatusRepository
import com.statuspulse.app.model.AppSettings
import com.statuspulse.app.model.TaskState
import com.statuspulse.app.model.TaskStatus
import com.statuspulse.app.notification.StatusNotificationManager
import com.statuspulse.app.service.StatusMonitorService
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private enum class MainTab(val label: String) {
    LIVE("Live"),
    HISTORY("History"),
    SETTINGS("Settings"),
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MainScreen() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }

    val activeTasks by StatusRepository.activeTasks.collectAsStateWithLifecycle()
    val history by StatusRepository.history.collectAsStateWithLifecycle()
    val settings by StatusRepository.settings.collectAsStateWithLifecycle()
    val isServerRunning by StatusRepository.isServerRunning.collectAsStateWithLifecycle()
    val serverError by StatusRepository.serverError.collectAsStateWithLifecycle()

    var selectedTab by remember { mutableStateOf(MainTab.LIVE) }
    var hasNotifPermission by remember {
        mutableStateOf(
            Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
                ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.POST_NOTIFICATIONS,
                ) == PackageManager.PERMISSION_GRANTED
        )
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasNotifPermission = granted
        if (granted) {
            StatusMonitorService.start(context)
        }
    }

    LaunchedEffect(Unit) {
        if (!hasNotifPermission && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            permissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            StatusMonitorService.start(context)
        }
    }

    Scaffold(
        topBar = {
            CenterAlignedTopAppBar(
                title = {
                    Text(
                        text = "StatusPulse",
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
        bottomBar = {
            NavigationBar {
                NavigationBarItem(
                    selected = selectedTab == MainTab.LIVE,
                    onClick = { selectedTab = MainTab.LIVE },
                    icon = { Icon(Icons.Rounded.Radar, contentDescription = null) },
                    label = { Text(MainTab.LIVE.label) },
                )
                NavigationBarItem(
                    selected = selectedTab == MainTab.HISTORY,
                    onClick = { selectedTab = MainTab.HISTORY },
                    icon = { Icon(Icons.Rounded.History, contentDescription = null) },
                    label = { Text(MainTab.HISTORY.label) },
                )
                NavigationBarItem(
                    selected = selectedTab == MainTab.SETTINGS,
                    onClick = { selectedTab = MainTab.SETTINGS },
                    icon = { Icon(Icons.Rounded.Settings, contentDescription = null) },
                    label = { Text(MainTab.SETTINGS.label) },
                )
            }
        }
    ) { innerPadding ->
        when (selectedTab) {
            MainTab.LIVE -> LiveTab(
                modifier = Modifier.padding(innerPadding),
                isServerRunning = isServerRunning,
                serverError = serverError,
                hasNotifPermission = hasNotifPermission,
                port = settings.port,
                activeTasks = activeTasks,
                onRequestPermission = {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        permissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                    }
                },
                onToggleService = {
                    if (isServerRunning) {
                        StatusMonitorService.stop(context)
                    } else {
                        StatusMonitorService.start(context)
                    }
                },
                onSendTest = {
                    val notifManager = StatusNotificationManager(context).apply { ensureChannels() }
                    StatusRepository.upsertEvent(
                        id = "test-pulse",
                        title = "Test Task",
                        state = TaskState.RUNNING,
                        step = "Streaming live progress update…",
                        progress = 65,
                    )
                    notifManager.postTaskNotification(
                        port = settings.port,
                        activeTasks = StatusRepository.activeTasks.value,
                        recentHistory = StatusRepository.history.value,
                    )
                    scope.launch { snackbarHostState.showSnackbar("Test notification posted") }
                },
                onCopySnippet = { snippet ->
                    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                    clipboard.setPrimaryClip(ClipData.newPlainText("StatusPulse curl", snippet))
                    scope.launch { snackbarHostState.showSnackbar("Copied curl command") }
                },
                onDismissTask = { id ->
                    StatusRepository.dismissActiveTask(id)
                    StatusNotificationManager(context).cancelTaskNotification(id)
                },
            )

            MainTab.HISTORY -> HistoryTab(
                modifier = Modifier.padding(innerPadding),
                history = history,
                onClearHistory = { StatusRepository.clearHistory() },
            )

            MainTab.SETTINGS -> SettingsTab(
                modifier = Modifier.padding(innerPadding),
                settings = settings,
                onApplyPort = { newPort ->
                    StatusRepository.updateSettings { it.copy(port = newPort) }
                    if (isServerRunning) {
                        StatusMonitorService.restart(context)
                    }
                    scope.launch { snackbarHostState.showSnackbar("Port updated to $newPort") }
                },
                onToggleAutoBoot = { enabled ->
                    StatusRepository.updateSettings { it.copy(autoStartOnBoot = enabled) }
                },
                onToggleAutoDismiss = { enabled ->
                    StatusRepository.updateSettings { it.copy(autoDismissCompleted = enabled) }
                },
                onOpenBatterySettings = {
                    val intent = Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
                    context.startActivity(intent)
                },
                onOpenNotificationSettings = {
                    val intent = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
                        putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                    }
                    context.startActivity(intent)
                },
            )
        }
    }
}

@Composable
private fun LiveTab(
    modifier: Modifier = Modifier,
    isServerRunning: Boolean,
    serverError: String?,
    hasNotifPermission: Boolean,
    port: Int,
    activeTasks: List<TaskStatus>,
    onRequestPermission: () -> Unit,
    onToggleService: () -> Unit,
    onSendTest: () -> Unit,
    onCopySnippet: (String) -> Unit,
    onDismissTask: (String) -> Unit,
) {
    val curlSnippet = """curl -s -X POST http://127.0.0.1:$port/event -H "Content-Type: application/json" -d '{"id":"build","title":"Gradle Build","status":"running","step":"Compiling...","progress":45}'"""

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (!hasNotifPermission) {
            item {
                Card(
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.errorContainer
                    )
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = "Notification permission required",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.weight(1f),
                        )
                        Spacer(Modifier.width(8.dp))
                        Button(onClick = onRequestPermission) {
                            Text("Allow")
                        }
                    }
                }
            }
        }

        item {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = if (isServerRunning) "Listener Running" else "Listener Stopped",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Text(
                                text = serverError ?: "http://127.0.0.1:$port/event",
                                style = MaterialTheme.typography.bodySmall,
                                color = if (serverError != null) {
                                    MaterialTheme.colorScheme.error
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                            )
                        }
                        FilledTonalButton(onClick = onToggleService) {
                            Icon(
                                imageVector = if (isServerRunning) Icons.Rounded.Stop else Icons.Rounded.PlayArrow,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(if (isServerRunning) "Stop" else "Start")
                        }
                    }

                    Spacer(Modifier.height(12.dp))

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = onSendTest) {
                            Icon(Icons.Rounded.NotificationsActive, null, Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Test Notification")
                        }
                        OutlinedButton(onClick = { onCopySnippet(curlSnippet) }) {
                            Icon(Icons.Rounded.ContentCopy, null, Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Copy curl")
                        }
                    }
                }
            }
        }

        item {
            Card(
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surfaceVariant
                ),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.padding(12.dp)) {
                    Text(
                        text = "Quick CLI Example",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = curlSnippet,
                        style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                    )
                }
            }
        }

        item {
            Text(
                text = "Active Tasks (${activeTasks.size})",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(top = 4.dp),
            )
        }

        if (activeTasks.isEmpty()) {
            item {
                Card(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = "No active tasks. Send a POST /event request or tap Test Notification.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(16.dp),
                    )
                }
            }
        } else {
            items(activeTasks, key = { it.id }) { task ->
                ActiveTaskCard(task = task, onDismiss = { onDismissTask(task.id) })
            }
        }
    }
}

@Composable
private fun ActiveTaskCard(task: TaskStatus, onDismiss: () -> Unit) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = task.title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Rounded.Close, contentDescription = "Dismiss")
                }
            }
            if (task.step.isNotBlank()) {
                Text(
                    text = task.step,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(8.dp))
            }
            if (task.progress != null) {
                LinearProgressIndicator(
                    progress = { task.progress / 100f },
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "${task.progress}%",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            }
        }
    }
}

@Composable
private fun HistoryTab(
    modifier: Modifier = Modifier,
    history: List<TaskStatus>,
    onClearHistory: () -> Unit,
) {
    val formatter = remember { SimpleDateFormat("HH:mm:ss", Locale.getDefault()) }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "Recent History (${history.size})",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                )
                if (history.isNotEmpty()) {
                    OutlinedButton(onClick = onClearHistory) {
                        Icon(Icons.Rounded.DeleteSweep, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Clear")
                    }
                }
            }
        }

        if (history.isEmpty()) {
            item {
                Card(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = "Completed and failed tasks will appear here.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(16.dp),
                    )
                }
            }
        } else {
            items(history, key = { "${it.id}-${it.updatedAtMillis}" }) { item ->
                Card(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = if (item.state == TaskState.SUCCESS) {
                                Icons.Rounded.CheckCircle
                            } else {
                                Icons.Rounded.Error
                            },
                            contentDescription = null,
                            tint = if (item.state == TaskState.SUCCESS) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.error
                            },
                        )
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = item.title,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Medium,
                            )
                            if (item.step.isNotBlank()) {
                                Text(
                                    text = item.step,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                        AssistChip(
                            onClick = {},
                            label = { Text(formatter.format(Date(item.updatedAtMillis))) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SettingsTab(
    modifier: Modifier = Modifier,
    settings: AppSettings,
    onApplyPort: (Int) -> Unit,
    onToggleAutoBoot: (Boolean) -> Unit,
    onToggleAutoDismiss: (Boolean) -> Unit,
    onOpenBatterySettings: () -> Unit,
    onOpenNotificationSettings: () -> Unit,
) {
    var portText by remember(settings.port) { mutableStateOf(settings.port.toString()) }
    var parsedPort by remember(portText) { mutableIntStateOf(portText.toIntOrNull() ?: settings.port) }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text(
                        text = "Local Server Port",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Spacer(Modifier.height(8.dp))
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        OutlinedTextField(
                            value = portText,
                            onValueChange = { value ->
                                portText = value.filter { it.isDigit() }.take(5)
                                parsedPort = portText.toIntOrNull() ?: settings.port
                            },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            singleLine = true,
                            label = { Text("1024 - 65535") },
                            modifier = Modifier.weight(1f),
                        )
                        Button(
                            onClick = { onApplyPort(parsedPort.coerceIn(1024, 65535)) },
                            enabled = portText.toIntOrNull() in 1024..65535,
                        ) {
                            Text("Apply")
                        }
                    }
                }
            }
        }

        item {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Start on device boot", style = MaterialTheme.typography.bodyLarge)
                            Text(
                                "Automatically start the background listener after reboot",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Switch(checked = settings.autoStartOnBoot, onCheckedChange = onToggleAutoBoot)
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Auto-dismiss completed", style = MaterialTheme.typography.bodyLarge)
                            Text(
                                "Remove notification automatically when a task finishes",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Switch(checked = settings.autoDismissCompleted, onCheckedChange = onToggleAutoDismiss)
                    }
                }
            }
        }

        item {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Android System Permissions",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                    )
                    OutlinedButton(
                        onClick = onOpenBatterySettings,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Icon(Icons.Rounded.BatteryChargingFull, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Battery Optimization (Set Unrestricted)")
                    }
                    OutlinedButton(
                        onClick = onOpenNotificationSettings,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Icon(Icons.Rounded.NotificationsActive, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Notification Channels")
                    }
                }
            }
        }
    }
}
