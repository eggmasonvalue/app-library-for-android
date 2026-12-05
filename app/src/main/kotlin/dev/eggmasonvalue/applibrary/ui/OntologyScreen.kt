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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.IconButton
import androidx.compose.material3.LargeFlexibleTopAppBar
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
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
                    TextButton(onClick = { confirmReset = true }, enabled = !saving) {
                        Symbol(R.drawable.ic_restart_alt, modifier = Modifier.size(18.dp))
                        Text("Reset", Modifier.padding(start = 6.dp))
                    }
                },
                scrollBehavior = scroll,
            )
        },
        bottomBar = {
            Column(Modifier.windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom))) {
                issue?.let {
                    NoticeCard(
                        "Could not update ontology",
                        it,
                        modifier = Modifier.padding(horizontal = 16.dp).semantics { liveRegion = LiveRegionMode.Polite },
                        error = true,
                    )
                }
                ActionFooter {
                    FilledTonalButton(onClick = { save(false) }, enabled = !saving) { Text("Save") }
                    Button(onClick = { save(true) }, enabled = !saving && !sortRunning) {
                        Text(if (saving) "Saving…" else "Save & Sort")
                    }
                }
            }
        },
    ) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item("synthesis") {
                SynthesisCard(
                    draft,
                    enabled = !saving,
                    onSplitSize = { update(draft.copy(minSplitSize = it)) },
                    onFolderSize = { update(draft.copy(minFolderSize = it)) },
                )
            }
            item("domains-label") { SectionLabel("Parent domains", Modifier.padding(start = 4.dp, top = 8.dp)) }
            items(draft.domains, key = { "domain:${it.id}" }) { domain ->
                DomainCard(
                    domain,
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
                    modifier = Modifier.fillMaxWidth(),
                    enabled = !saving,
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
                TextButton(onClick = {
                    confirmReset = false
                    persist(store::resetToDefault) { draft = store.state.value }
                }) { Text("Reset") }
            },
            dismissButton = { TextButton(onClick = { confirmReset = false }) { Text("Cancel") } },
        )
    }
    if (confirmDiscard) {
        AlertDialog(
            onDismissRequest = { confirmDiscard = false },
            title = { Text("Discard unsaved edits?") },
            text = { Text("Your saved ontology will stay as it was.") },
            confirmButton = {
                TextButton(onClick = {
                    confirmDiscard = false
                    onBack()
                }) { Text("Discard") }
            },
            dismissButton = { TextButton(onClick = { confirmDiscard = false }) { Text("Keep editing") } },
        )
    }
}

@Composable
private fun DomainCard(
    domain: DomainSpec,
    editable: Boolean,
    onEditDomain: () -> Unit,
    onEditLeaf: (String?) -> Unit,
    onDomainEnabled: (Boolean) -> Unit,
    onLeafEnabled: (LeafSpec, Boolean) -> Unit,
) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    val leafCount = domain.leaves.size
    val enabledLeaves = domain.leaves.count { it.enabled }
    Surface(shape = PanelShape, color = MaterialTheme.colorScheme.surfaceContainerLow) {
        Column(Modifier.fillMaxWidth()) {
            Row(Modifier.padding(start = 4.dp, end = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { expanded = !expanded }) { ExpandSymbol(expanded, domain.name) }
                EntryLabel(
                    name = domain.name,
                    pinned = domain.pinned,
                    summary = if (leafCount == 0) "No subcategories" else "$enabledLeaves of $leafCount subcategories enabled",
                    editable = editable,
                    onEdit = onEditDomain,
                    modifier = Modifier.weight(1f),
                )
                EnabledSwitch(domain.name, domain.enabled, editable, onDomainEnabled)
            }
            ExpandableContent(expanded) {
                Column(Modifier.padding(start = 20.dp, end = 12.dp, bottom = 6.dp)) {
                    domain.leaves.forEach { leaf ->
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            EntryLabel(leaf.name, leaf.pinned, null, editable, { onEditLeaf(leaf.id) }, Modifier.weight(1f))
                            EnabledSwitch(leaf.name, leaf.enabled, editable) { onLeafEnabled(leaf, it) }
                        }
                    }
                    TextButton(onClick = { onEditLeaf(null) }, enabled = editable) { Text("+ Add subcategory") }
                }
            }
        }
    }
}

@Composable
private fun EntryLabel(
    name: String,
    pinned: Boolean,
    summary: String?,
    editable: Boolean,
    onEdit: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier
            .clickable(enabled = editable, role = Role.Button, onClickLabel = "Edit $name", onClick = onEdit)
            .padding(horizontal = 8.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(name, style = if (summary == null) MaterialTheme.typography.bodyLarge else MaterialTheme.typography.titleMedium)
            summary?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            if (pinned) {
                StatusPill("Pinned", MaterialTheme.colorScheme.tertiaryContainer, MaterialTheme.colorScheme.onTertiaryContainer)
            }
        }
        Symbol(R.drawable.ic_edit, modifier = Modifier.size(16.dp))
    }
}

@Composable
private fun EnabledSwitch(
    name: String,
    checked: Boolean,
    enabled: Boolean,
    onChange: (Boolean) -> Unit,
) {
    Switch(
        checked = checked,
        onCheckedChange = onChange,
        enabled = enabled,
        modifier = Modifier.semantics { contentDescription = "$name enabled" },
    )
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
            ) { Text("−", style = MaterialTheme.typography.titleLarge) }
            Text("$value", style = MaterialTheme.typography.titleMedium)
            FilledTonalIconButton(
                onClick = { onChange(value + 1) },
                enabled = enabled && value < Int.MAX_VALUE,
                modifier = Modifier.semantics { contentDescription = "Increase $title" },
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
    var entry by remember(target) { mutableStateOf(current ?: LeafSpec("", "", "", "", emptyList())) }
    var examples by remember(target) { mutableStateOf(entry.examples.joinToString(", ")) }
    var issue by remember { mutableStateOf<String?>(null) }
    var confirmDelete by remember { mutableStateOf(false) }
    val noun = if (target is EditTarget.Domain) "domain" else "subcategory"
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberFullSheetState(),
        shape = SheetShape,
    ) {
        Column(Modifier.fillMaxHeight(0.92f)) {
            Column(
                Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                SheetHeading(
                    label = parent?.let { "Subcategory of $it" } ?: "Parent domain",
                    title = if (current == null) "Add $noun" else "Edit $noun",
                )
                OutlinedTextField(
                    value = entry.name,
                    onValueChange = {
                        entry = entry.copy(name = it)
                        issue = null
                    },
                    label = { Text("Name") },
                    modifier = Modifier.fillMaxWidth(),
                    shape = PanelShape,
                    singleLine = true,
                )
                OutlinedTextField(
                    value = entry.what,
                    onValueChange = { entry = entry.copy(what = it) },
                    label = { Text("What belongs") },
                    modifier = Modifier.fillMaxWidth(),
                    shape = PanelShape,
                    minLines = 2,
                )
                OutlinedTextField(
                    value = entry.notFor,
                    onValueChange = { entry = entry.copy(notFor = it) },
                    label = { Text("Not for") },
                    modifier = Modifier.fillMaxWidth(),
                    shape = PanelShape,
                    minLines = 2,
                )
                OutlinedTextField(
                    value = examples,
                    onValueChange = { examples = it },
                    label = { Text("Examples") },
                    supportingText = { Text("Separate app names with commas.") },
                    modifier = Modifier.fillMaxWidth(),
                    shape = PanelShape,
                )
                EditorSwitch("Enabled", "Include this $noun when sorting.", entry.enabled) {
                    entry = entry.copy(enabled = it)
                    issue = null
                }
                EditorSwitch("Always keep separate", "Keep this folder even if it has only a few apps.", entry.pinned) {
                    entry = entry.copy(pinned = it)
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
            ActionFooter {
                if (current != null) {
                    TextButton(onClick = { confirmDelete = true }) { Text("Delete", color = MaterialTheme.colorScheme.error) }
                } else {
                    TextButton(onClick = onDismiss) { Text("Cancel") }
                }
                Button(onClick = {
                    issue =
                        onChange(
                            entry.copy(
                                name = entry.name.trim(),
                                what = entry.what.trim(),
                                notFor = entry.notFor.trim(),
                                examples =
                                    examples
                                        .split(',')
                                        .map { it.trim() }
                                        .filter { it.isNotEmpty() }
                                        .distinct(),
                            ),
                        )
                }, enabled = entry.name.isNotBlank()) { Text(if (current == null) "Add $noun" else "Done") }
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
                    TextButton(onClick = {
                        confirmDelete = false
                        issue = onChange(null)
                    }) { Text("Delete", color = MaterialTheme.colorScheme.error) }
                },
                dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Cancel") } },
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
