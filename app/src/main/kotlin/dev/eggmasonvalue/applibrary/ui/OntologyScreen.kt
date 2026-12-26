@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)

package dev.eggmasonvalue.applibrary.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FlexibleBottomAppBar
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LargeFlexibleTopAppBar
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.ListItemShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import dev.eggmasonvalue.applibrary.R
import dev.eggmasonvalue.applibrary.library.DomainSpec
import dev.eggmasonvalue.applibrary.library.LeafSpec
import dev.eggmasonvalue.applibrary.library.Ontology
import dev.eggmasonvalue.applibrary.library.OntologyStore
import dev.eggmasonvalue.applibrary.library.uniqueSlug
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val OntologySaver = Saver<Ontology, String>(save = { it.toJson() }, restore = { Ontology.fromJson(it) })

@Composable
internal fun OntologyScreen(
    store: OntologyStore,
    sortRunning: Boolean,
    onBack: () -> Unit,
    onSaved: (Boolean) -> Unit,
) {
    var draft by rememberSaveable(stateSaver = OntologySaver) { mutableStateOf(store.state.value) }
    var editor by remember { mutableStateOf<EditTarget?>(null) }
    var confirmReset by remember { mutableStateOf(false) }
    var confirmDiscard by remember { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    var issue by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val scroll = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()

    fun attemptBack() {
        if (saving) return
        if (draft == store.state.value) onBack() else confirmDiscard = true
    }

    fun update(candidate: Ontology): String? {
        val error = candidate.validate().firstOrNull()
        if (error == null) {
            draft = candidate
            issue = null
        }
        return error
    }

    fun persist(
        write: () -> Unit,
        onSuccess: () -> Unit,
    ) {
        if (saving) return
        saving = true
        issue = null
        scope.launch {
            try {
                withContext(Dispatchers.IO) { write() }
                onSuccess()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                issue = e.message ?: "Could not save the ontology. Try again."
            } finally {
                saving = false
            }
        }
    }

    fun save(andSort: Boolean) {
        val latest = draft
        val error = latest.validate().firstOrNull()
        if (error != null) {
            issue = error
        } else {
            persist({ store.save(latest) }) { onSaved(andSort) }
        }
    }

    BackHandler(onBack = ::attemptBack)
    Scaffold(
        modifier = Modifier.nestedScroll(scroll.nestedScrollConnection),
        contentWindowInsets = WindowInsets.safeDrawing,
        topBar = {
            LargeFlexibleTopAppBar(
                title = { Text("Ontology") },
                subtitle = { Text("The rules behind your folders") },
                navigationIcon = { BackButton(::attemptBack, enabled = !saving) },
                actions = {
                    TextButton(onClick = { confirmReset = true }, enabled = !saving, shapes = ButtonDefaults.shapes()) {
                        Symbol(R.drawable.ic_restart_alt, modifier = Modifier.size(18.dp))
                        Text("Reset", Modifier.padding(start = 6.dp))
                    }
                },
                scrollBehavior = scroll,
            )
        },
        bottomBar = {
            Column {
                issue?.let {
                    NoticeCard(
                        "Could not update ontology",
                        it,
                        modifier =
                            Modifier
                                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))
                                .padding(horizontal = 16.dp)
                                .semantics { liveRegion = LiveRegionMode.Polite },
                        error = true,
                    )
                }
                FlexibleBottomAppBar(
                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                    windowInsets = WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom),
                ) {
                    FilledTonalButton(onClick = { save(false) }, enabled = !saving, shapes = ButtonDefaults.shapes()) { Text("Save") }
                    Button(onClick = { save(true) }, enabled = !saving && !sortRunning, shapes = ButtonDefaults.shapes()) {
                        Text(if (saving) "Saving…" else "Save & Sort")
                    }
                }
            }
        },
    ) { padding ->
        val listState = rememberLazyListState()
        LazyColumn(
            state = listState,
            modifier =
                Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .consumeWindowInsets(padding)
                    .progressiveScrollEdgeBlur(listState.canScrollBackward, listState.canScrollForward),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap),
        ) {
            item("synthesis") {
                SynthesisCard(
                    draft,
                    enabled = !saving,
                    onSplitSize = { update(draft.copy(minSplitSize = it)) },
                    onFolderSize = { update(draft.copy(minFolderSize = it)) },
                )
            }
            item("domains-label") { SectionLabel("Parent domains", Modifier.padding(start = 4.dp, top = 16.dp, bottom = 8.dp)) }
            itemsIndexed(draft.domains, key = { _, domain -> "domain:${domain.id}" }) { index, domain ->
                DomainGroup(
                    domain = domain,
                    shapes = ListItemDefaults.segmentedShapes(index, draft.domains.size),
                    editable = !saving,
                    onEditDomain = { editor = EditTarget.Domain(domain.id) },
                    onEditLeaf = { editor = EditTarget.Leaf(domain.id, it) },
                    onDomainEnabled = { enabled ->
                        issue = update(draft.withEntry(EditTarget.Domain(domain.id), domain.asEntry().copy(enabled = enabled)))
                    },
                    onLeafEnabled = { leaf, enabled ->
                        issue = update(draft.withEntry(EditTarget.Leaf(domain.id, leaf.id), leaf.copy(enabled = enabled)))
                    },
                )
            }
            item("add-domain") {
                FilledTonalButton(
                    onClick = { editor = EditTarget.Domain(null) },
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                    enabled = !saving,
                    shapes = ButtonDefaults.shapes(),
                ) { Text("+ Add domain") }
            }
        }
    }
    editor?.let { target ->
        EntryEditorSheet(
            target = target,
            current = draft.entry(target),
            parent = (target as? EditTarget.Leaf)?.let { t -> draft.domains.find { it.id == t.domainId }?.name },
            onDismiss = { editor = null },
            onChange = { entry ->
                val error = update(draft.withEntry(target, entry))
                if (error == null) editor = null
                error
            },
        )
    }
    if (confirmReset) {
        AlertDialog(
            onDismissRequest = { confirmReset = false },
            title = { Text("Reset to defaults?") },
            text = {
                Text(
                    "This replaces your saved ontology and discards any unsaved edits. Your current folders stay until you sort again.",
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmReset = false
                        persist(store::resetToDefault) { draft = store.state.value }
                    },
                    shapes = ButtonDefaults.shapes(),
                ) { Text("Reset") }
            },
            dismissButton = {
                TextButton(onClick = { confirmReset = false }, shapes = ButtonDefaults.shapes()) { Text("Cancel") }
            },
        )
    }
    if (confirmDiscard) {
        AlertDialog(
            onDismissRequest = { confirmDiscard = false },
            title = { Text("Discard unsaved edits?") },
            text = { Text("Your saved ontology will stay as it was.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmDiscard = false
                        onBack()
                    },
                    shapes = ButtonDefaults.shapes(),
                ) { Text("Discard") }
            },
            dismissButton = {
                TextButton(onClick = { confirmDiscard = false }, shapes = ButtonDefaults.shapes()) { Text("Keep editing") }
            },
        )
    }
}

@Composable
private fun DomainGroup(
    domain: DomainSpec,
    shapes: ListItemShapes,
    editable: Boolean,
    onEditDomain: () -> Unit,
    onEditLeaf: (String?) -> Unit,
    onDomainEnabled: (Boolean) -> Unit,
    onLeafEnabled: (LeafSpec, Boolean) -> Unit,
) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    val leafCount = domain.leaves.size
    val enabledLeaves = domain.leaves.count { it.enabled }
    Column {
        OntologyEntryRow(
            entry = domain.asEntry(),
            shapes = shapes,
            editable = editable,
            onEdit = onEditDomain,
            onEnabledChange = onDomainEnabled,
            summary = if (leafCount == 0) "No subcategories" else "$enabledLeaves of $leafCount subcategories enabled",
            leadingContent = {
                IconButton(onClick = { expanded = !expanded }, shapes = IconButtonDefaults.shapes()) {
                    ExpandSymbol(expanded, domain.name)
                }
            },
        )
        ExpandableContent(expanded) {
            Column(Modifier.padding(start = 16.dp, top = 8.dp, bottom = 6.dp)) {
                Column(verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)) {
                    domain.leaves.forEachIndexed { index, leaf ->
                        OntologyEntryRow(
                            entry = leaf,
                            shapes = ListItemDefaults.segmentedShapes(index, leafCount),
                            editable = editable,
                            onEdit = { onEditLeaf(leaf.id) },
                            onEnabledChange = { onLeafEnabled(leaf, it) },
                        )
                    }
                }
                TextButton(onClick = { onEditLeaf(null) }, enabled = editable, shapes = ButtonDefaults.shapes()) {
                    Text("+ Add subcategory")
                }
            }
        }
    }
}

@Composable
private fun OntologyEntryRow(
    entry: LeafSpec,
    shapes: ListItemShapes,
    editable: Boolean,
    onEdit: () -> Unit,
    onEnabledChange: (Boolean) -> Unit,
    summary: String? = null,
    leadingContent: (@Composable () -> Unit)? = null,
) {
    val palette = MaterialTheme.colorScheme
    val container = if (summary == null) palette.surfaceContainerLow else palette.surfaceContainer
    SegmentedListItem(
        onClick = onEdit,
        shapes = shapes,
        modifier =
            Modifier.fillMaxWidth().semantics {
                role = Role.Button
                onClick(label = "Edit ${entry.name}", action = null)
            },
        enabled = editable,
        leadingContent = leadingContent,
        supportingContent =
            if (summary != null || entry.pinned) {
                {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        summary?.let { Text(it) }
                        if (entry.pinned) StatusPill("Pinned", palette.tertiaryContainer, palette.onTertiaryContainer)
                    }
                }
            } else {
                null
            },
        trailingContent = {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Symbol(R.drawable.ic_edit, modifier = Modifier.size(16.dp))
                Switch(
                    checked = entry.enabled,
                    onCheckedChange = onEnabledChange,
                    enabled = editable,
                    modifier = Modifier.semantics { contentDescription = "${entry.name} enabled" },
                )
            }
        },
        colors = ListItemDefaults.segmentedColors(containerColor = container, disabledContainerColor = container),
    ) {
        if (summary == null) Text(entry.name) else Text(entry.name, style = MaterialTheme.typography.titleMediumEmphasized)
    }
}

@Composable
private fun ExpandSymbol(
    expanded: Boolean,
    label: String?,
) {
    val rotation by animateFloatAsState(
        if (expanded) 180f else 0f,
        animationSpec = MaterialTheme.motionScheme.fastSpatialSpec(),
        label = "Expand chevron",
    )
    val action = if (expanded) "Collapse" else "Expand"
    Symbol(R.drawable.ic_expand_more, label?.let { "$action $it" }, Modifier.rotate(rotation))
}

@Composable
private fun ExpandableContent(
    expanded: Boolean,
    content: @Composable () -> Unit,
) {
    val motion = MaterialTheme.motionScheme
    AnimatedVisibility(
        visible = expanded,
        enter = expandVertically(motion.defaultSpatialSpec(), expandFrom = Alignment.Top) + fadeIn(motion.fastEffectsSpec()),
        exit = shrinkVertically(motion.fastSpatialSpec(), shrinkTowards = Alignment.Top) + fadeOut(motion.fastEffectsSpec()),
    ) { content() }
}

@Composable
private fun SynthesisCard(
    ontology: Ontology,
    enabled: Boolean,
    onSplitSize: (Int) -> Unit,
    onFolderSize: (Int) -> Unit,
) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    Surface(shape = PanelShape, color = MaterialTheme.colorScheme.surfaceContainer) {
        Column(Modifier.fillMaxWidth()) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .clickable(role = Role.Button, onClickLabel = if (expanded) "Collapse" else "Expand") {
                        expanded = !expanded
                    }.padding(16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("Synthesis settings", style = MaterialTheme.typography.titleMedium)
                    Text("Control when folders split or combine", style = MaterialTheme.typography.bodySmall)
                }
                ExpandSymbol(expanded, null)
            }
            ExpandableContent(expanded) {
                Column(Modifier.padding(start = 16.dp, end = 16.dp, bottom = 12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Stepper(
                        "Minimum split size",
                        "Split a domain when at least two unpinned subcategories each have this many apps.",
                        ontology.minSplitSize,
                        enabled,
                        onSplitSize,
                    )
                    Stepper(
                        "Minimum folder size",
                        "Smaller unpinned folders can be combined with a better-fitting folder.",
                        ontology.minFolderSize,
                        enabled,
                        onFolderSize,
                    )
                }
            }
        }
    }
}

@Composable
private fun Stepper(
    title: String,
    help: String,
    value: Int,
    enabled: Boolean,
    onChange: (Int) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(title, style = MaterialTheme.typography.titleSmall)
        Text(help, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            FilledTonalIconButton(
                onClick = { onChange(value - 1) },
                enabled = enabled && value > 1,
                modifier = Modifier.semantics { contentDescription = "Decrease $title" },
                shapes = IconButtonDefaults.shapes(),
            ) { Text("−", style = MaterialTheme.typography.titleLarge) }
            Text("$value", style = MaterialTheme.typography.titleMediumEmphasized)
            FilledTonalIconButton(
                onClick = { onChange(value + 1) },
                enabled = enabled && value < Int.MAX_VALUE,
                modifier = Modifier.semantics { contentDescription = "Increase $title" },
                shapes = IconButtonDefaults.shapes(),
            ) { Text("+", style = MaterialTheme.typography.titleLarge) }
        }
    }
}

private sealed interface EditTarget {
    val id: String?

    data class Domain(
        override val id: String?,
    ) : EditTarget

    data class Leaf(
        val domainId: String,
        override val id: String?,
    ) : EditTarget
}

@Composable
private fun EntryEditorSheet(
    target: EditTarget,
    current: LeafSpec?,
    parent: String?,
    onDismiss: () -> Unit,
    onChange: (LeafSpec?) -> String?,
) {
    val initial = remember(target) { current ?: LeafSpec("", "", "", "", emptyList()) }
    val nameState = remember(target) { TextFieldState(initial.name) }
    val whatState = remember(target) { TextFieldState(initial.what) }
    val notForState = remember(target) { TextFieldState(initial.notFor) }
    val examplesState = remember(target) { TextFieldState(initial.examples.joinToString(", ")) }
    var enabled by remember(target) { mutableStateOf(initial.enabled) }
    var pinned by remember(target) { mutableStateOf(initial.pinned) }
    var issue by remember { mutableStateOf<String?>(null) }
    var confirmDelete by remember { mutableStateOf(false) }
    val noun = if (target is EditTarget.Domain) "domain" else "subcategory"
    val editorScroll = rememberScrollState()
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberFullSheetState(),
        shape = SheetShape,
    ) {
        Column(Modifier.fillMaxHeight(0.92f)) {
            Column(
                Modifier
                    .weight(1f)
                    .progressiveScrollEdgeBlur(editorScroll.canScrollBackward, editorScroll.canScrollForward)
                    .verticalScroll(editorScroll)
                    .padding(horizontal = 20.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                SheetHeading(
                    label = parent?.let { "Subcategory of $it" } ?: "Parent domain",
                    title = if (current == null) "Add $noun" else "Edit $noun",
                )
                OutlinedTextField(
                    state = nameState,
                    label = { Text("Name") },
                    modifier = Modifier.fillMaxWidth(),
                    shape = PanelShape,
                    lineLimits = TextFieldLineLimits.SingleLine,
                )
                OutlinedTextField(
                    state = whatState,
                    label = { Text("What belongs") },
                    modifier = Modifier.fillMaxWidth(),
                    shape = PanelShape,
                    lineLimits = TextFieldLineLimits.MultiLine(minHeightInLines = 2),
                )
                OutlinedTextField(
                    state = notForState,
                    label = { Text("Not for") },
                    modifier = Modifier.fillMaxWidth(),
                    shape = PanelShape,
                    lineLimits = TextFieldLineLimits.MultiLine(minHeightInLines = 2),
                )
                OutlinedTextField(
                    state = examplesState,
                    label = { Text("Examples") },
                    supportingText = { Text("Separate app names with commas.") },
                    modifier = Modifier.fillMaxWidth(),
                    shape = PanelShape,
                )
                EditorSwitch("Enabled", "Include this $noun when sorting.", enabled) {
                    enabled = it
                    issue = null
                }
                EditorSwitch("Always keep separate", "Keep this folder even if it has only a few apps.", pinned) {
                    pinned = it
                }
            }
            issue?.let {
                Text(
                    it,
                    Modifier.padding(horizontal = 20.dp, vertical = 6.dp).semantics { liveRegion = LiveRegionMode.Polite },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.error,
                )
            }
            SheetActionFooter {
                if (current != null) {
                    TextButton(onClick = { confirmDelete = true }, shapes = ButtonDefaults.shapes()) {
                        Text("Delete", color = MaterialTheme.colorScheme.error)
                    }
                } else {
                    TextButton(onClick = onDismiss, shapes = ButtonDefaults.shapes()) { Text("Cancel") }
                }
                Button(
                    onClick = {
                        issue =
                            onChange(
                                initial.copy(
                                    name = nameState.text.toString().trim(),
                                    what = whatState.text.toString().trim(),
                                    notFor = notForState.text.toString().trim(),
                                    examples =
                                        examplesState.text
                                            .toString()
                                            .split(',')
                                            .map { it.trim() }
                                            .filter { it.isNotEmpty() }
                                            .distinct(),
                                    enabled = enabled,
                                    pinned = pinned,
                                ),
                            )
                    },
                    enabled = nameState.text.toString().isNotBlank(),
                    shapes = ButtonDefaults.shapes(),
                ) { Text(if (current == null) "Add $noun" else "Done") }
            }
        }
        if (confirmDelete && current != null) {
            AlertDialog(
                onDismissRequest = { confirmDelete = false },
                title = { Text("Delete “${current.name}”?") },
                text = {
                    Text(
                        if (target is EditTarget.Domain) {
                            "The domain and its subcategories will be removed when you save the ontology."
                        } else {
                            "This subcategory will be removed when you save the ontology."
                        },
                    )
                },
                confirmButton = {
                    TextButton(
                        onClick = {
                            confirmDelete = false
                            issue = onChange(null)
                        },
                        shapes = ButtonDefaults.shapes(),
                    ) { Text("Delete", color = MaterialTheme.colorScheme.error) }
                },
                dismissButton = {
                    TextButton(onClick = { confirmDelete = false }, shapes = ButtonDefaults.shapes()) { Text("Cancel") }
                },
            )
        }
    }
}

@Composable
private fun EditorSwitch(
    title: String,
    help: String,
    checked: Boolean,
    onChange: (Boolean) -> Unit,
) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            Text(help, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked, onChange, modifier = Modifier.semantics { contentDescription = title })
    }
}

private fun DomainSpec.asEntry() = LeafSpec(id, name, what, notFor, examples, pinned, enabled)

private fun Ontology.entry(target: EditTarget): LeafSpec? =
    when (target) {
        is EditTarget.Domain -> domains.find { it.id == target.id }?.asEntry()
        is EditTarget.Leaf -> domains.find { it.id == target.domainId }?.leaves?.find { it.id == target.id }
    }

private fun Ontology.withEntry(
    target: EditTarget,
    entry: LeafSpec?,
): Ontology {
    val id = target.id ?: uniqueSlug(requireNotNull(entry).name, domains.flatMap { listOf(it.id) + it.leaves.map(LeafSpec::id) }.toSet())
    return when (target) {
        is EditTarget.Domain -> {
            val old = domains.find { it.id == id }
            val domain =
                entry?.let {
                    DomainSpec(
                        id,
                        it.name,
                        it.what,
                        it.notFor,
                        it.examples,
                        it.pinned,
                        it.enabled,
                        old?.leaves.orEmpty(),
                    )
                }
            copy(domains = domains.replacing(old, domain))
        }

        is EditTarget.Leaf -> {
            copy(
                domains =
                    domains.map { domain ->
                        if (domain.id == target.domainId) {
                            domain.copy(leaves = domain.leaves.replacing(domain.leaves.find { it.id == id }, entry?.copy(id = id)))
                        } else {
                            domain
                        }
                    },
            )
        }
    }
}

private fun <T : Any> List<T>.replacing(
    old: T?,
    replacement: T?,
): List<T> = if (old == null) this + listOfNotNull(replacement) else mapNotNull { if (it == old) replacement else it }
