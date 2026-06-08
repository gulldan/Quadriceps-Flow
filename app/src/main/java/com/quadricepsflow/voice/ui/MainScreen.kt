package com.quadricepsflow.voice.ui

import android.Manifest
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.provider.Settings
import android.text.format.DateUtils
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.quadricepsflow.voice.R
import com.quadricepsflow.voice.asr.AsrEngine
import com.quadricepsflow.voice.data.DictationEntry
import com.quadricepsflow.voice.data.DictationStats
import com.quadricepsflow.voice.data.HistoryStore
import com.quadricepsflow.voice.data.SettingsStore
import com.quadricepsflow.voice.data.Settings as FlowSettings
import com.quadricepsflow.voice.dictation.DictationController
import com.quadricepsflow.voice.overlay.FlowAccessibilityService
import com.quadricepsflow.voice.overlay.TextInserter
import com.quadricepsflow.voice.ui.theme.FlowGreen
import java.io.File
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Main screen: a one-line status, a scratch field to try dictation, and recent dictations.
 * No onboarding — if something is missing, a single gentle banner with one action appears.
 * Settings live behind the ⚙ icon in a bottom sheet.
 */
@Composable
fun MainScreen(
    engine: AsrEngine,
    settingsStore: SettingsStore,
    historyStore: HistoryStore,
    controller: DictationController,
    requestMicOnStart: Boolean,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var micGranted by remember { mutableStateOf(context.hasMicPermission()) }
    var serviceEnabled by remember { mutableStateOf(isServiceAlive(context)) }
    var showSettings by remember { mutableStateOf(false) }

    val micLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted -> micGranted = granted }

    LifecycleResumeEffect(Unit) {
        micGranted = context.hasMicPermission()
        serviceEnabled = isServiceAlive(context)
        onPauseOrDispose { }
    }

    // The service is enabled in system settings — poll gently until it appears.
    LaunchedEffect(serviceEnabled) {
        while (!serviceEnabled) {
            delay(1_500)
            serviceEnabled = isServiceAlive(context)
        }
    }

    LaunchedEffect(requestMicOnStart) {
        if (requestMicOnStart && !context.hasMicPermission()) {
            micLauncher.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    val engineState by engine.state.collectAsStateWithLifecycle()
    val settings by settingsStore.settings.collectAsStateWithLifecycle(FlowSettings())
    val entries by historyStore.entries.collectAsStateWithLifecycle(emptyList())
    val stats by historyStore.stats.collectAsStateWithLifecycle(DictationStats())
    val retranscribing by controller.retranscribing.collectAsStateWithLifecycle()

    var testText by rememberSaveable { mutableStateOf("") }

    Scaffold(containerColor = MaterialTheme.colorScheme.background) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentPadding = PaddingValues(start = 24.dp, end = 24.dp, top = 16.dp, bottom = 40.dp),
        ) {
            item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = stringResource(R.string.app_name),
                        style = MaterialTheme.typography.headlineLarge,
                    )
                    Spacer(Modifier.weight(1f))
                    IconButton(onClick = { showSettings = true }) {
                        Icon(
                            painter = painterResource(R.drawable.ic_tune),
                            contentDescription = stringResource(R.string.settings_title),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                Spacer(Modifier.height(20.dp))
            }

            item {
                StatusArea(
                    serviceEnabled = serviceEnabled,
                    micGranted = micGranted,
                    engineState = engineState,
                    onEnableService = {
                        context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
                    },
                    onRequestMic = { micLauncher.launch(Manifest.permission.RECORD_AUDIO) },
                    onRetryModel = { engine.preload() },
                )
                Spacer(Modifier.height(24.dp))
            }

            item {
                TryField(
                    value = testText,
                    onValueChange = { testText = it },
                )
                Spacer(Modifier.height(32.dp))
            }

            item {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = stringResource(R.string.history_title),
                        style = MaterialTheme.typography.titleMedium,
                    )
                    Spacer(Modifier.weight(1f))
                    if (entries.isNotEmpty()) {
                        TextButton(onClick = { controller.clearHistory() }) {
                            Text(
                                text = stringResource(R.string.history_clear),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
                if (stats.totalDictations > 0) {
                    Text(
                        text = stringResource(
                            R.string.stats_line,
                            stats.totalDictations,
                            stats.totalWords,
                            stats.totalDurationMs / 60_000,
                        ),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Spacer(Modifier.height(8.dp))
            }

            if (entries.isEmpty()) {
                item {
                    Text(
                        text = stringResource(R.string.history_empty),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = 12.dp),
                    )
                }
            } else {
                items(entries, key = { it.timestampMs }) { entry ->
                    HistoryItem(
                        entry = entry,
                        isRetrying = entry.timestampMs in retranscribing,
                        onCopy = {
                            TextInserter.copyToClipboard(context, entry.text)
                            Toast.makeText(context, R.string.toast_copied, Toast.LENGTH_SHORT)
                                .show()
                        },
                        onRetry = { controller.retranscribe(entry) },
                        onDelete = { controller.deleteEntry(entry) },
                    )
                }
            }
        }
    }

    if (showSettings) {
        SettingsSheet(
            settings = settings,
            onDismiss = { showSettings = false },
            onAutoSpace = { scope.launch { settingsStore.setAutoSpace(it) } },
            onAutoCapitalize = { scope.launch { settingsStore.setAutoCapitalize(it) } },
            onBubbleAlways = { scope.launch { settingsStore.setBubbleAlwaysVisible(it) } },
        )
    }
}

/**
 * A single status area: all good → a quiet "ready" line; something missing →
 * one banner with one action (the service takes priority over the mic); model loading → a spinner.
 */
@Composable
private fun StatusArea(
    serviceEnabled: Boolean,
    micGranted: Boolean,
    engineState: AsrEngine.State,
    onEnableService: () -> Unit,
    onRequestMic: () -> Unit,
    onRetryModel: () -> Unit,
) {
    AnimatedContent(
        targetState = when {
            !serviceEnabled -> StatusKind.NEED_SERVICE
            !micGranted -> StatusKind.NEED_MIC
            engineState is AsrEngine.State.Error -> StatusKind.MODEL_ERROR
            engineState is AsrEngine.State.Ready -> StatusKind.READY
            else -> StatusKind.MODEL_LOADING
        },
        transitionSpec = { fadeIn() togetherWith fadeOut() },
        label = "status",
    ) { kind ->
        when (kind) {
            StatusKind.READY -> Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier
                        .size(8.dp)
                        .background(FlowGreen, CircleShape),
                )
                Spacer(Modifier.width(10.dp))
                Text(
                    text = stringResource(R.string.status_ready),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            StatusKind.MODEL_LOADING -> Row(verticalAlignment = Alignment.CenterVertically) {
                CircularProgressIndicator(
                    modifier = Modifier.size(14.dp),
                    strokeWidth = 2.dp,
                )
                Spacer(Modifier.width(10.dp))
                Text(
                    text = stringResource(R.string.status_loading_model),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            StatusKind.MODEL_ERROR -> ActionBanner(
                title = stringResource(R.string.status_model_error),
                description = (engineState as? AsrEngine.State.Error)?.message.orEmpty(),
                actionLabel = stringResource(R.string.bubble_retry),
                onAction = onRetryModel,
            )

            StatusKind.NEED_SERVICE -> ActionBanner(
                title = stringResource(R.string.banner_service_title),
                description = stringResource(R.string.banner_service_desc),
                actionLabel = stringResource(R.string.setup_service_action),
                onAction = onEnableService,
            )

            StatusKind.NEED_MIC -> ActionBanner(
                title = stringResource(R.string.banner_mic_title),
                description = stringResource(R.string.banner_mic_desc),
                actionLabel = stringResource(R.string.setup_mic_action),
                onAction = onRequestMic,
            )
        }
    }
}

private enum class StatusKind { READY, MODEL_LOADING, MODEL_ERROR, NEED_SERVICE, NEED_MIC }

@Composable
private fun ActionBanner(
    title: String,
    description: String,
    actionLabel: String,
    onAction: () -> Unit,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .background(
                MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.45f),
                RoundedCornerShape(20.dp),
            )
            .padding(start = 18.dp, end = 10.dp, top = 14.dp, bottom = 14.dp),
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Text(
                text = description,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Spacer(Modifier.width(10.dp))
        FilledTonalButton(onClick = onAction) { Text(actionLabel) }
    }
}

/** A large, calm, borderless field — like a blank note. */
@Composable
private fun TryField(value: String, onValueChange: (String) -> Unit) {
    val textStyle = MaterialTheme.typography.bodyLarge.copy(
        color = MaterialTheme.colorScheme.onSurface,
    )
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .background(
                MaterialTheme.colorScheme.surfaceContainerHigh,
                RoundedCornerShape(24.dp),
            )
            .padding(20.dp),
    ) {
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            textStyle = textStyle,
            cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
            minLines = 4,
            modifier = Modifier.fillMaxWidth(),
            decorationBox = { inner ->
                if (value.isEmpty()) {
                    Text(
                        text = stringResource(R.string.try_placeholder),
                        style = textStyle,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                inner()
            },
        )
    }
}

/**
 * A history entry in the Wispr Flow style: text, time, and explicit actions —
 * a "Copy" chip plus a ⋮ menu ("Transcribe again", "Delete").
 * Failed entries show "Not recognized" and a prominent retry chip.
 */
@Composable
private fun HistoryItem(
    entry: DictationEntry,
    isRetrying: Boolean,
    onCopy: () -> Unit,
    onRetry: () -> Unit,
    onDelete: () -> Unit,
) {
    val hasAudio = remember(entry.audioPath, isRetrying) {
        entry.audioPath != null && File(entry.audioPath).isFile
    }
    var menuOpen by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 10.dp),
    ) {
        if (entry.ok) {
            Text(
                text = entry.text,
                style = MaterialTheme.typography.bodyLarge,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
            )
        } else {
            Text(
                text = stringResource(R.string.history_failed),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.error,
            )
        }
        Spacer(Modifier.height(2.dp))
        Text(
            text = stringResource(
                R.string.history_meta,
                DateUtils.getRelativeTimeSpanString(
                    entry.timestampMs,
                    System.currentTimeMillis(),
                    DateUtils.MINUTE_IN_MILLIS,
                ),
                entry.durationMs / 1000,
            ),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(6.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (entry.ok) {
                ActionChip(
                    label = stringResource(R.string.history_copy),
                    iconRes = R.drawable.ic_copy,
                    onClick = onCopy,
                )
            } else if (hasAudio && !isRetrying) {
                ActionChip(
                    label = stringResource(R.string.history_retry),
                    iconRes = R.drawable.ic_refresh,
                    onClick = onRetry,
                    emphasized = true,
                )
            }
            if (isRetrying) {
                Spacer(Modifier.width(10.dp))
                CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
            }
            Spacer(Modifier.weight(1f))
            Box {
                IconButton(onClick = { menuOpen = true }, modifier = Modifier.size(36.dp)) {
                    Icon(
                        painter = painterResource(R.drawable.ic_more_vert),
                        contentDescription = stringResource(R.string.history_more),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp),
                    )
                }
                DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                    if (hasAudio) {
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.history_retry)) },
                            leadingIcon = {
                                Icon(
                                    painter = painterResource(R.drawable.ic_refresh),
                                    contentDescription = null,
                                    modifier = Modifier.size(20.dp),
                                )
                            },
                            onClick = {
                                menuOpen = false
                                onRetry()
                            },
                        )
                    }
                    DropdownMenuItem(
                        text = {
                            Text(
                                text = stringResource(R.string.history_delete),
                                color = MaterialTheme.colorScheme.error,
                            )
                        },
                        leadingIcon = {
                            Icon(
                                painter = painterResource(R.drawable.ic_delete),
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.error,
                                modifier = Modifier.size(20.dp),
                            )
                        },
                        onClick = {
                            menuOpen = false
                            onDelete()
                        },
                    )
                }
            }
        }
    }
}

/** A compact action chip in the Wispr Flow style (rounded, with an icon). */
@Composable
private fun ActionChip(
    label: String,
    iconRes: Int,
    onClick: () -> Unit,
    emphasized: Boolean = false,
) {
    val contentColor = if (emphasized) {
        MaterialTheme.colorScheme.primary
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant
    }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .background(
                color = MaterialTheme.colorScheme.surfaceContainerHighest.copy(
                    alpha = if (emphasized) 0.9f else 0.7f,
                ),
                shape = RoundedCornerShape(50),
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 8.dp),
    ) {
        Icon(
            painter = painterResource(iconRes),
            contentDescription = null,
            tint = contentColor,
            modifier = Modifier.size(15.dp),
        )
        Spacer(Modifier.width(7.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            color = contentColor,
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SettingsSheet(
    settings: FlowSettings,
    onDismiss: () -> Unit,
    onAutoSpace: (Boolean) -> Unit,
    onAutoCapitalize: (Boolean) -> Unit,
    onBubbleAlways: (Boolean) -> Unit,
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
    ) {
        Column(Modifier.padding(start = 24.dp, end = 24.dp, bottom = 36.dp)) {
            Text(
                text = stringResource(R.string.settings_title),
                style = MaterialTheme.typography.titleMedium,
            )
            Spacer(Modifier.height(8.dp))
            SwitchRow(
                title = stringResource(R.string.settings_auto_space),
                description = stringResource(R.string.settings_auto_space_desc),
                checked = settings.autoSpace,
                onChecked = onAutoSpace,
            )
            SwitchRow(
                title = stringResource(R.string.settings_auto_capitalize),
                description = stringResource(R.string.settings_auto_capitalize_desc),
                checked = settings.autoCapitalize,
                onChecked = onAutoCapitalize,
            )
            SwitchRow(
                title = stringResource(R.string.settings_bubble_always),
                description = stringResource(R.string.settings_bubble_always_desc),
                checked = settings.bubbleAlwaysVisible,
                onChecked = onBubbleAlways,
            )
        }
    }
}

@Composable
private fun SwitchRow(
    title: String,
    description: String,
    checked: Boolean,
    onChecked: (Boolean) -> Unit,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.padding(vertical = 8.dp),
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(
                text = description,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Switch(checked = checked, onCheckedChange = onChecked)
    }
}

private fun Context.hasMicPermission(): Boolean =
    ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) ==
        PackageManager.PERMISSION_GRANTED

/**
 * Live service status: actually bound (instance) or enabled in settings
 * (the instance appears with a small delay after being enabled).
 */
private fun isServiceAlive(context: Context): Boolean {
    if (FlowAccessibilityService.instance != null) return true
    val component = ComponentName(context, FlowAccessibilityService::class.java)
    val enabled = Settings.Secure.getString(
        context.contentResolver,
        Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES,
    ) ?: return false
    return enabled.split(':').any {
        it.equals(component.flattenToString(), ignoreCase = true) ||
            it.equals(component.flattenToShortString(), ignoreCase = true)
    }
}
