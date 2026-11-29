@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)

package dev.eggmasonvalue.applibrary.ui

import android.os.Bundle
import android.os.SystemClock
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.LargeFlexibleTopAppBar
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import dev.eggmasonvalue.applibrary.appLibrary
import dev.eggmasonvalue.applibrary.apps.App
import dev.eggmasonvalue.applibrary.apps.Icons
import dev.eggmasonvalue.applibrary.apps.hasUsageAccess
import dev.eggmasonvalue.applibrary.apps.installedApps
import dev.eggmasonvalue.applibrary.apps.usageByPackage
import dev.eggmasonvalue.applibrary.library.Library
import dev.eggmasonvalue.applibrary.library.Sorter
import dev.eggmasonvalue.applibrary.widget.Look
import dev.eggmasonvalue.applibrary.widget.Section
import dev.eggmasonvalue.applibrary.widget.WidgetSpec
import dev.eggmasonvalue.applibrary.widget.Widgets
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlin.concurrent.thread
import kotlin.math.roundToInt

/** Sorting, the library, and adding widgets. Every model run starts here, in the foreground. */
class MainActivity : ComponentActivity() {
    private var usageAccess by mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent { AppTheme { Surface { Home(usageAccess) } } }
    }

    override fun onResume() {
        super.onResume()
        usageAccess = hasUsageAccess()
        appLibrary.sorter.placeNew()
        Widgets.draw(this)
        // Fill the panel's icon cache so the folder panel opens with its icons.
        val px = (PANEL_ICON_DP * resources.displayMetrics.density).roundToInt()
        thread { installedApps().forEach { Icons.get(this, it, px) } }
    }
}

@Composable
private fun Home(usageAccess: Boolean) {
    val app = LocalContext.current.appLibrary
    val library by app.store.state.collectAsState()
    val sort by app.sorter.state.collectAsState()
    val running = sort as? Sorter.State.Running
    val lib = library
    when {
        running?.full == true -> SortingScreen(running)
        lib == null -> WelcomeScreen(usageAccess, (sort as? Sorter.State.Failed)?.message, app.sorter::sortAll)
        else -> LibraryScreen(lib, sort, usageAccess)
    }
}

@Composable
private fun WelcomeScreen(
    usageAccess: Boolean,
    failure: String?,
    onSort: () -> Unit,
) {
    Column(
        Modifier.fillMaxSize().safeDrawingPadding().padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
    ) {
        Text("Sort your apps", style = MaterialTheme.typography.displaySmall)
        Text(
            "Gemini Nano reads the names of your apps and groups them into categories. It runs on this phone " +
                "and takes about four minutes. Keep App Library open while it works.",
            style = MaterialTheme.typography.bodyLarge,
        )
        if (failure != null) {
            Text("The last try stopped: $failure", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
        }
        if (!usageAccess) UsageAccessCard()
        Button(
            onClick = onSort,
            modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
            contentPadding = ButtonDefaults.contentPaddingFor(ButtonDefaults.MediumContainerHeight),
        ) { Text("Sort my apps", style = MaterialTheme.typography.titleMedium) }
    }
}

@Composable
private fun SortingScreen(state: Sorter.State.Running) {
    val view = LocalView.current
    DisposableEffect(Unit) {
        view.keepScreenOn = true
        onDispose { view.keepScreenOn = false }
    }
    val started = remember { SystemClock.elapsedRealtime() }
    var now by remember { mutableLongStateOf(started) }
    LaunchedEffect(Unit) {
        while (true) {
            now = SystemClock.elapsedRealtime()
            delay(1000)
        }
    }
    val seconds = (now - started) / 1000
    Column(
        Modifier.fillMaxSize().safeDrawingPadding().padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        LoadingIndicator(Modifier.size(96.dp))
        Text("Sorting your apps", style = MaterialTheme.typography.headlineMedium)
        val step = if (state.done in 1 until state.total) "${state.step} · ${state.done} of ${state.total - 1}" else state.step
        Text(step, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
        LinearWavyProgressIndicator(progress = { state.done / state.total.toFloat() }, modifier = Modifier.fillMaxWidth())
        Text(
            "%d:%02d · about four minutes in all. Keep App Library open; Gemini Nano only runs while it's on screen."
                .format(seconds / 60, seconds % 60),
            style = MaterialTheme.typography.bodyMedium,
            textAlign = TextAlign.Center,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/** Installed apps and usage, loaded off the main thread whenever the library changes. */
private class Loaded(
    val installed: List<App>,
    val usage: Map<String, Long>,
)

@Composable
private fun LibraryScreen(
    library: Library,
    sort: Sorter.State,
    usageAccess: Boolean,
) {
    val context = LocalContext.current
    val sorter = context.appLibrary.sorter
    val loaded by produceState<Loaded?>(null, library, usageAccess) {
        value = withContext(Dispatchers.IO) { Loaded(context.installedApps(), context.usageByPackage()) }
    }
    var adding by remember { mutableStateOf<Section?>(null) }
    var confirmResort by remember { mutableStateOf(false) }
    val scroll = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    Scaffold(
        modifier = Modifier.nestedScroll(scroll.nestedScrollConnection),
        topBar = {
            LargeFlexibleTopAppBar(
                title = { Text("App Library") },
                subtitle = { Text("${library.categories.size} categories · ${library.placed.size} apps") },
                actions = { TextButton(onClick = { confirmResort = true }) { Text("Sort from scratch") } },
                scrollBehavior = scroll,
            )
        },
    ) { padding ->
        val data = loaded ?: return@Scaffold
        val sections =
            listOf(Section.recent(data.installed)) +
                library.categories.mapNotNull { c ->
                    Section.Category(c.name, data.installed.filter { it.key in c.apps }).takeIf { it.apps.isNotEmpty() }
                }
        LazyColumn(
            contentPadding =
                PaddingValues(
                    start = 16.dp,
                    end = 16.dp,
                    top = padding.calculateTopPadding(),
                    bottom =
                        24.dp + padding.calculateBottomPadding(),
                ),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (!usageAccess) item { UsageAccessCard() }
            (sort as? Sorter.State.Running)?.let { item { Status(it.step) } }
            (sort as? Sorter.State.Failed)?.let { item { Failure(it.message, sorter::dismissFailure) } }
            items(sections, key = { if (it is Section.Recent) "recent" else "c:${it.title}" }) { section ->
                SectionCard(section, section.tiles(data.usage)) { adding = section }
            }
        }
    }
    adding?.let { section -> AddDialog(section) { adding = null } }
    if (confirmResort) {
        AlertDialog(
            onDismissRequest = { confirmResort = false },
            title = { Text("Sort from scratch?") },
            text = {
                Text(
                    "Gemini Nano re-reads all your apps and makes new categories, in about four minutes. " +
                        "Each widget moves to the new category closest to its old one.",
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    confirmResort = false
                    sorter.sortAll()
                }) { Text("Sort") }
            },
            dismissButton = { TextButton(onClick = { confirmResort = false }) { Text("Cancel") } },
        )
    }
}

@Composable
private fun Status(text: String) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        LoadingIndicator(Modifier.size(32.dp))
        Text(text, style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
private fun Failure(
    message: String,
    onDismiss: () -> Unit,
) {
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer)) {
        Column(Modifier.padding(16.dp)) {
            Text("Gemini Nano stopped: $message", style = MaterialTheme.typography.bodyMedium)
            TextButton(onClick = onDismiss, modifier = Modifier.align(Alignment.End)) { Text("OK") }
        }
    }
}

@Composable
private fun SectionCard(
    section: Section,
    tiles: List<App>,
    onAdd: () -> Unit,
) {
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(section.title, style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
                Text(
                    "${section.apps.size}",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (tiles.isEmpty()) {
                Text("Nothing installed in the last 30 days", style = MaterialTheme.typography.bodyMedium)
            } else {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) { tiles.take(5).forEach { AppIcon(it, 48.dp) } }
            }
            FilledTonalButton(onClick = onAdd, modifier = Modifier.align(Alignment.End)) { Text("Add to Home") }
        }
    }
}

@Composable
private fun AddDialog(
    section: Section,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    var look by remember { mutableStateOf(Look.ICONS) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Add “${section.title}”") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("Pick a look. You can change it later from the widget's settings.")
                Spacer(Modifier.size(4.dp))
                LookPicker(look, { look = it })
            }
        },
        confirmButton = {
            TextButton(onClick = {
                Widgets.pin(context, WidgetSpec(look, (section as? Section.Category)?.title))
                onDismiss()
            }) { Text("Add") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
