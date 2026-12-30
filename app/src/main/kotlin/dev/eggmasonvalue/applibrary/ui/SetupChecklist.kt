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
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.ListItemShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import dev.eggmasonvalue.applibrary.apps.usageAccessSettings

internal fun Context.hasNotificationPermission(): Boolean =
    ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

internal fun Context.notificationSettingsIntent(): Intent =
    Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, packageName)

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
    var askedNotifications by remember { mutableStateOf(false) }

    val notificationLauncher =
        rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            askedNotifications = true
            onNotificationsChanged(granted)
        }

    val rows =
        buildList<@Composable (ListItemShapes) -> Unit> {
            if (apiConfigured != null && onOpenSettings != null) {
                add { shapes ->
                    ChecklistRow(
                        title = "Gemini API key",
                        detail = if (apiConfigured) "Saved · Gemini Decision 2" else "Required to sort and refine folders",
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

private tailrec fun Context.findActivity(): Activity? =
    when (this) {
        is Activity -> this
        is ContextWrapper -> baseContext.findActivity()
        else -> null
    }
