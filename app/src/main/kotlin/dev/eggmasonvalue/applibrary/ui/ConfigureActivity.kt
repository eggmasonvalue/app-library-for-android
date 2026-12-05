@file:OptIn(ExperimentalMaterial3Api::class)

package dev.eggmasonvalue.applibrary.ui

import android.app.Activity
import android.appwidget.AppWidgetManager
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FlexibleBottomAppBar
import androidx.compose.material3.LargeFlexibleTopAppBar
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.ListItemShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import dev.eggmasonvalue.applibrary.appLibrary
import dev.eggmasonvalue.applibrary.widget.Look
import dev.eggmasonvalue.applibrary.widget.WidgetSpec
import dev.eggmasonvalue.applibrary.widget.WidgetSpecs
import dev.eggmasonvalue.applibrary.widget.Widgets

/** Chooses a widget's category and look, when it is added from the picker and from its settings. */
class ConfigureActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val id = intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID)
        if (id == AppWidgetManager.INVALID_APPWIDGET_ID) return finish()
        val result = Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id)
        setResult(Activity.RESULT_CANCELED, result)
        val recent = Widgets.isRecent(this, id)
        setContent {
            AppTheme {
                Configure(recent, Widgets.spec(this, id)) { spec ->
                    WidgetSpecs.put(this, id, spec)
                    Widgets.draw(this, intArrayOf(id))
                    setResult(Activity.RESULT_OK, result)
                    finish()
                }
            }
        }
    }
}

@Composable
private fun Configure(
    recent: Boolean,
    current: WidgetSpec?,
    onDone: (WidgetSpec) -> Unit,
) {
    val context = LocalContext.current
    val library by context.appLibrary.store.state
        .collectAsState()
    var look by remember { mutableStateOf(current?.look ?: if (recent) Look.CARD else Look.ICONS) }
    var category by remember { mutableStateOf(current?.category?.takeIf { library?.get(it) != null }) }
    val scroll = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    Scaffold(
        modifier = Modifier.nestedScroll(scroll.nestedScrollConnection),
        contentWindowInsets = WindowInsets.safeDrawing,
        topBar = {
            LargeFlexibleTopAppBar(
                title = { Text(if (recent) "Recently added" else "Category widget") },
                scrollBehavior = scroll,
            )
        },
        bottomBar = {
            FlexibleBottomAppBar(windowInsets = WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom)) {
                Button(
                    onClick = { onDone(WidgetSpec(look, if (recent) null else category)) },
                    enabled = recent || category != null,
                    modifier = Modifier.fillMaxWidth(),
                    shapes = ButtonDefaults.shapes(),
                ) { Text("Done") }
            }
        },
    ) { padding ->
        LazyColumn(
            modifier =
                Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .consumeWindowInsets(padding)
                    .selectableGroup(),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap),
        ) {
            item { Heading("Look") }
            item { LookPicker(look, { look = it }, Modifier.fillMaxWidth()) }
            if (!recent) {
                val categories = library?.categories.orEmpty()
                val userCategories = library?.userCategories.orEmpty()
                item { Heading("Categories") }
                if (categories.isEmpty() && userCategories.isEmpty()) {
                    item { Text("Open App Library and sort your apps first.", style = MaterialTheme.typography.bodyLarge) }
                }
                itemsIndexed(categories, key = { _, folder -> "automatic:${folder.name}" }) { index, folder ->
                    CategoryOption(
                        folder.name,
                        folder.apps.size,
                        category == folder.name,
                        ListItemDefaults.segmentedShapes(index, categories.size),
                    ) {
                        category = folder.name
                    }
                }
                if (userCategories.isNotEmpty()) {
                    item { Heading("Your folders") }
                    itemsIndexed(userCategories, key = { _, folder -> "user:${folder.name}" }) { index, folder ->
                        CategoryOption(
                            folder.name,
                            folder.apps.size,
                            category == folder.name,
                            ListItemDefaults.segmentedShapes(index, userCategories.size),
                        ) {
                            category = folder.name
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CategoryOption(
    name: String,
    size: Int,
    selected: Boolean,
    shapes: ListItemShapes,
    onSelect: () -> Unit,
) {
    SegmentedListItem(
        selected = selected,
        onClick = onSelect,
        shapes = shapes,
        modifier = Modifier.fillMaxWidth(),
        leadingContent = { RadioButton(selected = selected, onClick = null) },
        trailingContent = { Text(appCount(size)) },
        colors = ListItemDefaults.segmentedColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
    ) { Text(name) }
}

@Composable
private fun Heading(text: String) {
    Column(Modifier.padding(top = 24.dp, bottom = 12.dp)) {
        Text(text, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
    }
}
