@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)

package dev.eggmasonvalue.applibrary.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.TextObfuscationMode
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ContainedLoadingIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FlexibleBottomAppBar
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LargeFlexibleTopAppBar
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedSecureTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import dev.eggmasonvalue.applibrary.R
import dev.eggmasonvalue.applibrary.decision.Answer
import dev.eggmasonvalue.applibrary.decision.DecisionClient
import dev.eggmasonvalue.applibrary.decision.GEMINI_DECISION_MODEL
import dev.eggmasonvalue.applibrary.settings.Settings
import dev.eggmasonvalue.applibrary.settings.SettingsStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private data class TestResult(
    val message: String,
    val failed: Boolean = false,
)

@Composable
internal fun SettingsScreen(
    store: SettingsStore,
    pendingSort: Boolean,
    usageAccess: Boolean,
    notificationsAllowed: Boolean,
    onNotificationsChanged: (Boolean) -> Unit,
    onBack: () -> Unit,
    onSaved: () -> Unit,
) {
    // Keep draft credentials out of Android's saved instance state.
    val initial = remember(store) { store.state.value }
    val geminiKey = remember(store) { TextFieldState(initial.geminiApiKey) }
    val draft = Settings(geminiKey.text.toString())
    var testing by remember(draft) { mutableStateOf(false) }
    var result by remember(draft) { mutableStateOf<TestResult?>(null) }
    var saving by remember { mutableStateOf(false) }
    var saveFailed by remember(draft) { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val focus = LocalFocusManager.current
    val scroll = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    val configured = draft.isConfigured()

    LaunchedEffect(testing, draft) {
        if (!testing) return@LaunchedEffect
        result =
            try {
                val response = DecisionClient.forSettings(draft).testConnection()
                check(response.answers["ready"] is Answer.NoulAnswer) { "Gemini Decision 2 didn't answer the test question." }
                TestResult("Connected · ${response.model.ifBlank { GEMINI_DECISION_MODEL }} · ${response.latencyMs} ms")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                TestResult(draft.redactCredentials(e.message ?: "Could not reach Gemini Decision 2."), failed = true)
            }
        testing = false
    }
    BackHandler { if (!saving) onBack() }

    Scaffold(
        modifier = Modifier.nestedScroll(scroll.nestedScrollConnection),
        contentWindowInsets = WindowInsets.safeDrawing,
        topBar = {
            LargeFlexibleTopAppBar(
                title = { Text("Settings") },
                subtitle = { Text("Gemini Decision 2 API key") },
                navigationIcon = { BackButton(onBack, enabled = !saving) },
                scrollBehavior = scroll,
            )
        },
        bottomBar = {
            Column {
                if (saveFailed) {
                    NoticeCard(
                        "Could not save settings",
                        "The credentials could not be saved on this device. Try again.",
                        modifier =
                            Modifier
                                .windowInsetsPadding(
                                    WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal),
                                ).padding(horizontal = 16.dp),
                        error = true,
                    )
                }
                FlexibleBottomAppBar(
                    horizontalArrangement = Arrangement.End,
                    windowInsets = WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom),
                ) {
                    Button(
                        onClick = {
                            if (!saving) {
                                focus.clearFocus()
                                testing = false
                                saving = true
                                saveFailed = false
                                val settings = Settings(geminiApiKey = draft.geminiApiKey.trim())
                                scope.launch {
                                    try {
                                        withContext(Dispatchers.IO) { store.save(settings) }
                                        onSaved()
                                    } catch (e: CancellationException) {
                                        throw e
                                    } catch (_: Exception) {
                                        saveFailed = true
                                    } finally {
                                        saving = false
                                    }
                                }
                            }
                        },
                        enabled = !saving && (!pendingSort || configured),
                        shapes = ButtonDefaults.shapes(),
                    ) {
                        Text(
                            if (saving) {
                                "Saving…"
                            } else if (pendingSort) {
                                "Save & Sort"
                            } else {
                                "Save"
                            },
                        )
                    }
                }
            }
        },
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding), contentAlignment = Alignment.TopCenter) {
            Column(
                Modifier
                    .widthIn(
                        max = 600.dp,
                    ).fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(20.dp),
            ) {
                if (pendingSort) {
                    NoticeCard("One step before sorting", "Add your Gemini API key, then save to start sorting your apps.")
                }
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    SectionLabel("Gemini Decision 2")
                    CredentialField("Gemini API key", geminiKey, enabled = !saving)
                    Text(
                        "Encrypted on-device via Android Keystore · backups disabled.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (testing) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                        ) {
                            ContainedLoadingIndicator(Modifier.size(36.dp))
                            Text("Testing connection…", Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                            TextButton(onClick = { testing = false }) { Text("Cancel") }
                        }
                    } else {
                        FilledTonalButton(
                            onClick = {
                                focus.clearFocus()
                                result = null
                                testing = true
                            },
                            enabled = configured && !saving,
                            shapes = ButtonDefaults.shapes(),
                        ) { Text("Test connection") }
                    }
                    result?.let {
                        NoticeCard(
                            if (it.failed) "Connection failed" else "Connection verified",
                            it.message,
                            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                            error = it.failed,
                        )
                    }
                }
                SetupChecklistSection(
                    usageAccess = usageAccess,
                    notificationsAllowed = notificationsAllowed,
                    onNotificationsChanged = onNotificationsChanged,
                )
                NoticeCard(
                    "Quota tip",
                    "Check Rate Limits in Google AI Studio. Use a dedicated AI Studio project for App Library so it doesn't share quota with other apps.",
                )
            }
        }
    }
}

@Composable
private fun CredentialField(
    label: String,
    state: TextFieldState,
    enabled: Boolean,
) {
    var visible by remember { mutableStateOf(false) }
    OutlinedSecureTextField(
        state = state,
        modifier = Modifier.fillMaxWidth(),
        label = { Text(label) },
        enabled = enabled,
        shape = PanelShape,
        textStyle = MaterialTheme.typography.bodyLarge,
        textObfuscationMode = if (visible) TextObfuscationMode.Visible else TextObfuscationMode.Hidden,
        trailingIcon = {
            IconButton(
                onClick = { visible = !visible },
                enabled = enabled,
                shapes = IconButtonDefaults.shapes(),
            ) {
                Symbol(
                    if (visible) R.drawable.ic_visibility_off else R.drawable.ic_visibility,
                    if (visible) "Hide $label" else "Show $label",
                )
            }
        },
    )
}

private fun Settings.redactCredentials(message: String): String {
    val key = geminiApiKey.trim()
    val redacted = if (key.isEmpty()) message else message.replace(key, "[redacted]")
    return redacted.take(340)
}
