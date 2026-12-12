@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)

package dev.eggmasonvalue.applibrary.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ContainedLoadingIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.ListItemShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.ModalBottomSheetProperties
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import dev.eggmasonvalue.applibrary.R
import dev.eggmasonvalue.applibrary.apps.App
import dev.eggmasonvalue.applibrary.apps.OsFacts
import dev.eggmasonvalue.applibrary.library.ScoredOption
import dev.eggmasonvalue.applibrary.library.SortTrace
import dev.eggmasonvalue.applibrary.library.SortTraceFile
import dev.eggmasonvalue.applibrary.library.SortTraceStore
import dev.eggmasonvalue.applibrary.widget.Section
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.text.NumberFormat

private data class LoadedTrace(
    val sortedAt: Long,
    val file: SortTraceFile?,
)

@Composable
internal fun CategoryInspectSheet(
    section: Section,
    sortedAt: Long,
    traceStore: SortTraceStore,
    onDismiss: () -> Unit,
    onEditOntology: () -> Unit,
) {
    val loaded by produceState<LoadedTrace?>(null, sortedAt, traceStore) {
        val file = withContext(Dispatchers.IO) { traceStore.load() }
        value = LoadedTrace(sortedAt, file?.takeIf { it.sortedAt == sortedAt })
    }
    val current = loaded?.takeIf { it.sortedAt == sortedAt }
    val apps = remember(section) { section.panel }
    val listState = rememberLazyListState()
    var selectedKey by remember { mutableStateOf<String?>(null) }
    val selected = apps.firstOrNull { it.key == selectedKey }
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberFullSheetState(),
        shape = SheetShape,
        properties = ModalBottomSheetProperties(shouldDismissOnBackPress = selected == null),
    ) {
        BackHandler(enabled = selected != null) { selectedKey = null }
        AnimatedContent(
            targetState = selected,
            modifier = Modifier.fillMaxWidth().fillMaxHeight(0.90f),
            transitionSpec = expressiveTransition(),
            label = "Folder app and sort trace",
        ) { selectedApp ->
            if (selectedApp == null) {
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap),
                ) {
                    item("header") {
                        val order = if (section is Section.Recent) "Newest first" else "A–Z"
                        Column(Modifier.padding(bottom = 10.dp)) {
                            SheetHeading("Folder contents", section.title, "${appCount(apps.size)} · $order")
                        }
                    }
                    if (apps.isEmpty()) {
                        item("empty") { NoticeCard("No apps here yet", "Apps will appear when they belong to this folder.") }
                    }
                    itemsIndexed(apps, key = { _, app -> "app:${app.key}" }) { index, app ->
                        TraceAppRow(app, current?.file?.entries?.get(app.key), ListItemDefaults.segmentedShapes(index, apps.size)) {
                            selectedKey = app.key
                        }
                    }
                }
            } else {
                TraceDetail(
                    app = selectedApp,
                    loaded = current,
                    onBack = { selectedKey = null },
                    onEditOntology = onEditOntology,
                )
            }
        }
    }
}

@Composable
private fun TraceAppRow(
    app: App,
    trace: SortTrace?,
    shapes: ListItemShapes,
    onInspect: () -> Unit,
) {
    SegmentedListItem(
        onClick = onInspect,
        shapes = shapes,
        modifier = Modifier.fillMaxWidth(),
        leadingContent = { AppIcon(app, 36.dp, description = null) },
        supportingContent = trace?.let { { TraceBadge(it) } },
        trailingContent = { Symbol(R.drawable.ic_chevron_right) },
        colors = ListItemDefaults.segmentedColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
    ) { Text(app.label) }
}

@Composable
private fun TraceBadge(trace: SortTrace) {
    val colors = MaterialTheme.colorScheme
    val bestLeaf = trace.topLeaves.firstOrNull()
    when {
        trace.lowFit -> {
            StatusPill("Out of ontology", colors.errorContainer, colors.onErrorContainer)
        }

        trace.guardrails.any { ": boosted " in it || ": raised " in it } -> {
            StatusPill("Guardrail", colors.tertiaryContainer, colors.onTertiaryContainer)
        }

        bestLeaf != null -> {
            StatusPill("${percentage(bestLeaf.score)} leaf score")
        }

        trace.guardrails.isNotEmpty() -> {
            StatusPill("Sort note")
        }
    }
}

@Composable
private fun TraceDetail(
    app: App,
    loaded: LoadedTrace?,
    onBack: () -> Unit,
    onEditOntology: () -> Unit,
) {
    val trace = loaded?.file?.entries?.get(app.key)
    Column(Modifier.fillMaxSize()) {
        LazyColumn(
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item("nav") {
                TextButton(onClick = onBack) {
                    Symbol(R.drawable.ic_arrow_back, modifier = Modifier.size(18.dp))
                    Text("Back to folder", Modifier.padding(start = 6.dp))
                }
            }
            item("header") {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    AppIcon(app, 48.dp, description = null)
                    Column(Modifier.weight(1f)) { SheetHeading("Sort trace", app.label, app.packageName) }
                }
            }
            when {
                loaded == null -> {
                    item("loading") { ContainedLoadingIndicator(Modifier.size(40.dp)) }
                }

                trace == null -> {
                    item("missing") {
                        NoticeCard(
                            "No trace available",
                            "This app wasn't recorded in the last full sort. Apps added afterward may not have a trace yet.",
                        )
                    }
                }

                else -> {
                    item("result") {
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            StatusPill("At last sort · ${trace.finalCategory}")
                            loaded.file.model
                                .takeIf { it.isNotBlank() }
                                ?.let { StatusPill(it) }
                        }
                    }
                    item("fit") { DomainFitCard(trace) }
                    item("parents") { RankedScores("Top parent domains", trace.topDomains) }
                    item("leaves") { RankedScores("Top subcategories", trace.topLeaves, joint = true) }
                    if (trace.guardrails.isNotEmpty()) {
                        item("notes") {
                            TracePanel("Guardrails & folder decisions") {
                                trace.guardrails.forEach { note ->
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Text("•", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.tertiary)
                                        Text(note, style = MaterialTheme.typography.bodyMedium)
                                    }
                                }
                            }
                        }
                    }
                    item("signals") { TraceSignals(trace) }
                }
            }
        }
        SheetActionFooter {
            FilledTonalButton(onClick = onEditOntology, shapes = ButtonDefaults.shapes()) {
                Symbol(R.drawable.ic_account_tree, modifier = Modifier.size(18.dp))
                Text("Edit ontology", Modifier.padding(start = 8.dp))
            }
        }
    }
}

private val SortTrace.lowFit: Boolean get() = outOfOntology || domainFits < 0.30

@Composable
private fun DomainFitCard(trace: SortTrace) {
    val colors = MaterialTheme.colorScheme
    TracePanel(
        title = "Stage 1 · Domain fit",
        containerColor = if (trace.lowFit) colors.errorContainer else colors.surfaceContainerHigh,
        contentColor = if (trace.lowFit) colors.onErrorContainer else colors.onSurface,
    ) {
        Meter("Fits the ontology", trace.domainFits, percentage(trace.domainFits), if (trace.lowFit) colors.error else colors.primary)
        if (trace.lowFit) {
            StatusPill("Out of ontology", colors.error, colors.onError)
            Text("Below the 30% fit threshold. The sorter used a fallback folder.", style = MaterialTheme.typography.bodyMedium)
        } else {
            Text("A separate check of whether any domain fits this app.", style = MaterialTheme.typography.bodyMedium)
        }
    }
}

@Composable
private fun RankedScores(
    title: String,
    scores: List<ScoredOption>,
    joint: Boolean = false,
) {
    val formatter = remember { NumberFormat.getNumberInstance().apply { maximumFractionDigits = 2 } }
    TracePanel(title) {
        if (scores.isEmpty()) {
            Text(
                if (joint) "No subcategory scores were recorded." else "No domain probabilities were recorded.",
                style = MaterialTheme.typography.bodyMedium,
            )
        } else {
            if (joint) {
                Text(
                    "Combined scores weigh parent probability, subcategory probability, and leaf fit.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            scores.take(3).forEach { option ->
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Meter(
                        option.name,
                        option.score,
                        if (joint) formatter.format(option.score) else percentage(option.score),
                        if (joint) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.primary,
                    )
                    if (joint) StatusPill(option.leafFits?.let { "Leaf fit ${percentage(it)}" } ?: "No separate leaf fit")
                }
            }
        }
    }
}

@Composable
private fun Meter(
    label: String,
    value: Double,
    formatted: String,
    barColor: Color,
) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
            Text(formatted, style = MaterialTheme.typography.titleLargeEmphasized)
        }
        LinearProgressIndicator(
            progress = { value.coerceIn(0.0, 1.0).toFloat() },
            modifier = Modifier.fillMaxWidth(),
            color = barColor,
            trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
        )
    }
}

@Composable
private fun TraceSignals(trace: SortTrace) {
    val groups =
        listOf(
            "Domains" to trace.domains,
            "Intent capabilities" to trace.intentCapabilities,
            "Static shortcuts" to trace.staticShortcuts,
            "Component hints" to trace.componentHints,
            "Android category" to listOfNotNull(trace.androidCategory),
            "Device facts" to trace.osFacts.activeLabels(),
        ).filter { (_, values) -> values.isNotEmpty() }
    TracePanel("Extracted signals") {
        if (groups.isEmpty()) Text("No extra signals were recorded.", style = MaterialTheme.typography.bodyMedium)
        for ((label, values) in groups) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(label, style = MaterialTheme.typography.titleSmall)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    values.forEach { value ->
                        StatusPill(value, MaterialTheme.colorScheme.surfaceContainerHighest, MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
}

@Composable
private fun TracePanel(
    title: String,
    containerColor: Color = MaterialTheme.colorScheme.surfaceContainerHigh,
    contentColor: Color = MaterialTheme.colorScheme.onSurface,
    content: @Composable () -> Unit,
) {
    Surface(
        shape = MaterialTheme.shapes.extraLarge,
        color = containerColor,
        contentColor = contentColor,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(title, style = MaterialTheme.typography.titleMediumEmphasized)
            content()
        }
    }
}

private fun OsFacts.activeLabels(): List<String> =
    buildList {
        if (isAndroidGame) add("Android game")
        if (hasUpiIntent) add("UPI intent")
        if (hasHostApduService) add("Tap-to-pay service")
        if (hasVpnService) add("VPN service")
        if (hasMediaBrowserService) add("Media browser service")
        if (hasAutofillOrCredentialService) add("Autofill or credential service")
        if (isLauncherOrIconPack) add("Launcher or icon pack")
        if (isWearOrWatchface) add("Wear OS or watch face")
    }
