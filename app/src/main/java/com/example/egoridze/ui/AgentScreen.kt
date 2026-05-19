package com.example.egoridze.ui

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.egoridze.agent.debug.DebugLogEntry
import com.example.egoridze.agent.debug.DebugLogLevel
import com.example.egoridze.agent.media.ActiveMediaSessionNotificationListener
import com.example.egoridze.agent.model.AgentPhase
import com.example.egoridze.agent.model.LaunchableApp
import com.example.egoridze.agent.service.VoiceAgentService

@Composable
fun AgentScreen(
    viewModel: AgentViewModel,
) {
    val uiState by viewModel.uiState.collectAsState()
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    var lifecycleTick by remember { mutableIntStateOf(0) }
    var aliasText by rememberSaveable { mutableStateOf("") }
    var selectedAliasPackage by rememberSaveable { mutableStateOf("") }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                lifecycleTick++
                viewModel.refreshInstalledApps()
                viewModel.refreshModelState()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    LaunchedEffect(uiState.launcherApps, uiState.settings.preferredMusicPackage) {
        if (selectedAliasPackage.isBlank()) {
            selectedAliasPackage = uiState.settings.preferredMusicPackage
                ?: uiState.launcherApps.firstOrNull()?.packageName
                .orEmpty()
        }
    }

    val hasAudioPermission = remember(lifecycleTick) {
        ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.RECORD_AUDIO,
        ) == PackageManager.PERMISSION_GRANTED
    }
    val hasPostNotificationsPermission = remember(lifecycleTick) {
        ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.POST_NOTIFICATIONS,
        ) == PackageManager.PERMISSION_GRANTED
    }
    val hasNotificationAccess = remember(lifecycleTick) {
        ActiveMediaSessionNotificationListener.isEnabled(context)
    }

    val recordAudioPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { lifecycleTick++ }
    val postNotificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { lifecycleTick++ }
    val whisperModelImportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        uri?.let(viewModel::importWhisperModel)
    }
    val wakeWordModelImportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        uri?.let(viewModel::importWakeWordModel)
    }

    val canStartAgent = hasAudioPermission &&
        uiState.agentState.wakeWordModelInstalled &&
        uiState.agentState.whisperModelInstalled

    val launcherAppLabels = uiState.launcherApps.associateBy { it.packageName }

    Scaffold(
        modifier = Modifier.fillMaxSize(),
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            item {
                Spacer(Modifier.height(8.dp))
                Text(
                    text = "Egoridze Voice Agent",
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    text = "Wake word, whisper.cpp, media control и голосовые действия прямо на Android.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            item {
                StatusCard(
                    phase = uiState.agentState.phase,
                    isRunning = uiState.agentState.isServiceRunning,
                    canStart = canStartAgent,
                    onStart = {
                        ContextCompat.startForegroundService(
                            context,
                            VoiceAgentService.startIntent(context),
                        )
                    },
                    onStop = {
                        context.startService(VoiceAgentService.stopIntent(context))
                    },
                )
            }

            item {
                PermissionsCard(
                    hasAudioPermission = hasAudioPermission,
                    hasPostNotificationsPermission = hasPostNotificationsPermission,
                    hasNotificationAccess = hasNotificationAccess,
                    onRequestAudio = {
                        recordAudioPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                    },
                    onRequestNotifications = {
                        postNotificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                    },
                    onOpenNotificationAccess = {
                        context.startActivity(
                            Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS).apply {
                                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            },
                        )
                    },
                )
            }

            item {
                ModelsCard(
                    wakeFrontendReady = uiState.agentState.wakeWordFrontendInstalled,
                    wakeWordReady = uiState.agentState.wakeWordModelInstalled,
                    wakeWordModelName = uiState.agentState.wakeWordModelName,
                    wakeWordModelSource = uiState.agentState.wakeWordModelSource,
                    whisperReady = uiState.agentState.whisperModelInstalled,
                    whisperModelName = uiState.agentState.whisperModelName,
                    whisperModelSource = uiState.agentState.whisperModelSource,
                    onImportWakeModel = {
                        wakeWordModelImportLauncher.launch(arrayOf("*/*"))
                    },
                    onUseBundledWakeModel = viewModel::useBundledWakeWordModel,
                    onImportModel = {
                        whisperModelImportLauncher.launch(arrayOf("*/*"))
                    },
                    onUseBundledModel = viewModel::useBundledWhisperModel,
                )
            }

            item {
                DiagnosticsToolsCard(
                    onWakeSelfCheck = viewModel::runWakeSelfCheck,
                    onSttSelfCheck = viewModel::runSttSelfCheck,
                    onTtsSelfCheck = viewModel::runTtsSelfCheck,
                )
            }

            item {
                PreferredMusicCard(
                    apps = uiState.musicApps,
                    selectedPackage = uiState.settings.preferredMusicPackage,
                    onSelect = viewModel::setPreferredMusicPackage,
                )
            }

            item {
                AliasCard(
                    aliasText = aliasText,
                    selectedPackage = selectedAliasPackage,
                    launcherApps = uiState.launcherApps,
                    aliases = uiState.settings.appAliases,
                    launcherAppLabels = launcherAppLabels,
                    onAliasTextChange = { aliasText = it },
                    onSelectPackage = { selectedAliasPackage = it },
                    onAddAlias = {
                        if (aliasText.isNotBlank() && selectedAliasPackage.isNotBlank()) {
                            viewModel.saveAlias(aliasText, selectedAliasPackage)
                            aliasText = ""
                        }
                    },
                    onRemoveAlias = viewModel::removeAlias,
                )
            }

            item {
                DiagnosticsCard(
                    wakeWordEvent = uiState.agentState.lastWakeWordEvent,
                    transcript = uiState.agentState.lastTranscript,
                    intent = uiState.agentState.lastIntentLabel,
                    action = uiState.agentState.lastActionResult,
                    error = uiState.agentState.lastError,
                    activeMediaApp = uiState.agentState.activeMediaApp,
                    score = uiState.agentState.lastWakeWordScore,
                )
            }

            item {
                DebugConsoleCard(
                    logs = uiState.debugLogs,
                    onClear = viewModel::clearDebugLogs,
                )
            }

            item {
                Spacer(Modifier.height(24.dp))
            }
        }
    }
}

@Composable
private fun StatusCard(
    phase: AgentPhase,
    isRunning: Boolean,
    canStart: Boolean,
    onStart: () -> Unit,
    onStop: () -> Unit,
) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column {
                    Text("Состояние агента", style = MaterialTheme.typography.titleMedium)
                    Text(
                        if (isRunning) "Foreground service активен" else "Foreground service остановлен",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                AssistChip(
                    onClick = {},
                    label = { Text(phase.name) },
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Button(
                    onClick = onStart,
                    enabled = canStart && !isRunning,
                ) {
                    Text("Start agent")
                }
                OutlinedButton(
                    onClick = onStop,
                    enabled = isRunning,
                ) {
                    Text("Stop agent")
                }
            }
            if (!canStart) {
                Text(
                    text = "Для запуска нужны микрофон и обе модели.",
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        }
    }
}

@Composable
private fun PermissionsCard(
    hasAudioPermission: Boolean,
    hasPostNotificationsPermission: Boolean,
    hasNotificationAccess: Boolean,
    onRequestAudio: () -> Unit,
    onRequestNotifications: () -> Unit,
    onOpenNotificationAccess: () -> Unit,
) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text("Permissions & access", style = MaterialTheme.typography.titleMedium)
            PermissionRow(
                title = "RECORD_AUDIO",
                granted = hasAudioPermission,
                actionLabel = "Grant",
                onAction = onRequestAudio,
            )
            PermissionRow(
                title = "POST_NOTIFICATIONS",
                granted = hasPostNotificationsPermission,
                actionLabel = "Grant",
                onAction = onRequestNotifications,
            )
            PermissionRow(
                title = "Notification listener",
                granted = hasNotificationAccess,
                actionLabel = "Open settings",
                onAction = onOpenNotificationAccess,
            )
        }
    }
}

@Composable
private fun PermissionRow(
    title: String,
    granted: Boolean,
    actionLabel: String,
    onAction: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column {
            Text(title)
            Text(
                if (granted) "Granted" else "Missing",
                color = if (granted) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodySmall,
            )
        }
        OutlinedButton(onClick = onAction) {
            Text(actionLabel)
        }
    }
}

@Composable
private fun ModelsCard(
    wakeFrontendReady: Boolean,
    wakeWordReady: Boolean,
    wakeWordModelName: String?,
    wakeWordModelSource: String?,
    whisperReady: Boolean,
    whisperModelName: String?,
    whisperModelSource: String?,
    onImportWakeModel: () -> Unit,
    onUseBundledWakeModel: () -> Unit,
    onImportModel: () -> Unit,
    onUseBundledModel: () -> Unit,
) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text("Models", style = MaterialTheme.typography.titleMedium)
            Text("Wake frontend: ${if (wakeFrontendReady) "installed" else "missing"}")
            Text(
                "Wake classifier: ${if (wakeWordReady) wakeWordModelName ?: "installed" else "missing"}",
            )
            if (wakeWordReady && !wakeWordModelSource.isNullOrBlank()) {
                Text(
                    "Wake source: $wakeWordModelSource",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Text(
                "Обязательные wake-файлы: `melspectrogram.tflite`, `embedding_model.tflite` и один classifier `.tflite` вроде `hey_rex.tflite`.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedButton(onClick = onImportWakeModel) {
                    Text("Import wake model")
                }
                OutlinedButton(
                    onClick = onUseBundledWakeModel,
                    enabled = wakeWordModelSource != "Bundled asset",
                ) {
                    Text("Use bundled wake")
                }
            }
            HorizontalDivider()
            Text(
                "Whisper model: ${if (whisperReady) whisperModelName ?: "installed" else "missing"}",
            )
            if (whisperReady && !whisperModelSource.isNullOrBlank()) {
                Text(
                    "Source: $whisperModelSource",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Text(
                "По умолчанию используется встроенная модель. Вы можете импортировать свою `.bin` модель и в любой момент вернуться к bundled-варианту.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedButton(onClick = onImportModel) {
                    Text("Import whisper model")
                }
                OutlinedButton(
                    onClick = onUseBundledModel,
                    enabled = whisperModelSource != "Bundled asset",
                ) {
                    Text("Use bundled whisper")
                }
            }
        }
    }
}

@Composable
private fun PreferredMusicCard(
    apps: List<LaunchableApp>,
    selectedPackage: String?,
    onSelect: (String?) -> Unit,
) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text("Preferred music app", style = MaterialTheme.typography.titleMedium)
            if (apps.isEmpty()) {
                Text("Музыкальные приложения не найдены.")
            } else {
                AppDropdown(
                    options = apps,
                    selectedPackage = selectedPackage,
                    emptyLabel = "Select music app",
                    onSelect = onSelect,
                )
            }
        }
    }
}

@Composable
private fun DiagnosticsToolsCard(
    onWakeSelfCheck: () -> Unit,
    onSttSelfCheck: () -> Unit,
    onTtsSelfCheck: () -> Unit,
) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text("Diagnostics tools", style = MaterialTheme.typography.titleMedium)
            Text(
                "Проверяйте wake word, распознавание и TTS по отдельности прямо на телефоне.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedButton(onClick = onWakeSelfCheck) {
                    Text("Wake self-check")
                }
                OutlinedButton(onClick = onSttSelfCheck) {
                    Text("STT self-check")
                }
            }
            OutlinedButton(onClick = onTtsSelfCheck) {
                Text("TTS self-check")
            }
        }
    }
}

@Composable
private fun AliasCard(
    aliasText: String,
    selectedPackage: String,
    launcherApps: List<LaunchableApp>,
    aliases: Map<String, String>,
    launcherAppLabels: Map<String, LaunchableApp>,
    onAliasTextChange: (String) -> Unit,
    onSelectPackage: (String) -> Unit,
    onAddAlias: () -> Unit,
    onRemoveAlias: (String) -> Unit,
) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text("OpenApp aliases", style = MaterialTheme.typography.titleMedium)
            if (aliases.isEmpty()) {
                Text("Пока нет ни одного alias.")
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    aliases.entries.sortedBy { it.key }.forEach { (alias, packageName) ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(alias, fontWeight = FontWeight.SemiBold)
                                Text(
                                    launcherAppLabels[packageName]?.label ?: packageName,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    style = MaterialTheme.typography.bodySmall,
                                )
                            }
                            OutlinedButton(onClick = { onRemoveAlias(alias) }) {
                                Text("Remove")
                            }
                        }
                    }
                }
                HorizontalDivider()
            }

            OutlinedTextField(
                value = aliasText,
                onValueChange = onAliasTextChange,
                label = { Text("Voice alias") },
                modifier = Modifier.fillMaxWidth(),
            )
            AppDropdown(
                options = launcherApps,
                selectedPackage = selectedPackage,
                emptyLabel = "Choose app for alias",
                onSelect = onSelectPackage,
            )
            Button(
                onClick = onAddAlias,
                enabled = aliasText.isNotBlank() && selectedPackage.isNotBlank(),
            ) {
                Text("Save alias")
            }
        }
    }
}

@Composable
private fun DiagnosticsCard(
    wakeWordEvent: String?,
    transcript: String?,
    intent: String?,
    action: String?,
    error: String?,
    activeMediaApp: String?,
    score: Float?,
) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text("Diagnostics", style = MaterialTheme.typography.titleMedium)
            Text("Wake score: ${score?.let { String.format("%.3f", it) } ?: "-"}")
            Text("Wake event: ${wakeWordEvent ?: "-"}")
            Text("Active media app: ${activeMediaApp ?: "-"}")
            Text("Last transcript: ${transcript ?: "-"}")
            Text("Last intent: ${intent ?: "-"}")
            Text("Agent reply: ${action ?: "-"}")
            if (!error.isNullOrBlank()) {
                Text(
                    text = "Last error: $error",
                    color = MaterialTheme.colorScheme.error,
                )
            }
        }
    }
}

@Composable
private fun DebugConsoleCard(
    logs: List<DebugLogEntry>,
    onClear: () -> Unit,
) {
    val scrollState = rememberScrollState()

    LaunchedEffect(logs.size) {
        scrollState.scrollTo(scrollState.maxValue)
    }

    Card(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column {
                    Text("Debug console", style = MaterialTheme.typography.titleMedium)
                    Text(
                        "Пишет и в Logcat, и в эту встроенную консоль.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                OutlinedButton(onClick = onClear) {
                    Text("Clear")
                }
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(280.dp),
            ) {
                if (logs.isEmpty()) {
                    Text(
                        text = "Лог пока пуст.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .verticalScroll(scrollState),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        logs.forEach { entry ->
                            Text(
                                text = "[${entry.timestamp}] ${entry.level.name.uppercase()} ${entry.tag}: ${entry.message}",
                                style = MaterialTheme.typography.bodySmall,
                                fontFamily = FontFamily.Monospace,
                                color = debugColor(entry.level),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun debugColor(level: DebugLogLevel) = when (level) {
    DebugLogLevel.Debug -> MaterialTheme.colorScheme.onSurfaceVariant
    DebugLogLevel.Info -> MaterialTheme.colorScheme.primary
    DebugLogLevel.Warn -> MaterialTheme.colorScheme.tertiary
    DebugLogLevel.Error -> MaterialTheme.colorScheme.error
}

@Composable
private fun AppDropdown(
    options: List<LaunchableApp>,
    selectedPackage: String?,
    emptyLabel: String,
    onSelect: (String) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    val selected = options.firstOrNull { it.packageName == selectedPackage }

    Box {
        OutlinedButton(
            onClick = { expanded = true },
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(selected?.label ?: emptyLabel)
        }
        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
        ) {
            options.forEach { app ->
                DropdownMenuItem(
                    text = {
                        Column {
                            Text(app.label)
                            Text(
                                app.packageName,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    },
                    onClick = {
                        onSelect(app.packageName)
                        expanded = false
                    },
                )
            }
        }
    }
}
