@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)

package dev.eggmasonvalue.applibrary.ui

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.CapturedAnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.CornerRounding
import androidx.compose.foundation.shape.PolygonShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ContainedLoadingIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FloatingToolbarDefaults
import androidx.compose.material3.FloatingToolbarExitDirection
import androidx.compose.material3.FloatingToolbarScrollBehavior
import androidx.compose.material3.HorizontalFloatingToolbar
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LargeFlexibleTopAppBar
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.PlainTooltip
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TooltipAnchorPosition
import androidx.compose.material3.TooltipBox
import androidx.compose.material3.TooltipDefaults
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberTooltipState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import dev.eggmasonvalue.applibrary.R
import dev.eggmasonvalue.applibrary.appLibrary
import dev.eggmasonvalue.applibrary.apps.App
import dev.eggmasonvalue.applibrary.apps.Icons
import dev.eggmasonvalue.applibrary.apps.hasUsageAccess
import dev.eggmasonvalue.applibrary.apps.installedApps
import dev.eggmasonvalue.applibrary.apps.usageScores
import dev.eggmasonvalue.applibrary.library.Library
import dev.eggmasonvalue.applibrary.library.RefineMode
import dev.eggmasonvalue.applibrary.library.Sorter
import dev.eggmasonvalue.applibrary.widget.Look
import dev.eggmasonvalue.applibrary.widget.Section
import dev.eggmasonvalue.applibrary.widget.WidgetSpec
import dev.eggmasonvalue.applibrary.widget.Widgets
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.concurrent.thread
import kotlin.math.roundToInt

/** The library and its editors; the application owns any background sort. */
class MainActivity : ComponentActivity() {
    private var usageAccess by mutableStateOf(false)
    private var notificationsAllowed by mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            AppTheme {
                Surface(Modifier.fillMaxSize()) {
                    AppLibraryScreen(usageAccess, notificationsAllowed) { notificationsAllowed = it }
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        usageAccess = hasUsageAccess()
        notificationsAllowed = hasNotificationPermission()
        appLibrary.sorter.placeNew()
        Widgets.draw(this)
        // Fill the panel's icon cache so the folder panel opens with its icons.
        val px = (PANEL_ICON_DP * resources.displayMetrics.density).roundToInt()
        thread { installedApps().forEach { Icons.get(this, it, px) } }
    }
}

private enum class Destination { HOME, SETTINGS, ONTOLOGY }

@Composable
private fun AppLibraryScreen(
    usageAccess: Boolean,
    notificationsAllowed: Boolean,
    onNotificationsChanged: (Boolean) -> Unit,
) {
    val app = LocalContext.current.appLibrary
    val library by app.store.state.collectAsState()
    val sort by app.sorter.state.collectAsState()
    val settings by app.settingsStore.state.collectAsState()
    var destination by rememberSaveable { mutableStateOf(Destination.HOME) }
    var pendingSort by rememberSaveable { mutableStateOf(false) }
    var refining by remember { mutableStateOf<RefineRequest?>(null) }
    val screenState = rememberSaveableStateHolder()

    fun openSettings(forSort: Boolean = false) {
        pendingSort = forSort
        destination = Destination.SETTINGS
    }

    fun requestSort() {
        if (app.sorter.state.value is Sorter.State.Running) return
        if (app.settingsStore.state.value
                .isConfigured()
        ) {
            app.sorter.sortAll()
        } else {
            openSettings(forSort = true)
        }
    }

    fun returnHome() {
        if (destination != Destination.HOME) screenState.removeState(destination.name)
        pendingSort = false
        destination = Destination.HOME
    }

    AnimatedContent(destination, transitionSpec = expressiveTransition(), label = "App Library navigation") { screen ->
        screenState.SaveableStateProvider(screen.name) {
            when (screen) {
                Destination.HOME -> {
                    val lib = library
                    val running = sort as? Sorter.State.Running
                    val failed = sort as? Sorter.State.Failed
                    val onOntology = { destination = Destination.ONTOLOGY }
                    val onSettings = { openSettings() }
                    when {
                        lib != null -> {
                            LibraryScreen(
                                lib,
                                sort,
                                usageAccess,
                                notificationsAllowed,
                                onNotificationsChanged = onNotificationsChanged,
                                refining = refining.takeIf { destination == Destination.HOME },
                                onRefine = { refining = it },
                                onRefineSettings = { request ->
                                    refining = request
                                    openSettings()
                                },
                                onSort = ::requestSort,
                                onOntology = onOntology,
                                onSettings = onSettings,
                            )
                        }

                        running?.full == true -> {
                            SortingScreen(running, app.sorter::cancel)
                        }

                        else -> {
                            WelcomeScreen(
                                configured = settings.isConfigured(),
                                usageAccess = usageAccess,
                                notificationsAllowed = notificationsAllowed,
                                onNotificationsChanged = onNotificationsChanged,
                                failure = failed,
                                onSettings = onSettings,
                                onOntology = onOntology,
                                onSort = ::requestSort,
                                onDismissFailure = app.sorter::dismissFailure,
                            )
                        }
                    }
                }

                Destination.SETTINGS -> {
                    SettingsScreen(
                        store = app.settingsStore,
                        pendingSort = pendingSort,
                        usageAccess = usageAccess,
                        notificationsAllowed = notificationsAllowed,
                        onNotificationsChanged = onNotificationsChanged,
                        onBack = ::returnHome,
                        onSaved = {
                            val shouldSort = pendingSort
                            returnHome()
                            if ((app.sorter.state.value as? Sorter.State.Failed)?.needsSettings == true &&
                                app.settingsStore.state.value
                                    .isConfigured()
                            ) {
                                app.sorter.dismissFailure()
                            }
                            if (shouldSort) requestSort()
                        },
                    )
                }

                Destination.ONTOLOGY -> {
                    OntologyScreen(
                        store = app.ontologyStore,
                        sortRunning = sort is Sorter.State.Running,
                        onBack = ::returnHome,
                        onSaved = { shouldSort ->
                            returnHome()
                            if (shouldSort) requestSort()
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun WelcomeScreen(
    configured: Boolean,
    usageAccess: Boolean,
    notificationsAllowed: Boolean,
    onNotificationsChanged: (Boolean) -> Unit,
    failure: Sorter.State.Failed?,
    onSettings: () -> Unit,
    onOntology: () -> Unit,
    onSort: () -> Unit,
    onDismissFailure: () -> Unit,
) {
    Box(Modifier.fillMaxSize().safeDrawingPadding(), contentAlignment = Alignment.Center) {
        Column(
            Modifier
                .widthIn(max = 520.dp)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Surface(
                    shape =
                        PolygonShape.star(
                            numPoints = 12,
                            innerRadiusRatio = 0.86f,
                            outerRounding = CornerRounding.fraction(0.6f),
                            innerRounding = CornerRounding.fraction(0.6f),
                        ),
                    color = MaterialTheme.colorScheme.tertiaryContainer,
                    contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
                ) {
                    Symbol(R.drawable.ic_widgets, modifier = Modifier.padding(18.dp).size(36.dp))
                }
                IconButton(onClick = onSettings, shapes = IconButtonDefaults.shapes()) {
                    Symbol(R.drawable.ic_settings, "Settings")
                }
            }
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SectionLabel("App Library")
                Text("A place for every app", style = MaterialTheme.typography.displaySmallEmphasized)
                Text(
                    "A decision model groups your apps by what they do. You can edit the ontology — the rules it sorts by — " +
                        "and put any folder on your Home screen.",
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            CapturedAnimatedVisibility(
                visible = failure != null,
                enter =
                    fadeIn(MaterialTheme.motionScheme.fastEffectsSpec()) + expandVertically(MaterialTheme.motionScheme.fastSpatialSpec()),
                exit =
                    fadeOut(MaterialTheme.motionScheme.fastEffectsSpec()) + shrinkVertically(MaterialTheme.motionScheme.fastSpatialSpec()),
            ) {
                if (failure != null) SortFailureCard(failure, onSettings, onDismissFailure)
            }
            SetupChecklistSection(
                usageAccess = usageAccess,
                notificationsAllowed = notificationsAllowed,
                onNotificationsChanged = onNotificationsChanged,
                apiConfigured = configured,
                onOpenSettings = onSettings,
            )
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                FilledTonalButton(onClick = onOntology, modifier = Modifier.fillMaxWidth(), shapes = ButtonDefaults.shapes()) {
                    Symbol(R.drawable.ic_account_tree, modifier = Modifier.size(18.dp))
                    Text("Edit ontology", Modifier.padding(start = 8.dp))
                }
                Button(
                    onClick = onSort,
                    modifier = Modifier.fillMaxWidth().heightIn(min = ButtonDefaults.MediumContainerHeight),
                    shapes = ButtonDefaults.shapesFor(ButtonDefaults.MediumContainerHeight),
                    contentPadding = ButtonDefaults.contentPaddingFor(ButtonDefaults.MediumContainerHeight),
                ) { Text("Sort my apps", style = MaterialTheme.typography.titleMedium) }
            }
        }
    }
}

@Composable
private fun SortingScreen(
    state: Sorter.State.Running,
    onCancel: () -> Unit,
) {
    Box(Modifier.fillMaxSize().safeDrawingPadding(), contentAlignment = Alignment.Center) {
        Column(
            Modifier
                .widthIn(max = 480.dp)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            ContainedLoadingIndicator(Modifier.size(84.dp))
            SectionLabel("Sorting your apps")
            Text(state.step, style = MaterialTheme.typography.headlineMediumEmphasized, textAlign = TextAlign.Center)
            SortMeter(state)
            Text(
                "You can leave App Library. Sorting continues in the background.",
                style = MaterialTheme.typography.bodyMedium,
                textAlign = TextAlign.Center,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            TextButton(onClick = onCancel) { Text("Cancel") }
        }
    }
}

@Composable
private fun SortMeter(state: Sorter.State.Running) {
    if (state.total > 0 && state.done > 0) {
        LinearWavyProgressIndicator(
            progress = { (state.done.toFloat() / state.total).coerceIn(0f, 1f) },
            modifier = Modifier.fillMaxWidth(),
        )
        if (state.total > 1) {
            Text("${state.done} of ${state.total} batches", style = MaterialTheme.typography.labelMedium)
        }
    } else {
        LinearWavyProgressIndicator(modifier = Modifier.fillMaxWidth())
    }
    state.detail?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
}

@Composable
private fun SortProgressCard(
    state: Sorter.State.Running,
    onCancel: () -> Unit,
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = PanelShape,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            SectionLabel(if (state.full) "Sorting in the background" else "Updating your library")
            Text(state.step, style = MaterialTheme.typography.titleMedium)
            SortMeter(state)
            if (state.full) TextButton(onClick = onCancel, modifier = Modifier.align(Alignment.End)) { Text("Cancel") }
        }
    }
}

@Composable
private fun SortFailureCard(
    failure: Sorter.State.Failed,
    onSettings: () -> Unit,
    onDismiss: () -> Unit,
) {
    NoticeCard("Sorting stopped", failure.message, error = true) {
        if (failure.needsSettings) FilledTonalButton(onClick = onSettings, shapes = ButtonDefaults.shapes()) { Text("Open Settings") }
        TextButton(onClick = onDismiss) { Text("Dismiss") }
    }
}

/** Installed apps and usage, loaded off the main thread whenever the library changes. */
private class Loaded(
    val installed: List<App>,
    val usage: Map<String, Double>,
) {
    val appsByKey = installed.associateBy(App::key)
}

private data class FolderCard(
    val key: String,
    val section: Section,
    val prompt: String? = null,
)

@Composable
private fun LibraryScreen(
    library: Library,
    sort: Sorter.State,
    usageAccess: Boolean,
    notificationsAllowed: Boolean,
    onNotificationsChanged: (Boolean) -> Unit,
    refining: RefineRequest?,
    onRefine: (RefineRequest?) -> Unit,
    onRefineSettings: (RefineRequest) -> Unit,
    onSort: () -> Unit,
    onOntology: () -> Unit,
    onSettings: () -> Unit,
) {
    val context = LocalContext.current
    val app = context.appLibrary
    val loaded by produceState<Loaded?>(null, library, usageAccess) {
        value =
            withContext(Dispatchers.IO) {
                val installed = context.installedApps()
                Loaded(installed, context.usageScores(installed))
            }
    }
    val data = loaded
    val recent = remember(data) { data?.let { FolderCard("recent", Section.recent(it.installed)) } }
    val yours =
        remember(data, library.userCategories) {
            data
                ?.let { current ->
                    library.userCategories.map { folder ->
                        FolderCard(
                            "user:${folder.name}",
                            Section.Category(folder.name, folder.apps.mapNotNull(current.appsByKey::get)),
                            folder.query,
                        )
                    }
                }.orEmpty()
        }
    val automatic =
        remember(data, library.categories) {
            data
                ?.let { current ->
                    library.categories.map { folder ->
                        FolderCard("category:${folder.name}", Section.Category(folder.name, folder.apps.mapNotNull(current.appsByKey::get)))
                    }
                }.orEmpty()
        }
    var inspecting by remember { mutableStateOf<String?>(null) }
    var adding by remember { mutableStateOf<Section?>(null) }
    var renamingFolder by remember { mutableStateOf<String?>(null) }
    var deletingFolder by remember { mutableStateOf<String?>(null) }
    var confirmResort by remember { mutableStateOf(false) }
    val scroll = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    val listState = rememberLazyListState()
    val toolbarScroll =
        if (listState.canScrollBackward || listState.canScrollForward) {
            FloatingToolbarDefaults.exitAlwaysScrollBehavior(FloatingToolbarExitDirection.Bottom)
        } else {
            // If the list fits on screen, there is no scroll gesture to bring the toolbar back.
            null
        }
    val topBarScroll = Modifier.nestedScroll(scroll.nestedScrollConnection)
    var actionsHeightPx by remember { mutableIntStateOf(0) }
    val categoryCount = library.categories.size
    Scaffold(
        modifier = if (toolbarScroll != null) topBarScroll.nestedScroll(toolbarScroll) else topBarScroll,
        contentWindowInsets = WindowInsets.safeDrawing,
        topBar = {
            LargeFlexibleTopAppBar(
                title = { Text("App Library") },
                subtitle = {
                    Text(
                        "$categoryCount ${if (categoryCount == 1) "category" else "categories"} · ${appCount(library.placed.size)}",
                    )
                },
                actions = {
                    IconButton(onClick = onOntology, shapes = IconButtonDefaults.shapes()) {
                        Symbol(R.drawable.ic_account_tree, "Edit ontology")
                    }
                    IconButton(onClick = onSettings, shapes = IconButtonDefaults.shapes()) {
                        Symbol(R.drawable.ic_settings, "Settings")
                    }
                    IconButton(
                        onClick = { confirmResort = true },
                        enabled = sort !is Sorter.State.Running,
                        shapes = IconButtonDefaults.shapes(),
                    ) {
                        Symbol(R.drawable.ic_restart_alt, "Sort from scratch")
                    }
                },
                scrollBehavior = scroll,
            )
        },
    ) { padding ->
        Box(Modifier.fillMaxSize().clipToBounds()) {
            LibraryActions(
                onRefine = { onRefine(RefineRequest.Prompt(RefineMode.REFINE)) },
                onNewFolder = { onRefine(RefineRequest.Prompt(RefineMode.CREATE_CATEGORY)) },
                scrollBehavior = toolbarScroll,
                modifier = Modifier.align(Alignment.BottomCenter).zIndex(1f).onSizeChanged { actionsHeightPx = it.height },
            )
            // Keep the last card reachable even when the toolbar slides back in.
            val actionsHeight = with(LocalDensity.current) { actionsHeightPx.toDp() }
            val direction = LocalLayoutDirection.current
            LazyColumn(
                state = listState,
                modifier =
                    Modifier
                        .fillMaxSize()
                        .consumeWindowInsets(padding)
                        .progressiveScrollEdgeBlur(listState.canScrollBackward, listState.canScrollForward),
                contentPadding =
                    PaddingValues(
                        start = padding.calculateStartPadding(direction) + 16.dp,
                        end = padding.calculateEndPadding(direction) + 16.dp,
                        top = padding.calculateTopPadding() + 8.dp,
                        bottom = maxOf(padding.calculateBottomPadding(), actionsHeight) + 16.dp,
                    ),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                item("sort-status") {
                    CapturedAnimatedVisibility(
                        visible = sort !is Sorter.State.Idle,
                        enter =
                            fadeIn(MaterialTheme.motionScheme.fastEffectsSpec()) +
                                expandVertically(MaterialTheme.motionScheme.fastSpatialSpec()),
                        exit =
                            fadeOut(MaterialTheme.motionScheme.fastEffectsSpec()) +
                                shrinkVertically(MaterialTheme.motionScheme.fastSpatialSpec()),
                    ) {
                        when (sort) {
                            is Sorter.State.Running -> SortProgressCard(sort, app.sorter::cancel)
                            is Sorter.State.Failed -> SortFailureCard(sort, onSettings, app.sorter::dismissFailure)
                            Sorter.State.Idle -> Unit
                        }
                    }
                }
                if (!usageAccess || !notificationsAllowed) {
                    item("setup-permissions") {
                        LibraryPermissionsBanner(usageAccess, notificationsAllowed, onNotificationsChanged)
                    }
                }
                if (data == null || recent == null) {
                    item("loading") {
                        Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) { LoadingIndicator() }
                    }
                } else {
                    item(recent.key) {
                        SectionCard(recent, data.usage, { inspecting = recent.key }) { adding = recent.section }
                    }
                    if (yours.isNotEmpty()) {
                        item("your-folders-label") { SectionLabel("Your folders", Modifier.padding(start = 4.dp, top = 8.dp)) }
                        items(yours, key = FolderCard::key) { folder ->
                            SectionCard(
                                folder,
                                data.usage,
                                onInspect = { inspecting = folder.key },
                                onRefresh =
                                    folder.prompt?.let { query ->
                                        { onRefine(RefineRequest.Refresh(folder.section.title, query)) }
                                    },
                                onRename = { renamingFolder = folder.section.title },
                                onEditPrompt = {
                                    onRefine(RefineRequest.EditPrompt(folder.section.title, folder.prompt.orEmpty()))
                                },
                                onDelete = { deletingFolder = folder.section.title },
                                onAdd = { adding = folder.section },
                            )
                        }
                    }
                    item("categories-label") { SectionLabel("Categories", Modifier.padding(start = 4.dp, top = 8.dp)) }
                    items(automatic, key = FolderCard::key) { folder ->
                        SectionCard(folder, data.usage, { inspecting = folder.key }) { adding = folder.section }
                    }
                    if (automatic.isEmpty()) {
                        item("empty-categories") { NoticeCard("No categories yet", "Sort your apps to build automatic folders.") }
                    }
                }
            }
        }
    }
    adding?.let { AddDialog(it) { adding = null } }
    renamingFolder?.let { name ->
        RenameFolderDialog(
            currentName = name,
            library = library,
            onDismiss = { renamingFolder = null },
            onConfirm = { newName ->
                Widgets.rebindCategory(context, name, newName)
                app.store.save(library.renameUserCategory(name, newName))
                renamingFolder = null
            },
        )
    }
    deletingFolder?.let { name ->
        val widgetCount = remember(name) { Widgets.widgetCount(context, name) }
        DeleteFolderDialog(
            folderName = name,
            widgetCount = widgetCount,
            onDismiss = { deletingFolder = null },
            onConfirm = {
                app.store.save(library.deleteUserCategory(name))
                deletingFolder = null
            },
        )
    }
    val inspected =
        if (inspecting ==
            recent?.key
        ) {
            recent
        } else {
            yours.firstOrNull { it.key == inspecting } ?: automatic.firstOrNull { it.key == inspecting }
        }
    if (inspected != null) {
        CategoryInspectSheet(
            section = inspected.section,
            sortedAt = library.sortedAt,
            traceStore = app.traceStore,
            onDismiss = { inspecting = null },
            onEditOntology = {
                inspecting = null
                onOntology()
            },
        )
    }
    refining?.let { request ->
        RefineSheet(
            request = request,
            library = library,
            installed = data?.appsByKey.orEmpty(),
            sorter = app.sorter,
            refiner = app.refiner,
            settingsStore = app.settingsStore,
            onDismiss = { onRefine(null) },
            onOpenSettings = onRefineSettings,
        )
    }
    if (confirmResort) {
        AlertDialog(
            onDismissRequest = { confirmResort = false },
            title = { Text("Sort from scratch?") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "The decision model will regroup your apps using the current ontology. Your folders stay. " +
                            "Widgets for a replaced category follow the closest new match when there is one.",
                    )
                    TextButton(
                        onClick = {
                            confirmResort = false
                            onOntology()
                        },
                        shapes = ButtonDefaults.shapes(),
                    ) { Text("Edit ontology") }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmResort = false
                        onSort()
                    },
                    enabled = sort !is Sorter.State.Running,
                    shapes = ButtonDefaults.shapes(),
                ) { Text("Sort") }
            },
            dismissButton = {
                TextButton(onClick = { confirmResort = false }, shapes = ButtonDefaults.shapes()) { Text("Cancel") }
            },
        )
    }
}

@Composable
private fun LibraryActions(
    onRefine: () -> Unit,
    onNewFolder: () -> Unit,
    scrollBehavior: FloatingToolbarScrollBehavior?,
    modifier: Modifier = Modifier,
) {
    val baseColors = FloatingToolbarDefaults.vibrantFloatingToolbarColors()
    val colors =
        if (supportsBackdropBlur()) {
            baseColors.copy(toolbarContainerColor = baseColors.toolbarContainerColor.copy(alpha = 0.82f))
        } else {
            baseColors
        }
    HorizontalFloatingToolbar(
        expanded = true,
        modifier =
            modifier
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))
                .navigationBarsPadding()
                .padding(bottom = FloatingToolbarDefaults.ScreenOffset)
                .frostedBackdrop(radius = 24.dp, shape = CircleShape),
        colors = colors,
        scrollBehavior = scrollBehavior,
        floatingActionButton = {
            TooltipBox(
                positionProvider = TooltipDefaults.rememberTooltipPositionProvider(TooltipAnchorPosition.Above),
                tooltip = { PlainTooltip { Text("New folder") } },
                state = rememberTooltipState(),
            ) {
                FloatingToolbarDefaults.VibrantFloatingActionButton(onClick = onNewFolder) {
                    Symbol(R.drawable.ic_create_new_folder, "New folder")
                }
            }
        },
    ) {
        TextButton(
            onClick = onRefine,
            shapes = ButtonDefaults.shapes(),
            modifier = Modifier.heightIn(min = 48.dp),
            colors = ButtonDefaults.textButtonColors(contentColor = colors.toolbarContentColor),
            contentPadding = ButtonDefaults.contentPaddingFor(ButtonDefaults.MinHeight, hasStartIcon = true),
        ) {
            Symbol(R.drawable.ic_auto_awesome, modifier = Modifier.size(ButtonDefaults.IconSize))
            Text("Refine", Modifier.padding(start = ButtonDefaults.IconSpacing))
        }
    }
}

@Composable
private fun SectionCard(
    folder: FolderCard,
    usage: Map<String, Double>,
    onInspect: () -> Unit,
    onRefresh: (() -> Unit)? = null,
    onRename: (() -> Unit)? = null,
    onEditPrompt: (() -> Unit)? = null,
    onDelete: (() -> Unit)? = null,
    onAdd: () -> Unit,
) {
    val section = folder.section
    val tiles = remember(section, usage) { section.tiles(usage).take(5) }
    val colors = MaterialTheme.colorScheme
    val container = if (section is Section.Recent || folder.prompt != null) colors.surfaceContainer else colors.surfaceContainerLow
    var menuOpen by remember { mutableStateOf(false) }
    Card(
        onClick = onInspect,
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.extraLarge,
        colors = CardDefaults.cardColors(containerColor = container),
    ) {
        Column(Modifier.padding(horizontal = 18.dp, vertical = 14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(section.title, style = MaterialTheme.typography.titleLargeEmphasized, modifier = Modifier.weight(1f))
                StatusPill(appCount(section.apps.size))
                if (onRename != null || onEditPrompt != null || onDelete != null) {
                    Box {
                        IconButton(
                            onClick = { menuOpen = true },
                            modifier = Modifier.size(36.dp),
                            shapes = IconButtonDefaults.shapes(),
                        ) {
                            Symbol(R.drawable.ic_more_vert, "Folder options")
                        }
                        DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                            onRename?.let { action ->
                                DropdownMenuItem(
                                    text = { Text("Rename") },
                                    onClick = {
                                        menuOpen = false
                                        action()
                                    },
                                )
                            }
                            onEditPrompt?.let { action ->
                                DropdownMenuItem(
                                    text = { Text("Edit prompt") },
                                    onClick = {
                                        menuOpen = false
                                        action()
                                    },
                                )
                            }
                            onDelete?.let { action ->
                                DropdownMenuItem(
                                    text = { Text("Delete", color = MaterialTheme.colorScheme.error) },
                                    onClick = {
                                        menuOpen = false
                                        action()
                                    },
                                )
                            }
                        }
                    }
                } else {
                    Symbol(R.drawable.ic_chevron_right)
                }
            }
            folder.prompt?.let {
                Text(
                    it,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (tiles.isEmpty()) {
                Text(
                    if (section is Section.Recent) "Nothing installed in the last 30 days" else "No apps in this folder yet",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    tiles.forEach { AppIcon(it, 40.dp) }
                }
            }
            FlowRow(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.End),
            ) {
                if (onRefresh != null) {
                    FilledTonalButton(onClick = onRefresh, shapes = ButtonDefaults.shapes()) {
                        Symbol(R.drawable.ic_refresh, modifier = Modifier.size(18.dp))
                        Text("Refresh", Modifier.padding(start = 6.dp))
                    }
                }
                FilledTonalButton(onClick = onAdd, shapes = ButtonDefaults.shapes()) { Text("Add to Home") }
            }
        }
    }
}

@Composable
private fun AddDialog(
    section: Section,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    var look by rememberSaveable { mutableStateOf(Look.ICONS) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Add “${section.title}”") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("Pick a look. You can change it later from the widget's settings.")
                LookPicker(look, { look = it })
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    Widgets.pin(context, WidgetSpec(look, (section as? Section.Category)?.title))
                    onDismiss()
                },
                shapes = ButtonDefaults.shapes(),
            ) { Text("Add") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, shapes = ButtonDefaults.shapes()) { Text("Cancel") }
        },
    )
}

@Composable
private fun RenameFolderDialog(
    currentName: String,
    library: Library,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit,
) {
    val nameState = rememberTextFieldState(currentName)
    val trimmed = nameState.text.toString().trim()
    val duplicate =
        trimmed.isNotEmpty() &&
            !trimmed.equals(currentName, ignoreCase = true) &&
            library.hasCategoryNameIgnoreCase(trimmed)
    val canSave = trimmed.isNotEmpty() && trimmed != currentName && !duplicate
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Rename folder") },
        text = {
            OutlinedTextField(
                state = nameState,
                modifier = Modifier.fillMaxWidth(),
                label = { Text("Folder name") },
                shape = PanelShape,
                lineLimits = TextFieldLineLimits.SingleLine,
                isError = duplicate,
                supportingText =
                    if (duplicate) {
                        { Text("A folder with this name already exists.") }
                    } else {
                        null
                    },
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words),
            )
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(trimmed) }, enabled = canSave, shapes = ButtonDefaults.shapes()) {
                Text("Rename")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, shapes = ButtonDefaults.shapes()) { Text("Cancel") }
        },
    )
}

@Composable
private fun DeleteFolderDialog(
    folderName: String,
    widgetCount: Int,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    val widgetNote =
        when (widgetCount) {
            0 -> ""
            1 -> " 1 home-screen widget uses this folder and will ask you to pick another."
            else -> " $widgetCount home-screen widgets use this folder and will ask you to pick another."
        }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Delete “$folderName”?") },
        text = { Text("Apps stay in their automatic categories.$widgetNote") },
        confirmButton = {
            TextButton(
                onClick = onConfirm,
                shapes = ButtonDefaults.shapes(),
                colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
            ) { Text("Delete") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, shapes = ButtonDefaults.shapes()) { Text("Cancel") }
        },
    )
}
