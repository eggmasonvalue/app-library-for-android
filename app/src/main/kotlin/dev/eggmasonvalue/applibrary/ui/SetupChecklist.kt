@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package dev.eggmasonvalue.applibrary.ui

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.PackageManager
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ContainedLoadingIndicator
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.ListItemShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import com.google.mlkit.genai.common.DownloadStatus
import com.google.mlkit.genai.common.FeatureStatus
import dev.eggmasonvalue.applibrary.apps.usageAccessSettings
import dev.eggmasonvalue.applibrary.library.nanoPromptClient
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal sealed interface NanoModelState {
    data object Checking : NanoModelState

    data object Available : NanoModelState

    data object Downloadable : NanoModelState

    data class Downloading(
        val downloadedBytes: Long? = null,
        val totalBytes: Long? = null,
    ) : NanoModelState

    data object Unavailable : NanoModelState

    data class Failed(
        val message: String,
    ) : NanoModelState
}

internal fun Context.hasNotificationPermission(): Boolean =
    ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

internal fun Context.notificationSettingsIntent(): Intent =
    Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, packageName)

internal suspend fun checkNanoModelState(): NanoModelState =
    withContext(Dispatchers.IO) {
        try {
            val client = nanoPromptClient()
            try {
                when (client.checkStatus()) {
                    FeatureStatus.AVAILABLE -> NanoModelState.Available
                    FeatureStatus.DOWNLOADABLE -> NanoModelState.Downloadable
                    FeatureStatus.DOWNLOADING -> NanoModelState.Downloading()
                    else -> NanoModelState.Unavailable
                }
            } finally {
                client.close()
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            NanoModelState.Unavailable
        }
    }

internal fun downloadNanoModel(): Flow<NanoModelState> =
    flow {
        val client = nanoPromptClient()
        var totalBytes: Long? = null
        try {
            emit(NanoModelState.Downloading())
            client.download().collect { status ->
                when (status) {
                    is DownloadStatus.DownloadStarted -> {
                        totalBytes = status.bytesToDownload.takeIf { it > 0L }
                        emit(NanoModelState.Downloading(0L, totalBytes))
                    }

                    is DownloadStatus.DownloadProgress -> {
                        emit(NanoModelState.Downloading(status.totalBytesDownloaded, totalBytes))
                    }

                    DownloadStatus.DownloadCompleted -> {
                        emit(NanoModelState.Available)
                    }

                    is DownloadStatus.DownloadFailed -> {
                        emit(NanoModelState.Failed(status.e.message ?: "Download failed"))
                    }
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            emit(NanoModelState.Failed(e.message ?: "Could not download model"))
        } finally {
            client.close()
        }
    }.flowOn(Dispatchers.IO)

@Composable
internal fun SetupChecklistSection(
    usageAccess: Boolean,
    notificationsAllowed: Boolean,
    onNotificationsChanged: (Boolean) -> Unit,
    apiConfigured: Boolean? = null,
    onOpenSettings: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var askedNotifications by remember { mutableStateOf(false) }
    var nanoState by remember { mutableStateOf<NanoModelState>(NanoModelState.Checking) }

    val notificationLauncher =
        rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            askedNotifications = true
            onNotificationsChanged(granted)
        }

    LaunchedEffect(Unit) {
        nanoState = checkNanoModelState()
    }

    val rows =
        buildList<@Composable (ListItemShapes) -> Unit> {
            if (apiConfigured != null && onOpenSettings != null) {
                add { shapes ->
                    ChecklistRow(
                        title = "Decision provider",
                        detail = if (apiConfigured) "API key saved" else "Required to sort apps into folders",
                        ready = apiConfigured,
                        actionLabel = if (apiConfigured) null else "Set up",
                        onAction = onOpenSettings,
                        shapes = shapes,
                    )
                }
            }
            add { shapes ->
                ChecklistRow(
                    title = "Usage access",
                    detail =
                        if (usageAccess) {
                            "Enabled · widgets show your most-used apps first"
                        } else {
                            "Needed so widgets put your most-used apps first instead of A–Z"
                        },
                    ready = usageAccess,
                    actionLabel = if (usageAccess) null else "Allow",
                    onAction = { context.startActivity(context.usageAccessSettings()) },
                    shapes = shapes,
                )
            }
            add { shapes ->
                val activity = context.findActivity()
                val needsSettings =
                    askedNotifications &&
                        !notificationsAllowed &&
                        activity != null &&
                        !ActivityCompat.shouldShowRequestPermissionRationale(activity, Manifest.permission.POST_NOTIFICATIONS)
                ChecklistRow(
                    title = "Notifications",
                    detail =
                        if (notificationsAllowed) {
                            "Allowed · shows live progress during background sorts"
                        } else {
                            "Shows live progress while a full sort runs in the background"
                        },
                    ready = notificationsAllowed,
                    actionLabel =
                        when {
                            notificationsAllowed -> null
                            needsSettings -> "Settings"
                            else -> "Allow"
                        },
                    onAction = {
                        if (needsSettings) {
                            context.startActivity(context.notificationSettingsIntent())
                        } else {
                            notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                        }
                    },
                    shapes = shapes,
                )
            }
            add { shapes ->
                NanoChecklistRow(
                    state = nanoState,
                    shapes = shapes,
                    onDownload = {
                        scope.launch {
                            downloadNanoModel().collect { nanoState = it }
                        }
                    },
                )
            }
        }

    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SectionLabel("Permissions & setup")
        Column(verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)) {
            rows.forEachIndexed { index, row ->
                row(ListItemDefaults.segmentedShapes(index, rows.size))
            }
        }
    }
}

@Composable
internal fun LibraryPermissionsBanner(
    usageAccess: Boolean,
    notificationsAllowed: Boolean,
    onNotificationsChanged: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (usageAccess && notificationsAllowed) return
    val context = LocalContext.current
    var askedNotifications by remember { mutableStateOf(false) }
    val notificationLauncher =
        rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            askedNotifications = true
            onNotificationsChanged(granted)
        }
    Card(
        modifier = modifier.fillMaxWidth(),
        shape = PanelShape,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
    ) {
        Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("Finish app setup", style = MaterialTheme.typography.titleMedium)
            if (!usageAccess) {
                Text(
                    "Allow Usage access so widgets put your most-used apps first instead of A to Z.",
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
            if (!notificationsAllowed) {
                Text(
                    "Allow notifications to see progress while a full sort runs in the background.",
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (!usageAccess) {
                    FilledTonalButton(
                        onClick = { context.startActivity(context.usageAccessSettings()) },
                        shapes = ButtonDefaults.shapes(),
                    ) { Text("Usage access") }
                }
                if (!notificationsAllowed) {
                    val activity = context.findActivity()
                    val needsSettings =
                        askedNotifications &&
                            activity != null &&
                            !ActivityCompat.shouldShowRequestPermissionRationale(activity, Manifest.permission.POST_NOTIFICATIONS)
                    FilledTonalButton(
                        onClick = {
                            if (needsSettings) {
                                context.startActivity(context.notificationSettingsIntent())
                            } else {
                                notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                            }
                        },
                        shapes = ButtonDefaults.shapes(),
                    ) { Text(if (needsSettings) "Notification settings" else "Notifications") }
                }
            }
        }
    }
}

@Composable
private fun ChecklistRow(
    title: String,
    detail: String,
    ready: Boolean,
    actionLabel: String?,
    onAction: () -> Unit,
    shapes: ListItemShapes,
) {
    val colors = MaterialTheme.colorScheme
    SegmentedListItem(
        onClick = { if (!ready && actionLabel != null) onAction() },
        shapes = shapes,
        modifier = Modifier.fillMaxWidth(),
        enabled = !ready && actionLabel != null,
        supportingContent = { Text(detail) },
        trailingContent = {
            if (ready) {
                StatusPill("Ready", colors.primaryContainer, colors.onPrimaryContainer)
            } else if (actionLabel != null) {
                FilledTonalButton(onClick = onAction, shapes = ButtonDefaults.shapes()) { Text(actionLabel) }
            }
        },
        colors =
            ListItemDefaults.segmentedColors(
                containerColor = colors.surfaceContainerLow,
                disabledContainerColor = colors.surfaceContainerLow,
                disabledContentColor = colors.onSurface,
                disabledSupportingContentColor = colors.onSurfaceVariant,
            ),
    ) { Text(title) }
}

@Composable
private fun NanoChecklistRow(
    state: NanoModelState,
    shapes: ListItemShapes,
    onDownload: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val detail =
        when (state) {
            NanoModelState.Checking -> {
                "Checking Gemini Nano status for Refine with text…"
            }

            NanoModelState.Available -> {
                "Ready · powers on-device Refine with text"
            }

            NanoModelState.Downloadable -> {
                "Needed for Refine with text · tap to download on-device model"
            }

            is NanoModelState.Downloading -> {
                val progress =
                    if (state.downloadedBytes != null && state.totalBytes != null && state.totalBytes > 0L) {
                        val pct = ((state.downloadedBytes * 100L) / state.totalBytes).coerceIn(0L, 100L)
                        " ($pct%)"
                    } else {
                        ""
                    }
                "Downloading on-device model$progress…"
            }

            NanoModelState.Unavailable -> {
                "Not available on this device · Refine with text requires Gemini Nano"
            }

            is NanoModelState.Failed -> {
                "Download failed: ${state.message}"
            }
        }
    val canDownload = state is NanoModelState.Downloadable || state is NanoModelState.Failed
    SegmentedListItem(
        onClick = { if (canDownload) onDownload() },
        shapes = shapes,
        modifier = Modifier.fillMaxWidth(),
        enabled = canDownload,
        supportingContent = { Text(detail) },
        trailingContent = {
            when (state) {
                NanoModelState.Checking, is NanoModelState.Downloading -> {
                    ContainedLoadingIndicator(Modifier.size(32.dp))
                }

                NanoModelState.Available -> {
                    StatusPill("Ready", colors.primaryContainer, colors.onPrimaryContainer)
                }

                NanoModelState.Downloadable, is NanoModelState.Failed -> {
                    FilledTonalButton(onClick = onDownload, shapes = ButtonDefaults.shapes()) { Text("Download") }
                }

                NanoModelState.Unavailable -> {
                    StatusPill("Unavailable")
                }
            }
        },
        colors =
            ListItemDefaults.segmentedColors(
                containerColor = colors.surfaceContainerLow,
                disabledContainerColor = colors.surfaceContainerLow,
                disabledContentColor = colors.onSurface,
                disabledSupportingContentColor = colors.onSurfaceVariant,
            ),
    ) { Text("On-device AI (Refine)") }
}

private tailrec fun Context.findActivity(): Activity? =
    when (this) {
        is Activity -> this
        is ContextWrapper -> baseContext.findActivity()
        else -> null
    }
