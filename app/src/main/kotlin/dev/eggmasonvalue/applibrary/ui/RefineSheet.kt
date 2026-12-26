@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)

package dev.eggmasonvalue.applibrary.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlexBox
import androidx.compose.foundation.layout.FlexWrap
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.ListItemShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.ModalBottomSheetProperties
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import dev.eggmasonvalue.applibrary.R
import dev.eggmasonvalue.applibrary.apps.App
import dev.eggmasonvalue.applibrary.decision.DecisionException
import dev.eggmasonvalue.applibrary.library.CandidateApp
import dev.eggmasonvalue.applibrary.library.Library
import dev.eggmasonvalue.applibrary.library.RefineMode
import dev.eggmasonvalue.applibrary.library.RefinePreview
import dev.eggmasonvalue.applibrary.library.RefineProgress
import dev.eggmasonvalue.applibrary.library.Refiner
import dev.eggmasonvalue.applibrary.library.Sorter
import dev.eggmasonvalue.applibrary.settings.SettingsStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal sealed interface RefineRequest {
    data class Prompt(
        val mode: RefineMode,
        val text: String = "",
        val folderName: String = "",
    ) : RefineRequest

    data class Refresh(
        val folder: String,
        val query: String,
    ) : RefineRequest

    data class EditPrompt(
        val folder: String,
        val query: String,
    ) : RefineRequest
}

private val ErrorWhitespace = Regex("\\s+")
private const val ERROR_SUMMARY_LIMIT = 180

private fun String.errorSummary(): String {
    val summary = trim().replace(ErrorWhitespace, " ")
    if (summary.length <= ERROR_SUMMARY_LIMIT) return summary
    val prefix = summary.take(ERROR_SUMMARY_LIMIT - 1)
    val end = if (summary[prefix.length].isWhitespace()) prefix else prefix.substringBeforeLast(' ', prefix)
    return end.trimEnd() + "…"
}

private data class PreviewIssue(
    val message: String,
    val needsSettings: Boolean = false,
)

@Composable
internal fun RefineSheet(
    request: RefineRequest,
    library: Library,
    installed: Map<String, App>,
    sorter: Sorter,
    refiner: Refiner,
    settingsStore: SettingsStore,
    onDismiss: () -> Unit,
    onOpenSettings: (RefineRequest) -> Unit,
) {
    val refresh = request as? RefineRequest.Refresh
    val editPrompt = request as? RefineRequest.EditPrompt
    val form = request as? RefineRequest.Prompt
    var mode by remember(request) { mutableStateOf(form?.mode ?: RefineMode.CREATE_CATEGORY) }
    val folderNameState = remember(request) { TextFieldState(form?.folderName.orEmpty()) }
    val promptState = remember(request) { TextFieldState(form?.text ?: editPrompt?.query ?: refresh?.query.orEmpty()) }
    var previewing by remember(request) { mutableStateOf(refresh != null) }
    var status by remember { mutableStateOf(RefineProgress("Preparing your preview…")) }
    var preview by remember { mutableStateOf<RefinePreview?>(null) }
    var issue by remember { mutableStateOf<PreviewIssue?>(null) }
    var applying by remember { mutableStateOf(false) }
    var applyError by remember { mutableStateOf<String?>(null) }
    val sort by sorter.state.collectAsState()
    val scope = rememberCoroutineScope()
    val focus = LocalFocusManager.current

    LaunchedEffect(folderNameState.text.toString(), promptState.text.toString()) {
        issue = null
    }

    fun startPreview() {
        focus.clearFocus()
        status = RefineProgress("Preparing your preview…")
        issue = null
        previewing = true
    }

    fun goBack() {
        preview = null
        applyError = null
    }

    LaunchedEffect(request, previewing) {
        if (!previewing) return@LaunchedEffect
        val folderName = folderNameState.text.toString()
        val prompt = promptState.text.toString()
        val needsCloudProvider = refresh != null || editPrompt != null || mode == RefineMode.CREATE_CATEGORY
        if (needsCloudProvider && !settingsStore.state.value.isConfigured()) {
            issue = PreviewIssue("Set up a decision provider to match apps to your description.", needsSettings = true)
        } else {
            try {
                preview =
                    when {
                        refresh != null -> {
                            refiner.previewRefreshUserCategory(refresh.folder) { status = it }
                        }

                        editPrompt != null -> {
                            refiner.previewEditUserCategoryQuery(editPrompt.folder, prompt.trim()) { status = it }
                        }

                        mode == RefineMode.CREATE_CATEGORY -> {
                            refiner.previewCreateUserCategory(folderName.trim(), prompt.trim()) { status = it }
                        }

                        else -> {
                            refiner.preview(prompt.trim(), mode) { status = it }
                        }
                    }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val rejected = (e as? DecisionException)?.httpCode in setOf(401, 403)
                val missing = e is IllegalStateException && e.message?.startsWith("Configure a decision provider in Settings") == true
                issue = PreviewIssue(e.message ?: "Could not preview changes. Try again.", needsSettings = rejected || missing)
            }
        }
        previewing = false
    }

    val previewBack = refresh == null && preview != null
    ModalBottomSheet(
        onDismissRequest = { if (!applying) onDismiss() },
        sheetState = rememberFullSheetState(canDismiss = !applying),
        sheetGesturesEnabled = !applying,
        shape = SheetShape,
        properties = ModalBottomSheetProperties(shouldDismissOnBackPress = !applying && !previewBack),
    ) {
        BackHandler(enabled = previewBack) { if (!applying) goBack() }
        AnimatedContent(
            targetState = preview,
            modifier = Modifier.fillMaxWidth().fillMaxHeight(0.92f),
            transitionSpec = expressiveTransition(),
            label = "Refine prompt and preview",
        ) { candidate ->
            if (candidate == null) {
                RefineInput(
                    refresh = refresh,
                    editPrompt = editPrompt,
                    library = library,
                    mode = mode,
                    folderNameState = folderNameState,
                    promptState = promptState,
                    suggestions = remember(mode, library, installed) { examplePrompts(mode, library, installed) },
                    progress = status.takeIf { previewing },
                    issue = issue,
                    onMode = {
                        mode = it
                        issue = null
                    },
                    onPreview = ::startPreview,
                    onCancel = onDismiss,
                    onOpenSettings = {
                        val prompt = promptState.text.toString()
                        val folderName = folderNameState.text.toString()
                        onOpenSettings(
                            refresh
                                ?: editPrompt?.copy(query = prompt)
                                ?: RefineRequest.Prompt(mode, prompt, folderName),
                        )
                    },
                )
            } else {
                PreviewContent(
                    preview = candidate,
                    existingFolder = refresh?.folder ?: editPrompt?.folder,
                    canGoBack = refresh == null,
                    library = library,
                    installed = installed,
                    sorting = sort is Sorter.State.Running,
                    applying = applying,
                    applyError = applyError,
                    onBack = if (refresh == null) ::goBack else onDismiss,
                    onApply = { selected ->
                        if (!applying && sorter.state.value !is Sorter.State.Running) {
                            applying = true
                            applyError = null
                            scope.launch {
                                try {
                                    withContext(Dispatchers.IO) { refiner.commit(candidate, selected) }
                                    onDismiss()
                                } catch (e: CancellationException) {
                                    throw e
                                } catch (e: Exception) {
                                    applyError = e.message ?: "Could not apply changes. Try again."
                                } finally {
                                    applying = false
                                }
                            }
                        }
                    },
                )
            }
        }
    }
}

@Composable
private fun RefineInput(
    refresh: RefineRequest.Refresh?,
    editPrompt: RefineRequest.EditPrompt?,
    library: Library,
    mode: RefineMode,
    folderNameState: TextFieldState,
    promptState: TextFieldState,
    suggestions: List<Pair<String, String>>,
    progress: RefineProgress?,
    issue: PreviewIssue?,
    onMode: (RefineMode) -> Unit,
    onPreview: () -> Unit,
    onCancel: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    val folderName = folderNameState.text.toString()
    val prompt = promptState.text.toString()
    val creating = refresh == null && editPrompt == null && mode == RefineMode.CREATE_CATEGORY
    val duplicateName = creating && folderName.isNotBlank() && library.hasCategoryNameIgnoreCase(folderName.trim())
    val canPreview = progress == null && prompt.isNotBlank() && (!creating || (folderName.isNotBlank() && !duplicateName))
    val listState = rememberLazyListState()

    Column(Modifier.fillMaxSize()) {
        LazyColumn(
            state = listState,
            modifier =
                Modifier
                    .weight(1f)
                    .progressiveScrollEdgeBlur(listState.canScrollBackward, listState.canScrollForward),
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            item("heading") {
                when {
                    refresh != null -> {
                        SheetHeading(
                            "Saved prompt",
                            "Refresh “${refresh.folder}”",
                            "Review a fresh match before changing this folder.",
                        )
                    }

                    editPrompt != null -> {
                        SheetHeading(
                            "Saved prompt",
                            "Edit “${editPrompt.folder}”",
                            "Update what belongs in this folder and review the new match.",
                        )
                    }

                    mode == RefineMode.REFINE -> {
                        SheetHeading(
                            "Make it yours",
                            "Refine your library",
                            "Describe what should change. You'll review it before anything is applied.",
                        )
                    }

                    else -> {
                        SheetHeading(
                            "Make it yours",
                            "Create a folder",
                            "Name your folder and describe which apps belong in it. They stay in their automatic folders too.",
                        )
                    }
                }
            }
            if (refresh == null && editPrompt == null) {
                item("mode") {
                    ConnectedChoiceRow(
                        RefineMode.entries,
                        mode,
                        onMode,
                        label = { if (it == RefineMode.REFINE) "Refine" else "Create folder" },
                        enabled = progress == null,
                    )
                }
            }
            if (creating) {
                item("folder-name") {
                    OutlinedTextField(
                        state = folderNameState,
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text("Folder name") },
                        placeholder = { Text("e.g. Travel") },
                        shape = PanelShape,
                        enabled = progress == null,
                        lineLimits = TextFieldLineLimits.SingleLine,
                        isError = duplicateName,
                        supportingText =
                            if (duplicateName) {
                                { Text("A folder with this name already exists.") }
                            } else {
                                null
                            },
                        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words),
                    )
                }
            }
            if (refresh == null) {
                item("prompt") {
                    OutlinedTextField(
                        state = promptState,
                        modifier = Modifier.fillMaxWidth(),
                        label = {
                            Text(
                                if (editPrompt == null && mode == RefineMode.REFINE) {
                                    "What should change?"
                                } else {
                                    "What belongs in the folder?"
                                },
                            )
                        },
                        shape = PanelShape,
                        enabled = progress == null,
                        lineLimits = TextFieldLineLimits.MultiLine(minHeightInLines = 3, maxHeightInLines = 6),
                        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                    )
                }
                if (editPrompt == null) {
                    item("examples") {
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            SectionLabel("Try an example")
                            FlexBox(
                                config = {
                                    wrap(FlexWrap.Wrap)
                                    gap(8.dp)
                                },
                            ) {
                                suggestions.forEach { (label, example) ->
                                    SuggestionChip(
                                        onClick = {
                                            if (mode == RefineMode.CREATE_CATEGORY) folderNameState.setTextAndPlaceCursorAtEnd(label)
                                            promptState.setTextAndPlaceCursorAtEnd(example)
                                        },
                                        label = { Text(label) },
                                        enabled = progress == null,
                                    )
                                }
                            }
                        }
                    }
                }
            } else {
                item("saved-prompt") {
                    NoticeCard("Match apps to", refresh.query)
                }
            }
            issue?.let { failure ->
                item("issue") {
                    NoticeCard(
                        title = if (failure.needsSettings) "Check your decision provider" else "Couldn't make a preview",
                        message = failure.message.errorSummary(),
                        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                        error = !failure.needsSettings,
                        actions =
                            if (failure.needsSettings) {
                                { FilledTonalButton(onClick = onOpenSettings, shapes = ButtonDefaults.shapes()) { Text("Open Settings") } }
                            } else {
                                null
                            },
                    )
                }
            }
        }
        if (progress != null) {
            Column(
                Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 10.dp).semantics { liveRegion = LiveRegionMode.Polite },
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(progress.step, style = MaterialTheme.typography.titleSmall)
                    if (progress.total > 0) {
                        val batchSuffix =
                            if (progress.totalBatches > 1) {
                                " · ${progress.doneBatches}/${progress.totalBatches} batches"
                            } else {
                                ""
                            }
                        Text(
                            "${progress.done} of ${progress.total} apps$batchSuffix",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                if (progress.total > 0 && progress.done > 0) {
                    LinearWavyProgressIndicator(
                        progress = { (progress.done.toFloat() / progress.total).coerceIn(0f, 1f) },
                        modifier = Modifier.fillMaxWidth(),
                    )
                } else {
                    LinearWavyProgressIndicator(modifier = Modifier.fillMaxWidth())
                }
                progress.detail?.let { detail ->
                    Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        SheetActionFooter {
            TextButton(onClick = onCancel, shapes = ButtonDefaults.shapes()) { Text("Cancel") }
            Button(onClick = onPreview, enabled = canPreview, shapes = ButtonDefaults.shapes()) {
                Text(if (refresh != null && issue != null) "Retry preview" else "Preview changes")
            }
        }
    }
}

@Composable
private fun PreviewContent(
    preview: RefinePreview,
    existingFolder: String?,
    canGoBack: Boolean,
    library: Library,
    installed: Map<String, App>,
    sorting: Boolean,
    applying: Boolean,
    applyError: String?,
    onBack: () -> Unit,
    onApply: (Set<CandidateApp>) -> Unit,
) {
    val (confident, borderline) = remember(preview) { preview.moves.distinct().partition(CandidateApp::selectedByDefault) }
    val defaults = remember(confident) { confident.toSet() }
    var selected by remember(preview) { mutableStateOf(defaults) }
    val base = preview.diff?.base ?: library
    val proposed =
        remember(preview, selected) {
            preview.diff?.let { diff -> diff.apply(diff.base) { it in selected } }
                ?: preview.proposedLibrary
        }
    val changes = remember(base, proposed, preview) { folderChanges(base, proposed, preview.renamedCategories) }
    val formerMembers = existingFolder?.let { name -> base.userCategories.find { it.name == name }?.apps }.orEmpty()
    val removedMembers =
        remember(formerMembers, proposed, existingFolder, installed) {
            val remaining =
                proposed.userCategories
                    .find { it.name == existingFolder }
                    ?.apps
                    .orEmpty()
            (formerMembers - remaining).sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { installed[it]?.label ?: it })
        }
    val message =
        when {
            applyError != null -> applyError.errorSummary()
            base != library -> "Your library changed. Go back and generate a new preview."
            sorting -> "Wait for sorting to finish before applying changes."
            proposed == base -> "No changes to apply with this selection."
            else -> null
        }
    val canApply = !applying && !sorting && base == library && proposed != base
    val title =
        when {
            existingFolder != null -> "Update “$existingFolder”"
            selected == defaults -> preview.summary
            else -> "Review your changes"
        }
    val overlapTarget = preview.createdUserCategoryQuery?.first

    fun toggle(
        move: CandidateApp,
        checked: Boolean,
    ) {
        selected = if (checked) selected + move else selected - move
    }

    Column(Modifier.fillMaxSize()) {
        LazyColumn(
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap),
        ) {
            item("summary") {
                Column(Modifier.padding(bottom = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    val count =
                        (confident.size + borderline.size)
                            .takeIf {
                                it > 0
                            }?.let { "${selected.size} of $it app suggestions selected" }
                    SheetHeading("Preview changes", title, count)
                    val colors = MaterialTheme.colorScheme
                    StatusPill(
                        if (preview.usedCloud) "Decision model" else "On-device · 0 cloud tokens",
                        colors.tertiaryContainer,
                        colors.onTertiaryContainer,
                    )
                    if (preview.mode == RefineMode.CREATE_CATEGORY) {
                        Text("This won't move apps out of their automatic folders.", style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
            if (changes.isNotEmpty()) item("folder-changes") { FolderDiffChips(changes) }
            if (confident.isNotEmpty()) {
                item("confident-heading") { SectionLabel("Suggested apps", Modifier.padding(top = 8.dp)) }
                itemsIndexed(confident) { index, move ->
                    MoveRow(
                        move = move,
                        app = installed[move.appKey],
                        checked = move in selected,
                        formerMembers = formerMembers,
                        overlapTarget = overlapTarget,
                        enabled = !applying,
                        shapes = ListItemDefaults.segmentedShapes(index, confident.size),
                    ) { toggle(move, it) }
                }
            }
            if (borderline.isNotEmpty()) {
                item("borderline-heading") {
                    Column(Modifier.padding(top = 10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        SectionLabel("Also consider")
                        Text("Less certain matches. Select any you'd like to include.", style = MaterialTheme.typography.bodyMedium)
                    }
                }
                itemsIndexed(borderline) { index, move ->
                    MoveRow(
                        move = move,
                        app = installed[move.appKey],
                        checked = move in selected,
                        formerMembers = formerMembers,
                        overlapTarget = overlapTarget,
                        enabled = !applying,
                        shapes = ListItemDefaults.segmentedShapes(index, borderline.size),
                    ) { toggle(move, it) }
                }
            }
            if (removedMembers.isNotEmpty()) {
                item("removed-heading") { SectionLabel("No longer in this folder", Modifier.padding(top = 10.dp)) }
                items(removedMembers, key = { "removed:$it" }) { key ->
                    val app = installed[key]
                    Row(
                        Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        MoveIcon(app)
                        Text(app?.label ?: key.substringBefore('/'), style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
        }
        if (message != null) {
            Text(
                message,
                Modifier.padding(horizontal = 20.dp, vertical = 8.dp).semantics { liveRegion = LiveRegionMode.Polite },
                color = if (applyError != null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodyMedium,
            )
        }
        SheetActionFooter {
            TextButton(onClick = onBack, enabled = !applying) { Text(if (canGoBack) "Back" else "Cancel") }
            Button(onClick = { onApply(selected) }, enabled = canApply, shapes = ButtonDefaults.shapes()) {
                Text(if (applying) "Applying…" else "Apply changes")
            }
        }
    }
}

@Composable
private fun MoveRow(
    move: CandidateApp,
    app: App?,
    checked: Boolean,
    formerMembers: Set<String>,
    overlapTarget: String?,
    enabled: Boolean,
    shapes: ListItemShapes,
    onChecked: (Boolean) -> Unit,
) {
    val route =
        when {
            move.fromCategory != null -> "${move.fromCategory} → ${move.toCategory}"
            move.appKey in formerMembers -> "Keep in ${move.toCategory}"
            move.toCategory == overlapTarget -> "Add to ${move.toCategory}"
            else -> "Not categorized → ${move.toCategory}"
        }
    val container = MaterialTheme.colorScheme.surfaceContainerHigh
    SegmentedListItem(
        checked = checked,
        onCheckedChange = onChecked,
        shapes = shapes,
        modifier = Modifier.fillMaxWidth(),
        enabled = enabled,
        leadingContent = { MoveIcon(app) },
        trailingContent = { Checkbox(checked = checked, onCheckedChange = null, enabled = enabled) },
        supportingContent = {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(route)
                move.score?.let { StatusPill("${percentage(it)} confidence") }
            }
        },
        colors = ListItemDefaults.segmentedColors(containerColor = container, disabledContainerColor = container),
    ) { Text(move.label) }
}

@Composable
private fun MoveIcon(app: App?) {
    if (app == null) {
        Box(Modifier.size(36.dp), contentAlignment = Alignment.Center) { Symbol(R.drawable.ic_widgets) }
    } else {
        AppIcon(app, 36.dp, description = null)
    }
}

private enum class FolderChangeKind { ADDED, REMOVED, RENAMED }

private data class FolderChange(
    val kind: FolderChangeKind,
    val text: String,
)

private fun folderChanges(
    before: Library,
    after: Library,
    renames: List<Pair<String, String>>,
): List<FolderChange> {
    val old = before.allCategories.map { it.name }.toSet()
    val new = after.allCategories.map { it.name }.toSet()
    val renamed = renames.filter { (from, to) -> from in old && to in new }
    return buildList {
        (new - old - renamed.map { it.second }.toSet()).forEach { add(FolderChange(FolderChangeKind.ADDED, "Added · $it")) }
        (old - new - renamed.map { it.first }.toSet()).forEach { add(FolderChange(FolderChangeKind.REMOVED, "Removed · $it")) }
        renamed.forEach { (from, to) -> add(FolderChange(FolderChangeKind.RENAMED, "Renamed · $from → $to")) }
    }
}

@Composable
private fun FolderDiffChips(changes: List<FolderChange>) {
    val colors = MaterialTheme.colorScheme
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        SectionLabel("Folder changes")
        FlexBox(
            config = {
                wrap(FlexWrap.Wrap)
                gap(6.dp)
            },
        ) {
            changes.forEach { change ->
                when (change.kind) {
                    FolderChangeKind.ADDED -> StatusPill(change.text, colors.primaryContainer, colors.onPrimaryContainer)
                    FolderChangeKind.REMOVED -> StatusPill(change.text, colors.errorContainer, colors.onErrorContainer)
                    FolderChangeKind.RENAMED -> StatusPill(change.text)
                }
            }
        }
    }
}

private fun examplePrompts(
    mode: RefineMode,
    library: Library,
    installed: Map<String, App>,
): List<Pair<String, String>> {
    if (mode == RefineMode.CREATE_CATEGORY) {
        return listOf(
            "Travel" to "Apps for booking trips, finding places, and getting around while traveling",
            "Focus" to "Apps I use for focused work, planning, and taking notes",
            "Reading" to "Apps for reading books, articles, and newsletters",
        )
    }
    val source = library.categories.firstOrNull { category -> category.apps.any(installed::containsKey) }
    val exampleApp = source?.apps?.firstNotNullOfOrNull(installed::get)
    val target = library.categories.firstOrNull { it.name != source?.name }
    return buildList {
        if (source != null) add("Rename a folder" to "Rename ${source.name} to ${source.name} apps")
        if (exampleApp != null && target != null) add("Move an app" to "Move ${exampleApp.label} to ${target.name}")
        add("Group by purpose" to "Move language-learning apps into a new Languages folder")
    }
}
